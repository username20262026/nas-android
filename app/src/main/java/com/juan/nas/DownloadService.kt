package com.juan.nas

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

const val CANAL_DESCARGA = "descarga_canal"
const val NOTIF_DESCARGA = 3001
const val NOTIF_DESCARGA_FIN = 3002

// Carpeta pública donde quedan los archivos: Descargas/NAS
const val CARPETA_DESCARGAS = "NAS"

data class EstadoDescarga(
    val activa: Boolean = false,
    val actual: String = "",
    val bajado: Long = 0,
    val total: Long = 0,
    val indice: Int = 0,
    val cantidad: Int = 0,
    val terminadas: Int = 0,
    val error: String = ""
) {
    val porcentaje: Int get() = if (total > 0) ((bajado * 100) / total).toInt().coerceIn(0, 100) else 0
}

// La pantalla observa este estado para mostrar el progreso
object DescargasEstado {
    private val _estado = MutableStateFlow(EstadoDescarga())
    val estado: StateFlow<EstadoDescarga> = _estado.asStateFlow()
    fun publicar(e: EstadoDescarga) { _estado.value = e }
}

fun iniciarDescarga(context: Context, items: List<Pair<String, Item>>) {
    val intent = Intent(context, DownloadService::class.java).apply {
        putStringArrayListExtra("rutas", ArrayList(items.map { it.first }))
        putStringArrayListExtra("nombres", ArrayList(items.map { it.second.nombre }))
        putExtra("tamanos", items.map { it.second.tamano ?: -1L }.toLongArray())
    }
    androidx.core.content.ContextCompat.startForegroundService(context, intent)
}

class DownloadService : Service() {
    private val cola = Executors.newSingleThreadExecutor()
    private val pendientes = AtomicInteger(0)
    private val encoladas = AtomicInteger(0)
    @Volatile private var ultimoId = 0
    // Solo los usa el hilo de la cola
    private var indice = 0
    private var ok = 0
    private var fallos = 0
    private var ultimoArchivo: Pair<Uri, String>? = null
    private var ultimoPct = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val rutas = intent?.getStringArrayListExtra("rutas") ?: arrayListOf()
        val nombres = intent?.getStringArrayListExtra("nombres") ?: arrayListOf()
        val tamanos = intent?.getLongArrayExtra("tamanos") ?: LongArray(0)
        ultimoId = startId
        TOKEN = prefs(this).getString("token", "") ?: ""
        crearCanal()
        startForeground(NOTIF_DESCARGA, construir("Preparando descarga…", "", 0, true))

        if (rutas.isEmpty() && pendientes.get() == 0) stopSelf(startId)
        for (i in rutas.indices) {
            pendientes.incrementAndGet()
            encoladas.incrementAndGet()
            val ruta = rutas[i]
            val nombre = nombres.getOrElse(i) { ruta.substringAfterLast('/') }
            val tamano = tamanos.getOrElse(i) { -1L }
            cola.execute {
                descargarUno(ruta, nombre, tamano)
                if (pendientes.decrementAndGet() == 0) terminar()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cola.shutdownNow()
        super.onDestroy()
    }

    private fun descargarUno(ruta: String, nombre: String, tamanoEsperado: Long) {
        indice++
        ultimoPct = -1
        val cantidad = encoladas.get()
        publicar(nombre, 0, tamanoEsperado, cantidad, "")
        var destino: Destino? = null
        try {
            destino = crearDestino(nombre)
            destino.salida.use { out ->
                descargarConProgreso(ruta, out) { bajado, total ->
                    publicar(nombre, bajado, if (total > 0) total else tamanoEsperado, encoladas.get(), "")
                }
            }
            destino.confirmar()
            ultimoArchivo = destino.uri to destino.mime
            ok++
        } catch (e: Exception) {
            destino?.descartar()
            fallos++
            publicar(nombre, 0, 0, cantidad, "Error en $nombre: ${e.message}")
        }
    }

    private fun publicar(nombre: String, bajado: Long, total: Long, cantidad: Int, error: String) {
        val e = EstadoDescarga(true, nombre, bajado, total, indice, cantidad, ok, error)
        DescargasEstado.publicar(e)
        // Solo refrescamos la notificación cuando cambia el porcentaje
        if (error.isEmpty() && (e.porcentaje != ultimoPct || bajado == 0L)) {
            ultimoPct = e.porcentaje
            val detalle = if (total > 0) {
                "${formatoTamano(bajado)} de ${formatoTamano(total)} · ${e.porcentaje}%"
            } else {
                formatoTamano(bajado)
            }
            val titulo = if (cantidad > 1) "Descargando $indice de $cantidad: $nombre" else "Descargando $nombre"
            notificar(NOTIF_DESCARGA, construir(titulo, detalle, e.porcentaje, total <= 0))
        }
    }

    private fun terminar() {
        val total = encoladas.getAndSet(0)
        DescargasEstado.publicar(
            EstadoDescarga(false, "", 0, 0, total, total, ok, if (fallos > 0) "$fallos con error" else "")
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        avisarFin(ok, total)
        indice = 0; ok = 0; fallos = 0; ultimoArchivo = null
        stopSelf(ultimoId)
    }

    // ---------- Destino en Descargas/NAS ----------

    private inner class Destino(
        val uri: Uri,
        val mime: String,
        val salida: OutputStream,
        val confirmar: () -> Unit,
        val descartar: () -> Unit
    )

    private fun mimeDe(nombre: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(nombre.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

    private fun crearDestino(nombre: String): Destino {
        val mime = mimeDe(nombre)
        if (Build.VERSION.SDK_INT >= 29) {
            val valores = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nombre)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$CARPETA_DESCARGAS")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valores)
                ?: throw Exception("No se pudo crear el archivo en Descargas")
            val salida = contentResolver.openOutputStream(uri)
                ?: throw Exception("No se pudo escribir en Descargas")
            return Destino(
                uri, mime, salida,
                confirmar = {
                    contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                },
                descartar = { runCatching { contentResolver.delete(uri, null, null) } }
            )
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), CARPETA_DESCARGAS)
            dir.mkdirs()
            val archivo = nombreLibre(dir, nombre)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", archivo)
            return Destino(
                uri, mime, archivo.outputStream(),
                confirmar = { MediaScannerConnection.scanFile(this, arrayOf(archivo.absolutePath), arrayOf(mime), null) },
                descartar = { archivo.delete() }
            )
        }
    }

    // foto.jpg -> foto (1).jpg si ya existe
    private fun nombreLibre(dir: File, nombre: String): File {
        var f = File(dir, nombre)
        val base = nombre.substringBeforeLast('.')
        val ext = nombre.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var n = 1
        while (f.exists()) f = File(dir, "$base (${n++})$ext")
        return f
    }

    // ---------- Notificaciones ----------

    private fun construir(titulo: String, texto: String, pct: Int, indeterminado: Boolean): Notification =
        NotificationCompat.Builder(this, CANAL_DESCARGA)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setSubText("Mi NAS")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, pct, indeterminado)
            .build()

    private fun avisarFin(hechos: Int, total: Int) {
        val archivo = ultimoArchivo
        // Un solo archivo: al tocar se abre. Varios: se abre la lista de descargas.
        val abrir = if (total == 1 && archivo != null) {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(archivo.first, archivo.second)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pi = PendingIntent.getActivity(
            this, 0, abrir, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CANAL_DESCARGA)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(if (hechos == total) "Descarga terminada" else "Descarga terminada con errores")
            .setContentText("$hechos de $total archivo(s) en Descargas/$CARPETA_DESCARGAS")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        notificar(NOTIF_DESCARGA_FIN, n)
    }

    @SuppressLint("MissingPermission")
    private fun notificar(id: Int, n: Notification) {
        try {
            NotificationManagerCompat.from(this).notify(id, n)
        } catch (e: SecurityException) {
            // Sin permiso de notificaciones la descarga sigue funcionando
        }
    }

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= 26) {
            val canal = NotificationChannel(CANAL_DESCARGA, "Descargas de Mi NAS", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        }
    }
}
