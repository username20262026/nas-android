package com.juan.nas

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import java.io.File

val EXTENSIONES_IMAGEN = listOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")

fun esImagen(nombre: String): Boolean =
    nombre.substringAfterLast('.', "").lowercase() in EXTENSIONES_IMAGEN

// Carpeta temporal donde se baja el archivo antes de abrirlo (se vacía cada vez)
fun carpetaAbrir(context: Context): File {
    val dir = File(context.cacheDir, "abrir")
    dir.deleteRecursively()
    dir.mkdirs()
    return dir
}

// Abre el archivo con la app que corresponda. Los APK van directo al instalador.
// Devuelve un mensaje de error, o null si se abrió.
fun abrirArchivoLocal(context: Context, archivo: File): String? {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)
    val ext = archivo.extension.lowercase()
    if (ext == "apk") {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            // Primera vez: Android pide permitir instalar apps desde Mi NAS
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "Activa \"Permitir de esta fuente\" y vuelve a tocar el APK"
        }
        Updater.instalar(context, archivo)
        return null
    }
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(intent)
        null
    } catch (e: ActivityNotFoundException) {
        "No hay ninguna app en el teléfono para abrir archivos .$ext"
    }
}

@Composable
fun AbriendoDialog(nombre: String, bajado: Long, total: Long, onCancelar: () -> Unit) {
    val pct = if (total > 0) ((bajado * 100) / total).toInt().coerceIn(0, 100) else 0
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Abriendo", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(nombre, maxLines = 2)
                Spacer(Modifier.height(12.dp))
                if (total > 0) {
                    LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth(), color = Azul)
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Azul)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (total > 0) "${formatoTamano(bajado)} de ${formatoTamano(total)} · $pct%" else formatoTamano(bajado),
                    color = Gris
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
fun VisorDialog(ruta: String, nombre: String, onCerrar: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var error by remember { mutableStateOf("") }
    var cargando by remember { mutableStateOf(false) }
    val imagen = esImagen(nombre)

    LaunchedEffect(ruta) {
        if (!imagen) return@LaunchedEffect
        cargando = true
        try {
            bytes = withContext(Dispatchers.IO) { descargarBytes(ruta) }
        } catch (e: Exception) {
            error = "No se pudo cargar: ${e.message}"
        }
        cargando = false
    }

    Dialog(onDismissRequest = onCerrar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        nombre,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    TextButton(onClick = onCerrar) { Text("Cerrar", color = Color.White) }
                }

                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val datos = bytes
                    when {
                        error.isNotEmpty() -> Text(error, color = Color.White)
                        cargando -> CircularProgressIndicator(color = Color.White)
                        imagen && datos != null -> {
                            val bmp = remember(datos) { BitmapFactory.decodeByteArray(datos, 0, datos.size) }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = nombre,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                Text("No se pudo mostrar la imagen", color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}