package com.juan.nas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CarpetaPicker(
    titulo: String,
    inicio: String,
    onElegir: (String) -> Unit,
    onCerrar: () -> Unit
) {
    var dir by remember { mutableStateOf(inicio) }
    var carpetas by remember { mutableStateOf<List<Item>>(emptyList()) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(dir) {
        try {
            carpetas = withContext(Dispatchers.IO) { listarRemoto(dir) }.filter { it.esCarpeta }
            error = ""
        } catch (e: Exception) {
            error = "No se pudo abrir: ${e.message}"
        }
    }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(titulo, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("Destino: /$dir", color = Gris)
                if (dir.isNotEmpty()) {
                    TextButton(onClick = { dir = dir.substringBeforeLast('/', "") }) {
                        Text("⬅ Subir un nivel", color = Morado, fontWeight = FontWeight.Bold)
                    }
                }
                if (error.isNotEmpty()) {
                    Text(error, color = Color(0xFFB91C1C))
                }
                if (carpetas.isEmpty() && error.isEmpty()) {
                    Text("Sin subcarpetas aquí", color = Gris, modifier = Modifier.padding(vertical = 8.dp))
                }
                LazyColumn(Modifier.height(280.dp)) {
                    items(carpetas) { c ->
                        TextButton(
                            onClick = { dir = if (dir.isEmpty()) c.nombre else "$dir/${c.nombre}" },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("📁 ${c.nombre}", modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onElegir(dir) },
                colors = ButtonDefaults.buttonColors(containerColor = Verde)
            ) { Text("Mover aquí") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cancelar") }
        }
    )
}