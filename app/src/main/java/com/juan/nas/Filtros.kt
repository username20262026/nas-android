@file:OptIn(ExperimentalMaterial3Api::class)
package com.juan.nas

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

// ---------- Filtrado y orden ----------

enum class TipoFiltro(val etiqueta: String, val extensiones: Set<String>) {
    TODOS("Todos", emptySet()),
    CARPETAS("Carpetas", emptySet()),
    IMAGENES("Imágenes", setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")),
    VIDEOS("Videos", setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "wmv")),
    AUDIO("Audio", setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "opus")),
    DOCUMENTOS("Documentos", setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "odt", "ods", "csv", "md")),
    APK("APK", setOf("apk")),
    COMPRIMIDOS("Comprimidos", setOf("zip", "rar", "7z", "tar", "gz"))
}

enum class FechaFiltro(val etiqueta: String, val dias: Long?) {
    TODAS("Cualquier fecha", null),
    HOY("Hoy", 0),
    SEMANA("Últimos 7 días", 7),
    MES("Últimos 30 días", 30),
    ANIO("Último año", 365)
}

enum class Orden(val etiqueta: String) {
    NOMBRE_ASC("Nombre A→Z"),
    NOMBRE_DESC("Nombre Z→A"),
    FECHA_DESC("Más recientes"),
    FECHA_ASC("Más antiguos"),
    TAM_DESC("Más pesados"),
    TAM_ASC("Más livianos")
}

data class Filtro(
    val texto: String = "",
    val tipo: TipoFiltro = TipoFiltro.TODOS,
    val fecha: FechaFiltro = FechaFiltro.TODAS,
    val orden: Orden = Orden.NOMBRE_ASC
) {
    val activo: Boolean get() = texto.isNotBlank() || tipo != TipoFiltro.TODOS || fecha != FechaFiltro.TODAS
}

fun extension(nombre: String): String = nombre.substringAfterLast('.', "").lowercase()

private fun fechaDe(item: Item): LocalDateTime? =
    try { item.subido?.let { LocalDateTime.parse(it) } } catch (e: Exception) { null }

fun aplicarFiltro(elementos: List<Item>, f: Filtro): List<Item> {
    val texto = f.texto.trim().lowercase()
    val limite: LocalDateTime? = f.fecha.dias?.let { d ->
        if (d == 0L) LocalDate.now().atStartOfDay() else LocalDateTime.now().minusDays(d)
    }
    val filtrados = elementos.filter { item ->
        (texto.isEmpty() || item.nombre.lowercase().contains(texto)) &&
        when (f.tipo) {
            TipoFiltro.TODOS -> true
            TipoFiltro.CARPETAS -> item.esCarpeta
            else -> !item.esCarpeta && extension(item.nombre) in f.tipo.extensiones
        } &&
        (limite == null || fechaDe(item)?.let { !it.isBefore(limite) } == true)
    }
    val comparador: Comparator<Item> = when (f.orden) {
        Orden.NOMBRE_ASC -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.nombre }
        Orden.NOMBRE_DESC -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.nombre }
        Orden.FECHA_DESC -> compareByDescending { it.subido ?: "" }
        Orden.FECHA_ASC -> compareBy { it.subido ?: "" }
        Orden.TAM_DESC -> compareByDescending { it.tamano ?: 0L }
        Orden.TAM_ASC -> compareBy { it.tamano ?: 0L }
    }
    // Las carpetas siempre van primero
    return filtrados.sortedWith(compareBy<Item> { !it.esCarpeta }.then(comparador))
}

// Lupa dibujada: círculo + mango
@Composable
fun IconoLupa(color: Color, tam: Int = 20) {
    Canvas(Modifier.size(tam.dp)) {
        val w = size.width
        val grosor = w * 0.11f
        drawCircle(color, radius = w * 0.3f, center = Offset(w * 0.43f, w * 0.43f), style = Stroke(grosor))
        drawLine(color, Offset(w * 0.66f, w * 0.66f), Offset(w * 0.9f, w * 0.9f), strokeWidth = grosor, cap = StrokeCap.Round)
    }
}

@Composable
fun BarraFiltros(filtro: Filtro, onCambio: (Filtro) -> Unit) {
    // El buscador queda escondido detrás de una lupa hasta que se toca
    var buscando by remember { mutableStateOf(filtro.texto.isNotEmpty()) }
    val foco = remember { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current

    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp)) {
        AnimatedVisibility(
            visible = buscando,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Fondo)
                    .border(1.dp, Borde, RoundedCornerShape(14.dp))
                    .padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconoLupa(Texto3, 20)
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    value = filtro.texto,
                    onValueChange = { onCambio(filtro.copy(texto = it)) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 17.sp, color = Texto),
                    cursorBrush = SolidColor(Acento),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { teclado?.hide() }),
                    modifier = Modifier.weight(1f).focusRequester(foco),
                    decorationBox = { campo ->
                        if (filtro.texto.isEmpty()) Text("Buscar por nombre", fontSize = 17.sp, color = Texto3)
                        campo()
                    }
                )
                IconButton(onClick = {
                    onCambio(filtro.copy(texto = ""))
                    buscando = false
                    teclado?.hide()
                }) {
                    Text("✕", fontSize = 17.sp, color = Texto2)
                }
            }
            LaunchedEffect(Unit) { foco.requestFocus() }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!buscando) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Borde, RoundedCornerShape(12.dp))
                        .clickable { buscando = true },
                    contentAlignment = Alignment.Center
                ) {
                    IconoLupa(Texto2, 20)
                }
            }
            ChipOpciones(
                etiqueta = if (filtro.tipo == TipoFiltro.TODOS) "Tipo" else filtro.tipo.etiqueta,
                activo = filtro.tipo != TipoFiltro.TODOS,
                opciones = TipoFiltro.entries.map { it.etiqueta },
                onElegir = { onCambio(filtro.copy(tipo = TipoFiltro.entries[it])) }
            )
            ChipOpciones(
                etiqueta = if (filtro.fecha == FechaFiltro.TODAS) "Fecha" else filtro.fecha.etiqueta,
                activo = filtro.fecha != FechaFiltro.TODAS,
                opciones = FechaFiltro.entries.map { it.etiqueta },
                onElegir = { onCambio(filtro.copy(fecha = FechaFiltro.entries[it])) }
            )
            ChipOpciones(
                etiqueta = filtro.orden.etiqueta,
                activo = filtro.orden != Orden.NOMBRE_ASC,
                opciones = Orden.entries.map { it.etiqueta },
                onElegir = { onCambio(filtro.copy(orden = Orden.entries[it])) }
            )
            if (filtro.activo || filtro.orden != Orden.NOMBRE_ASC) {
                TextButton(onClick = { onCambio(Filtro()); buscando = false }) {
                    Text("Limpiar", fontSize = 15.sp, color = Texto2, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ChipOpciones(etiqueta: String, activo: Boolean, opciones: List<String>, onElegir: (Int) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = activo,
            onClick = { abierto = true },
            label = { Text("$etiqueta  ▾", fontSize = 15.sp) },
            modifier = Modifier.height(42.dp),
            shape = RoundedCornerShape(12.dp),
            colors = FilterChipDefaults.filterChipColors(
                containerColor = Superficie,
                labelColor = Texto2,
                selectedContainerColor = AcentoSuave,
                selectedLabelColor = Acento
            ),
            border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = activo,
                borderColor = Borde,
                selectedBorderColor = Acento.copy(alpha = 0.4f),
                borderWidth = 1.dp,
                selectedBorderWidth = 1.dp
            )
        )
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEachIndexed { i, texto ->
                DropdownMenuItem(text = { Text(texto, fontSize = 16.sp) }, onClick = { abierto = false; onElegir(i) })
            }
        }
    }
}

// ---------- Compartir ----------

private fun mimeDe(nombre: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension(nombre)) ?: "application/octet-stream"

// Carpeta temporal dentro de la caché (declarada en file_paths.xml como cache-path)
fun carpetaCompartir(context: Context): File {
    val dir = File(context.cacheDir, "compartir")
    dir.deleteRecursively()
    dir.mkdirs()
    return dir
}

fun abrirCompartir(context: Context, archivos: List<File>) {
    val uris = ArrayList<Uri>(archivos.map {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
    })
    val tipos = archivos.map { mimeDe(it.name) }.distinct()
    val mime = when {
        tipos.size == 1 -> tipos[0]
        tipos.all { it.substringBefore('/') == tipos[0].substringBefore('/') } -> tipos[0].substringBefore('/') + "/*"
        else -> "*/*"
    }
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
    }.apply {
        type = mime
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir ${archivos.size} archivo(s)"))
}
