@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
package com.juan.nas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
fun TarjetaVolumen(v: Volumen, onUsar: () -> Unit) {
    val total = v.total ?: 0L
    val usado = v.usado ?: 0L
    Column(
        Modifier
            .width(210.dp)
            .alpha(if (v.conectado) 1f else 0.5f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (v.activo) AcentoSuave else Superficie)
            .border(1.dp, if (v.activo) Acento.copy(alpha = 0.5f) else Borde, RoundedCornerShape(14.dp))
            .clickable(enabled = v.conectado && !v.activo, onClick = onUsar)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                v.nombre,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = Texto,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                when {
                    v.activo -> "En uso"
                    v.conectado -> "Usar"
                    else -> ""
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (v.activo) Acento else Texto2
            )
        }
        Spacer(Modifier.height(10.dp))
        if (v.conectado && total > 0) {
            Barra((usado.toFloat() / total).coerceIn(0f, 1f), if (v.activo) Acento else Texto3)
            Spacer(Modifier.height(6.dp))
            Text("${formatoTamano(usado)} de ${formatoTamano(total)}", fontSize = 14.sp, color = Texto2)
            Text("${formatoTamano(v.libre)} libres", fontSize = 14.sp, color = Texto3)
        } else {
            Text("Desconectado", fontSize = 14.sp, color = Texto3)
        }
    }
}

// Barra de progreso fina; progreso null = indeterminada
@Composable
fun Barra(progreso: Float?, color: Color = Acento) {
    val mod = Modifier.fillMaxWidth().height(4.dp)
    if (progreso == null) {
        LinearProgressIndicator(mod, color = color, trackColor = Borde, strokeCap = StrokeCap.Round)
    } else {
        LinearProgressIndicator(
            progress = { progreso },
            modifier = mod,
            color = color,
            trackColor = Borde,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {}
        )
    }
}

@Composable
fun TarjetaProgreso(titulo: String, detalle: String, progreso: Float?) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .border(1.dp, Borde, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(titulo, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Barra(progreso)
        Spacer(Modifier.height(6.dp))
        Text(detalle, fontSize = 14.sp, color = Texto2)
    }
}

// Carpeta dibujada (sin depender de emojis ni librerías de íconos)
@Composable
fun IconoCarpeta(color: Color, tam: Int = 20) {
    Canvas(Modifier.size(tam.dp)) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(w * 0.12f)
        drawRoundRect(color, topLeft = Offset(0f, h * 0.18f), size = Size(w * 0.48f, h * 0.2f), cornerRadius = r)
        drawRoundRect(color, topLeft = Offset(0f, h * 0.28f), size = Size(w, h * 0.6f), cornerRadius = r)
    }
}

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
    onCompartir: () -> Unit,
    onEnlace: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val rojo = Rojo
    val (fondoIco, colorIco) = coloresTipo(item)

    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(if (seleccionado) AcentoSuave else Superficie)
                .combinedClickable(
                    onClick = { if (modoSeleccion) onTocar() else if (item.esCarpeta) onAbrir() else onVer() },
                    onLongClick = { if (modoSeleccion) onTocar() else onMantener() }
                )
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (seleccionado) Acento else fondoIco),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        seleccionado -> Text("✓", fontSize = 20.sp, color = Superficie, fontWeight = FontWeight.Bold)
                        item.esCarpeta -> IconoCarpeta(colorIco, 24)
                        else -> Text(
                            extension(item.nombre).take(4).uppercase().ifEmpty { "—" },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorIco,
                            letterSpacing = 0.3.sp
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.nombre,
                        color = Texto,
                        fontWeight = FontWeight.Medium,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (item.esCarpeta) "Carpeta" else formatoTamano(item.tamano),
                            color = Texto2,
                            fontSize = 14.sp
                        )
                        if (item.publico != null) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Público",
                                color = Acento,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(AcentoSuave)
                                    .clickable(enabled = !modoSeleccion, onClick = onEnlace)
                                    .padding(horizontal = 8.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (!item.subido.isNullOrEmpty()) {
                        Text(
                            "Subido: ${formatoFecha(item.subido)}",
                            color = Texto3,
                            fontSize = 14.sp
                        )
                    }
                }
                if (!modoSeleccion) {
                    IconButton(onClick = { menu = true }) {
                        Text("⋮", fontSize = 22.sp, color = Texto3)
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }
            }
            HorizontalDivider(Modifier.padding(start = 78.dp), thickness = 1.dp, color = Borde)
        }

        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (item.esCarpeta) {
                DropdownMenuItem(
                    text = { Text("Abrir", fontSize = 16.sp) },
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
                text = { Text(if (item.publico != null) "Ver enlace público" else "Crear enlace público") },
                onClick = { menu = false; onEnlace() }
            )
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

// Ventana con el enlace público de un archivo o carpeta
@Composable
fun EnlaceDialog(
    item: Item,
    url: String,
    onCopiar: () -> Unit,
    onCompartir: () -> Unit,
    onAbrir: () -> Unit,
    onQuitar: () -> Unit,
    onCerrar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = Superficie,
        shape = RoundedCornerShape(20.dp),
        title = { Text("Enlace público", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(item.nombre, fontWeight = FontWeight.Medium, color = Texto, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Cualquiera con este enlace puede ver y descargar " +
                        (if (item.esCarpeta) "esta carpeta y todo lo que contiene" else "este archivo") +
                        ", sin token. Pégalo en un chat de IA para que lo lea, igual que un enlace de GitHub.",
                    fontSize = 14.sp,
                    color = Texto2,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    url,
                    fontSize = 14.sp,
                    color = Texto,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Fondo)
                        .border(1.dp, Borde, RoundedCornerShape(12.dp))
                        .clickable(onClick = onCopiar)
                        .padding(12.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onCopiar,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Copiar") }
                    OutlinedButton(
                        onClick = onCompartir,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Enviar") }
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onQuitar) { Text("Dejar de compartir", color = Rojo) }
                    TextButton(onClick = onAbrir) { Text("Abrir") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onCerrar) { Text("Cerrar") } }
    )
}
