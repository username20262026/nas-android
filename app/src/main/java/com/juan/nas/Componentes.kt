@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
package com.juan.nas

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun FilaArchivo(
    item: Item,
    seleccionado: Boolean,
    modoSeleccion: Boolean,
    onTocar: () -> Unit,
    onMantener: () -> Unit,
    onAbrir: () -> Unit,
    onVer: () -> Unit,
    onDescargar: () -> Unit,
    onEliminar: () -> Unit,
    onMover: () -> Unit,
    onDetalles: () -> Unit,
    onCompartir: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val rojo = Color(0xFFB91C1C)

    Box(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (modoSeleccion) onTocar() else if (item.esCarpeta) onAbrir() else onVer() },
                    onLongClick = { if (modoSeleccion) onTocar() else onMantener() }
                ),
            colors = CardDefaults.cardColors(
                containerColor = if (seleccionado) Color(0xFFE4DCFF) else Color.White
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                seleccionado -> Verde
                                item.esCarpeta -> Naranja
                                else -> Azul
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (seleccionado) "✔" else if (item.esCarpeta) "📁" else "📄",
                        fontSize = 20.sp,
                        color = Color.White
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.nombre,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (item.esCarpeta) "Carpeta" else formatoTamano(item.tamano),
                        color = Gris,
                        fontSize = 13.sp
                    )
                    if (!item.subido.isNullOrEmpty()) {
                        Text(
                            "Subido: ${formatoFecha(item.subido)}",
                            color = Gris,
                            fontSize = 12.sp
                        )
                    }
                }
                if (!modoSeleccion) {
                    IconButton(onClick = { menu = true }) {
                        Text("⋮", fontSize = 22.sp, color = Gris)
                    }
                }
            }
        }

        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (item.esCarpeta) {
                DropdownMenuItem(
                    text = { Text("Abrir") },
                    onClick = { menu = false; onAbrir() }
                )
            } else {
                DropdownMenuItem(
                    text = { Text(if (esImagen(item.nombre)) "Ver" else if (extension(item.nombre) == "apk") "Instalar" else "Abrir") },
                    onClick = { menu = false; onVer() }
                )
                DropdownMenuItem(
                    text = { Text("Descargar al teléfono") },
                    onClick = { menu = false; onDescargar() }
                )
                DropdownMenuItem(
                    text = { Text("Compartir") },
                    onClick = { menu = false; onCompartir() }
                )
            }
            DropdownMenuItem(
                text = { Text("Seleccionar") },
                onClick = { menu = false; onMantener() }
            )
            DropdownMenuItem(
                text = { Text("Mover a...") },
                onClick = { menu = false; onMover() }
            )
            DropdownMenuItem(
                text = { Text("Ver detalles") },
                onClick = { menu = false; onDetalles() }
            )
            DropdownMenuItem(
                text = { Text("Eliminar", color = rojo) },
                onClick = { menu = false; onEliminar() }
            )
        }
    }
}