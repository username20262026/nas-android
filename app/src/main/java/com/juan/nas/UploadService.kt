package com.juan.nas

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val CANAL_SUBIDA = "subida_canal"
const val NOTIF_SUBIDA = 2001
const val NOTIF_SUBIDA_FIN = 2002

data class EstadoSubida(
    val activa: Boolean = false,
    val actual: String = "",
    val porcentaje: Int = 0,
    val hechos: Int = 0,
    val total: Int = 0,
    val error: String = ""
)

// La pantalla observa este estado para mostrar el progreso
object SubidasEstado {
    private val _estado = MutableStateFlow(EstadoSubida())
    val estado: StateFlow<EstadoSubida> = _estado.asStateFlow()
    fun publicar(e: EstadoSubida) { _estado.value = e }
}

class UploadService : Service() {
    private var ultimoId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val carpeta = intent?.getStringExtra("carpeta") ?: ""
        val uris = intent?.getStringArrayListExtra("uris")?.map { Uri.parse(it) } ?: emptyList()
        ultimoId = startId
        TOKEN = prefs(this).getString("token", "") ?: ""
        crearCanal()
        startForeground(NOTIF_SUBIDA, construir("Preparando subida…", 0))
        Thread {
            subirTodo(carpeta, uris)
            stopSelf(ultimoId)
        }.start()
        return START_NOT_STICKY
    }

    private fun subirTodo(carpeta: String, uris: List<Uri>) {
        val total = uris.size
        var fallos = 0
        var hechos = 0
        for ((i, uri) in uris.withIndex()) {
            val nombre = nombreArchivo(contentResolver, uri)
            val tamano = tamanoArchivo(contentResolver, uri)
            publicar(nombre, 0, i, total, "")
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    subirStream(carpeta, nombre, input, contentResolver.getType(uri) ?: "application/octet-stream") { enviado ->
                        val pct = if (tamano > 0) ((enviado * 100) / tamano).toInt().coerceIn(0, 100) else 0
                        publicar(nombre, pct, i, total, "")
                    }
                }
                hechos++
            } catch (e: Exception) {
                fallos++
                publicar(nombre, 0, i, total, "Error en $nombre: ${e.message}")
            }
        }
        SubidasEstado.publicar(
            EstadoSubida(false, "", 100, total, total, if (fallos > 0) "$fallos con error" else "")
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        avisarFin(hechos, total)
    }

    private fun publicar(nombre: String, pct: Int, indice: Int, total: Int, error: String) {
        SubidasEstado.publicar(EstadoSubida(true, nombre, pct, indice, total, error))
        if (error.isEmpty()) {
            actualizarNotificacion(construir("Subiendo ${indice + 1} de $total: $nombre · $pct%", pct))
        }
    }

    private fun construir(texto: String, pct: Int): Notification =
        NotificationCompat.Builder(this, CANAL_SUBIDA)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Subiendo a Mi NAS")
            .setContentText(texto)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, pct, false)
            .build()

    @SuppressLint("MissingPermission")
    private fun actualizarNotificacion(n: Notification) {
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_SUBIDA, n)
        } catch (e: SecurityException) {
            // Sin permiso de notificaciones la subida sigue funcionando
        }
    }

    @SuppressLint("MissingPermission")
    private fun avisarFin(hechos: Int, total: Int) {
        val n = NotificationCompat.Builder(this, CANAL_SUBIDA)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Subida terminada")
            .setContentText("$hechos de $total archivos subidos a Mi NAS")
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_SUBIDA_FIN, n)
        } catch (e: SecurityException) {
            // Sin permiso de notificaciones no se muestra el aviso final
        }
    }

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= 26) {
            val canal = NotificationChannel(CANAL_SUBIDA, "Subidas a Mi NAS", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        }
    }
}