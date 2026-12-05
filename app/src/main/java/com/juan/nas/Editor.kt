package com.juan.nas

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Editor de archivos de texto del NAS a pantalla completa
@Composable
fun EditorDialog(ruta: String, nombre: String, nuevo: Boolean, onGuardado: () -> Unit, onCerrar: () -> Unit) {
    val scope = rememberCoroutineScope()
    var datos by remember { mutableStateOf<TextoRemoto?>(if (nuevo) TextoRemoto("", "utf-8", false) else null) }
    var texto by remember { mutableStateOf("") }
    var original by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf("") }
    var guardando by remember { mutableStateOf(false) }
    var confirmarSalir by remember { mutableStateOf(false) }

    LaunchedEffect(ruta) {
        if (nuevo) return@LaunchedEffect
        try {
            val d = withContext(Dispatchers.IO) { leerTextoRemoto(ruta) }
            datos = d; texto = d.texto; original = d.texto
        } catch (e: Exception) {
            error = "No se pudo abrir: ${e.message}"
        }
    }

    val cambiado = texto != original
    fun salir() { if (cambiado) confirmarSalir = true else onCerrar() }
    fun guardar() {
        val d = datos ?: return
        guardando = true
        estado = "Guardando…"
        val contenido = texto
        scope.launch {
            try {
                withContext(Dispatchers.IO) { guardarTextoRemoto(ruta, contenido, d.codificacion, d.bom) }
                original = contenido
                estado = "✅ Guardado"
                onGuardado()
            } catch (e: Exception) {
                estado = "❌ ${e.message}"
            }
            guardando = false
        }
    }

    Dialog(
        onDismissRequest = { salir() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = Superficie) {
            Column(Modifier.fillMaxSize().imePadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            (if (cambiado) "• " else "") + nombre,
                            fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Texto,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (estado.isNotEmpty()) Text(estado, fontSize = 13.sp, color = Texto2)
                    }
                    TextButton(onClick = { salir() }) { Text("Cerrar", color = Texto2, fontSize = 16.sp) }
                    Button(
                        onClick = { guardar() },
                        enabled = datos != null && !guardando && (cambiado || nuevo),
                        colors = ButtonDefaults.buttonColors(containerColor = Acento)
                    ) { Text("Guardar", fontSize = 16.sp) }
                }
                Spacer(Modifier.height(8.dp))
                when {
                    error.isNotEmpty() -> Text(error, color = Rojo, fontSize = 16.sp)
                    datos == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Acento)
                    }
                    else -> OutlinedTextField(
                        value = texto,
                        onValueChange = { texto = it; if (estado.startsWith("✅")) estado = "" },
                        modifier = Modifier.fillMaxSize(),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = Texto)
                    )
                }
            }
        }
    }

    if (confirmarSalir) {
        AlertDialog(
            onDismissRequest = { confirmarSalir = false },
            title = { Text("Cambios sin guardar", fontWeight = FontWeight.Bold) },
            text = { Text("¿Quieres guardar los cambios de $nombre?") },
            confirmButton = {
                Button(onClick = { confirmarSalir = false; guardar() }) { Text("Guardar") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmarSalir = false; onCerrar() }) { Text("Descartar", color = Rojo) }
                    TextButton(onClick = { confirmarSalir = false }) { Text("Seguir editando") }
                }
            }
        )
    }
}
