package com.juan.nas

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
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

val EXTENSIONES_IMAGEN = listOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

fun esImagen(nombre: String): Boolean =
    nombre.substringAfterLast('.', "").lowercase() in EXTENSIONES_IMAGEN

fun abrirConOtraApp(context: Context, nombre: String, datos: ByteArray) {
    val dir = File(context.cacheDir, "visor").apply { mkdirs() }
    val archivo = File(dir, nombre)
    archivo.writeBytes(datos)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)
    val ext = nombre.substringAfterLast('.', "").lowercase()
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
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
                        !imagen -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Este tipo de archivo se abre con otra app", color = Color.White)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                scope.launch {
                                    try {
                                        val d = withContext(Dispatchers.IO) { descargarBytes(ruta) }
                                        abrirConOtraApp(context, nombre, d)
                                    } catch (e: Exception) {
                                        error = "No se pudo abrir: ${e.message}"
                                    }
                                }
                            }) { Text("Abrir") }
                        }
                    }
                }
            }
        }
    }
}