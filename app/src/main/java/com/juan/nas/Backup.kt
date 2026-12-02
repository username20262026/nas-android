package com.juan.nas

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.BaseColumns
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

const val NOMBRE_TRABAJO = "backup_fotos"
const val NOMBRE_INICIAL = "backup_fotos_inicial"
const val CARPETA_BACKUP = "Fotos-Telefono"
const val CANAL_BACKUP = "backup_canal"
const val NOTIF_BACKUP = 1001

data class MedioLocal(val clave: String, val nombre: String, val uri: Uri, val fechaMs: Long)

fun prefs(ctx: Context) = ctx.getSharedPreferences("nas", Context.MODE_PRIVATE)

fun copiaActiva(ctx: Context): Boolean = prefs(ctx).getBoolean("backup_activo", false)

fun permisosMedia(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.POST_NOTIFICATIONS
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

// Carpeta del NAS según la fecha del medio: Fotos-Telefono/AAAA/MM
fun carpetaPara(fechaMs: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = fechaMs }
    val anio = cal.get(Calendar.YEAR)
    val mes = "%02d".format(cal.get(Calendar.MONTH) + 1)
    return "$CARPETA_BACKUP/$anio/$mes"
}

fun listarMedios(context: Context): List<MedioLocal> {
    val lista = mutableListOf<MedioLocal>()
    val fuentes = listOf(
        Pair("img", MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
        Pair("vid", MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
    )
    val columnas = arrayOf(
        BaseColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED
    )
    for ((prefijo, uriBase) in fuentes) {
        context.contentResolver.query(uriBase, columnas, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(BaseColumns._ID)
            val iNombre = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iTomada = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iAgregada = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val tomada = c.getLong(iTomada)
                val agregada = c.getLong(iAgregada) * 1000L
                lista.add(
                    MedioLocal(
                        clave = "$prefijo-$id",
                        nombre = c.getString(iNombre) ?: "archivo",
                        uri = ContentUris.withAppendedId(uriBase, id),
                        fechaMs = if (tomada > 0) tomada else agregada
                    )
                )
            }
        }
    }
    return lista
}

fun crearCanalBackup(ctx: Context) {
    if (Build.VERSION.SDK_INT >= 26) {
        val canal = NotificationChannel(CANAL_BACKUP, "Copia de seguridad", NotificationManager.IMPORTANCE_LOW)
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }
}

fun construirNotificacion(ctx: Context, texto: String, actual: Int, total: Int): Notification =
    NotificationCompat.Builder(ctx, CANAL_BACKUP)
        .setSmallIcon(android.R.drawable.stat_sys_upload)
        .setContentTitle("Copia de seguridad del NAS")
        .setContentText(texto)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(total, actual, total == 0)
        .build()

@SuppressLint("MissingPermission")
private fun avisar(ctx: Context, notificacion: Notification) {
    try {
        NotificationManagerCompat.from(ctx).notify(NOTIF_BACKUP, notificacion)
    } catch (e: SecurityException) {
        // Sin permiso de notificaciones la copia sigue funcionando
    }
}

class BackupWorker(contexto: Context, params: WorkerParameters) : Worker(contexto, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        val preferencias = prefs(ctx)
        // Si la copia está desactivada, no hace nada
        if (!copiaActiva(ctx)) return Result.success()

        TOKEN = preferencias.getString("token", "") ?: ""
        if (TOKEN.isEmpty()) return Result.failure()
        crearCanalBackup(ctx)

        val medios = try {
            listarMedios(ctx)
        } catch (e: SecurityException) {
            return Result.failure()
        }

        val subidos = preferencias.getStringSet("subidos", emptySet())?.toMutableSet() ?: mutableSetOf()
        val pendientes = medios.filter { it.clave !in subidos }
        if (pendientes.isEmpty()) return Result.success()

        val total = pendientes.size
        val primera = construirNotificacion(ctx, "Preparando $total elementos…", 0, total)
        val info = if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIF_BACKUP, primera, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIF_BACKUP, primera)
        }
        setForegroundAsync(info)

        for ((i, m) in pendientes.withIndex()) {
            // Revisa el interruptor antes de cada archivo
            if (!copiaActiva(ctx)) return Result.success()
            avisar(ctx, construirNotificacion(ctx, "Subiendo ${i + 1} de $total: ${m.nombre}", i, total))
            try {
                ctx.contentResolver.openInputStream(m.uri)?.use { input ->
                    val mime = ctx.contentResolver.getType(m.uri) ?: "application/octet-stream"
                    subirStream(carpetaPara(m.fechaMs), "${m.clave}_${m.nombre}", input, mime)
                }
                subidos.add(m.clave)
                preferencias.edit().putStringSet("subidos", subidos).apply()
            } catch (e: Exception) {
                return Result.retry()
            }
        }
        return Result.success()
    }
}

fun programarBackup(context: Context, soloWifi: Boolean) {
    val restricciones = Constraints.Builder()
        .setRequiredNetworkType(if (soloWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    val periodico = PeriodicWorkRequestBuilder<BackupWorker>(30, TimeUnit.MINUTES)
        .setConstraints(restricciones)
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        NOMBRE_TRABAJO, ExistingPeriodicWorkPolicy.UPDATE, periodico
    )

    val inicial = OneTimeWorkRequestBuilder<BackupWorker>()
        .setConstraints(restricciones)
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(
        NOMBRE_INICIAL, ExistingWorkPolicy.REPLACE, inicial
    )
}

// Cancela los dos trabajos y quita la notificación
fun cancelarBackup(context: Context) {
    val wm = WorkManager.getInstance(context)
    wm.cancelUniqueWork(NOMBRE_TRABAJO)
    wm.cancelUniqueWork(NOMBRE_INICIAL)
    NotificationManagerCompat.from(context).cancel(NOTIF_BACKUP)
}

fun activarBackup(context: Context, soloWifi: Boolean) {
    prefs(context).edit().putBoolean("backup_activo", true).putBoolean("solo_wifi", soloWifi).apply()
    programarBackup(context, soloWifi)
}

fun desactivarBackup(context: Context) {
    prefs(context).edit().putBoolean("backup_activo", false).apply()
    cancelarBackup(context)
}