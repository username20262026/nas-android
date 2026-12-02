package com.juan.nas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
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
                Text("Destino: /$dir", color = Texto2, fontSize = 13.sp)
                if (dir.isNotEmpty()) {
                    TextButton(onClick = { dir = dir.substringBeforeLast('/', "") }, contentPadding = PaddingValues(0.dp)) {
                        Text("‹ Subir un nivel", color = Acento, fontWeight = FontWeight.Medium)
                    }
                }
                if (error.isNotEmpty()) {
                    Text(error, color = Rojo)
                }
                if (carpetas.isEmpty() && error.isEmpty()) {
                    Text("Sin subcarpetas aquí", color = Texto3, modifier = Modifier.padding(vertical = 8.dp))
                }
                LazyColumn(Modifier.height(280.dp)) {
                    items(carpetas) { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { dir = if (dir.isEmpty()) c.nombre else "$dir/${c.nombre}" }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconoCarpeta(Color(0xFFD97706), 18)
                            Spacer(Modifier.width(12.dp))
                            Text(c.nombre, color = Texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onElegir(dir) },
                shape = RoundedCornerShape(10.dp)
            ) { Text("Mover aquí") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cancelar") }
        }
    )
}