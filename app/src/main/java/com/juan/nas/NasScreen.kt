@file:OptIn(ExperimentalMaterial3Api::class)
package com.juan.nas

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun NasScreen() {
    val context: Context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferencias = prefs(context)

    var volumenes by remember { mutableStateOf<List<Volumen>>(emptyList()) }
    var carpeta by remember { mutableStateOf("") }
    var elementos by remember { mutableStateOf<List<Item>>(emptyList()) }
    var seleccion by remember { mutableStateOf<Set<String>>(emptySet()) }
    var mensaje by remember { mutableStateOf("") }
    var cargando by remember { mutableStateOf(false) }
    var recarga by remember { mutableStateOf(0) }
    var detalle by remember { mutableStateOf<Item?>(null) }
    var visor by remember { mutableStateOf<Item?>(null) }
    var aBorrar by remember { mutableStateOf<List<Item>>(emptyList()) }
    var aMover by remember { mutableStateOf<List<Item>>(emptyList()) }
    var mostrarNueva by remember { mutableStateOf(false) }
    var nombreNueva by remember { mutableStateOf("") }
    var actualizacion by remember { mutableStateOf<Updater.Release?>(null) }
    var pedirToken by remember { mutableStateOf(TOKEN.isEmpty()) }
    var tokenEscrito by remember { mutableStateOf("") }
    var mostrarAjustes by remember { mutableStateOf(false) }
    var backupOn by remember { mutableStateOf(preferencias.getBoolean("backup_activo", false)) }
    var soloWifi by remember { mutableStateOf(preferencias.getBoolean("solo_wifi", true)) }

    var filtro by remember { mutableStateOf(Filtro()) }
    val visibles = remember(elementos, filtro) { aplicarFiltro(elementos, filtro) }

    val subida by SubidasEstado.estado.collectAsState()
    val descarga by DescargasEstado.estado.collectAsState()
    val modoSeleccion = seleccion.isNotEmpty()
    var refrescando by remember { mutableStateOf(false) }
    var menuSeleccion by remember { mutableStateOf(false) }
    var pendienteDescarga by remember { mutableStateOf<List<Pair<String, Item>>>(emptyList()) }
    // Archivo que se está bajando para abrir: nombre, bytes bajados, total
    var abriendo by remember { mutableStateOf<Triple<String, Long, Long>?>(null) }
    var trabajoAbrir by remember { mutableStateOf<Job?>(null) }

    // Tras pedir permisos (notificaciones / almacenamiento en Android viejo) se descarga igual
    val permisoDescarga = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (pendienteDescarga.isNotEmpty()) iniciarDescarga(context, pendienteDescarga)
        pendienteDescarga = emptyList()
    }

    val permisosLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { resultado ->
        if (resultado[android.Manifest.permission.READ_MEDIA_IMAGES] == true ||
            resultado[android.Manifest.permission.READ_MEDIA_VIDEO] == true ||
            resultado[android.Manifest.permission.READ_EXTERNAL_STORAGE] == true
        ) {
            activarBackup(context, soloWifi)
            backupOn = true
            mensaje = "✅ Copia automática activada"
        } else {
            mensaje = "❌ Sin permiso no se pueden leer las fotos"
        }
    }

    // Cuando termina una subida, recarga la lista de la carpeta actual
    LaunchedEffect(subida.activa) {
        if (!subida.activa && subida.total > 0) {
            recarga++
            mensaje = if (subida.error.isNotEmpty()) "❌ ${subida.error}" else "✅ Subida completada (${subida.total})"
        }
    }

    LaunchedEffect(descarga.activa) {
        if (!descarga.activa && descarga.cantidad > 0) {
            mensaje = if (descarga.error.isNotEmpty()) "❌ Descarga: ${descarga.error}"
            else "✅ ${descarga.terminadas} archivo(s) guardados en Descargas/$CARPETA_DESCARGAS"
        }
    }

    LaunchedEffect(recarga, pedirToken) {
        if (pedirToken) return@LaunchedEffect
        try {
            volumenes = withContext(Dispatchers.IO) { volumenesRemotos() }
        } catch (e: Exception) {
            mensaje = "No se pudieron leer los volúmenes: ${e.message}"
        }
    }

    LaunchedEffect(carpeta, recarga, pedirToken) {
        if (pedirToken) return@LaunchedEffect
        cargando = true
        try {
            elementos = withContext(Dispatchers.IO) { listarRemoto(carpeta) }
            if (!subida.activa) mensaje = ""
        } catch (e: Exception) {
            mensaje = "No se pudo listar: ${e.message}"
        }
        cargando = false
        refrescando = false
    }

    fun cambiarCarpeta(nueva: String) {
        carpeta = nueva
        seleccion = emptySet()
        filtro = filtro.copy(texto = "")
    }

    fun rutaDe(item: Item): String = if (carpeta.isEmpty()) item.nombre else "$carpeta/${item.nombre}"

    fun alternarSeleccion(item: Item) {
        seleccion = if (item.nombre in seleccion) seleccion - item.nombre else seleccion + item.nombre
    }

    // Descarga en segundo plano a Descargas/NAS con progreso en la notificación
    fun descargar(items: List<Item>) {
        val archivos = items.filter { !it.esCarpeta }.map { rutaDe(it) to it }
        if (archivos.isEmpty()) {
            mensaje = "Las carpetas no se pueden descargar, elige archivos"
            return
        }
        seleccion = emptySet()
        mensaje = "Descargando ${archivos.size} archivo(s) a Descargas/$CARPETA_DESCARGAS"
        val faltan = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT <= 28) add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (faltan.isEmpty()) {
            iniciarDescarga(context, archivos)
        } else {
            pendienteDescarga = archivos
            permisoDescarga.launch(faltan.toTypedArray())
        }
    }

    // Imágenes: visor propio. Resto: se baja a la caché y se abre directo (APK -> instalador)
    fun abrirArchivo(item: Item) {
        if (esImagen(item.nombre)) {
            visor = item
            return
        }
        if (trabajoAbrir?.isActive == true) return
        val ruta = rutaDe(item)
        abriendo = Triple(item.nombre, 0L, item.tamano ?: -1L)
        trabajoAbrir = scope.launch {
            try {
                val archivo = withContext(Dispatchers.IO) {
                    val trabajo = coroutineContext[Job]
                    val destino = File(carpetaAbrir(context), item.nombre)
                    var ultimoAviso = 0L
                    destino.outputStream().use { out ->
                        descargarConProgreso(ruta, out) { bajado, total ->
                            if (trabajo?.isActive == false) throw CancellationException()
                            val ahora = System.currentTimeMillis()
                            if (ahora - ultimoAviso > 150 || bajado == total) {
                                ultimoAviso = ahora
                                abriendo = Triple(item.nombre, bajado, if (total > 0) total else item.tamano ?: -1L)
                            }
                        }
                    }
                    destino
                }
                abriendo = null
                abrirArchivoLocal(context, archivo)?.let { mensaje = it }
            } catch (e: CancellationException) {
                mensaje = ""
            } catch (e: Exception) {
                mensaje = "❌ No se pudo abrir: ${e.message}"
            } finally {
                abriendo = null
            }
        }
    }

    // Descarga los archivos a la caché y abre el menú de compartir de Android
    fun compartir(items: List<Item>) {
        val archivos = items.filter { !it.esCarpeta }
        if (archivos.isEmpty()) {
            mensaje = "Las carpetas no se pueden compartir, elige archivos"
            return
        }
        scope.launch {
            cargando = true
            mensaje = "Preparando ${archivos.size} archivo(s) para compartir..."
            try {
                val locales = withContext(Dispatchers.IO) {
                    val dir = carpetaCompartir(context)
                    archivos.map { item ->
                        File(dir, item.nombre).also { descargarRemoto(rutaDe(item), it) }
                    }
                }
                abrirCompartir(context, locales)
                mensaje = ""
                seleccion = emptySet()
            } catch (e: Exception) {
                mensaje = "❌ No se pudo compartir: ${e.message}"
            }
            cargando = false
        }
    }

    fun borrarItems(items: List<Item>) {
        scope.launch {
            cargando = true
            try {
                withContext(Dispatchers.IO) { items.forEach { borrarRemoto(rutaDe(it)) } }
                mensaje = "🗑 Eliminados: ${items.size}"
                seleccion = emptySet()
                recarga++
            } catch (e: Exception) {
                mensaje = "❌ Error al eliminar: ${e.message}"
                recarga++
            }
            cargando = false
        }
    }

    fun moverItems(items: List<Item>, destino: String) {
        scope.launch {
            cargando = true
            try {
                val rutas = items.map { rutaDe(it) }
                withContext(Dispatchers.IO) { rutas.forEach { moverRemoto(it, destino) } }
                mensaje = "✅ Movidos ${items.size} a /$destino"
                seleccion = emptySet()
                recarga++
            } catch (e: Exception) {
                mensaje = "❌ Error al mover: ${e.message}"
                recarga++
            }
            cargando = false
        }
    }

    fun crearCarpeta(nombre: String) {
        scope.launch {
            cargando = true
            try {
                val ruta = if (carpeta.isEmpty()) nombre else "$carpeta/$nombre"
                withContext(Dispatchers.IO) { crearCarpetaRemoto(ruta) }
                mensaje = "✅ Carpeta creada: $nombre"
                recarga++
            } catch (e: Exception) {
                mensaje = "❌ No se pudo crear la carpeta: ${e.message}"
            }
            cargando = false
        }
    }

    fun buscarActualizacion() {
        scope.launch {
            cargando = true
            try {
                val ultima = withContext(Dispatchers.IO) { Updater.ultimaVersion() }
                val actual = Updater.versionActual(context)
                when {
                    ultima == null -> mensaje = "No hay ninguna versión publicada en GitHub"
                    Updater.esMasNueva(ultima.version, actual) -> actualizacion = ultima
                    else -> mensaje = "✅ Ya tienes la última versión ($actual)"
                }
            } catch (e: Exception) {
                mensaje = "❌ No se pudo buscar actualización: ${e.message}"
            }
            cargando = false
        }
    }

    fun actualizar(release: Updater.Release) {
        actualizacion = null
        scope.launch {
            cargando = true
            try {
                val apk = File(context.getExternalFilesDir(null) ?: context.filesDir, "update.apk")
                withContext(Dispatchers.IO) { Updater.descargarApk(release.apkUrl, apk) }
                Updater.instalar(context, apk)
            } catch (e: Exception) {
                mensaje = "❌ Error al actualizar: ${e.message}"
            }
            cargando = false
        }
    }

    // Varios archivos a la vez; la subida corre en el servicio de primer plano
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (subida.activa) {
            mensaje = "Ya hay una subida en curso, espera a que termine"
            return@rememberLauncherForActivityResult
        }
        val intent = Intent(context, UploadService::class.java).apply {
            putExtra("carpeta", carpeta)
            putStringArrayListExtra("uris", ArrayList(uris.map { it.toString() }))
        }
        ContextCompat.startForegroundService(context, intent)
        mensaje = "Subiendo ${uris.size} archivo(s) en segundo plano"
    }

    Scaffold(
        containerColor = Fondo,
        topBar = {
            if (modoSeleccion) {
                TopAppBar(
                    title = {
                        Text("${seleccion.size}", fontWeight = FontWeight.Bold, color = Color.White)
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Naranja),
                    navigationIcon = {
                        TextButton(onClick = { seleccion = emptySet() }) {
                            Text("✕", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        TextButton(onClick = { seleccion = visibles.map { it.nombre }.toSet() }) {
                            Text("Todos", color = Color.White)
                        }
                        TextButton(onClick = { descargar(elementos.filter { it.nombre in seleccion }) }) {
                            Text("Descargar", color = Color.White)
                        }
                        TextButton(onClick = { compartir(elementos.filter { it.nombre in seleccion }) }) {
                            Text("Compartir", color = Color.White)
                        }
                        Box {
                            TextButton(onClick = { menuSeleccion = true }) {
                                Text("⋮", color = Color.White, fontSize = 20.sp)
                            }
                            DropdownMenu(expanded = menuSeleccion, onDismissRequest = { menuSeleccion = false }) {
                                DropdownMenuItem(
                                    text = { Text("Mover a...") },
                                    onClick = { menuSeleccion = false; aMover = elementos.filter { it.nombre in seleccion } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Eliminar", color = Color(0xFFB91C1C)) },
                                    onClick = { menuSeleccion = false; aBorrar = elementos.filter { it.nombre in seleccion } }
                                )
                            }
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = { Text("Mi NAS", fontWeight = FontWeight.Bold, color = Color.White) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Morado),
                    actions = {
                        TextButton(onClick = { mostrarAjustes = true }) {
                            Text("Ajustes", color = Color.White)
                        }
                        TextButton(onClick = { buscarActualizacion() }) {
                            Text("Actualizar", color = Color.White)
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!modoSeleccion) {
                ExtendedFloatingActionButton(
                    onClick = { selector.launch("*/*") },
                    containerColor = Naranja,
                    contentColor = Color.White,
                    icon = { Text("⬆") },
                    text = { Text("Subir") }
                )
            }
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .fillMaxSize()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 12.dp)
            ) {
                volumenes.forEach { v ->
                    val color = when {
                        v.activo -> Verde
                        v.conectado -> Azul
                        else -> Gris
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { activarVolumenRemoto(v.id) }
                                    cambiarCarpeta("")
                                    recarga++
                                } catch (e: Exception) {
                                    mensaje = "No se pudo cambiar: ${e.message}"
                                }
                            }
                        },
                        enabled = v.conectado && !v.activo,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = color,
                            disabledContainerColor = color,
                            disabledContentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(v.nombre + if (v.activo) "  ✔" else "")
                    }
                }
            }

            volumenes.filter { it.conectado && it.total != null }.forEach { v ->
                val total = v.total ?: 1L
                val usado = v.usado ?: 0L
                val libre = v.libre ?: 0L
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(v.nombre, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                "${formatoTamano(usado)} de ${formatoTamano(total)}",
                                color = Gris,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (usado.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = if (v.activo) Verde else Azul
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("Libre: ${formatoTamano(libre)}", color = Gris, fontSize = 12.sp)
                    }
                }
            }

            if (subida.activa) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "Subiendo ${subida.hechos + 1} de ${subida.total}: ${subida.actual}",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { subida.porcentaje / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = Naranja
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("${subida.porcentaje}%", color = Gris, fontSize = 12.sp)
                    }
                }
            }

            if (descarga.activa) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            (if (descarga.cantidad > 1) "Descargando ${descarga.indice} de ${descarga.cantidad}: " else "Descargando: ") +
                                descarga.actual,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        if (descarga.total > 0) {
                            LinearProgressIndicator(
                                progress = { descarga.porcentaje / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = Azul
                            )
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Azul)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (descarga.total > 0)
                                "${formatoTamano(descarga.bajado)} de ${formatoTamano(descarga.total)} · ${descarga.porcentaje}%"
                            else formatoTamano(descarga.bajado),
                            color = Gris,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (carpeta.isNotEmpty()) {
                        TextButton(onClick = { cambiarCarpeta(carpeta.substringBeforeLast('/', "")) }) {
                            Text("⬅ Atrás", color = Morado, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "/$carpeta",
                        color = Gris,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    if (!modoSeleccion) {
                        TextButton(onClick = { nombreNueva = ""; mostrarNueva = true }) {
                            Text("+ Carpeta", color = Naranja, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            BarraFiltros(filtro = filtro, onCambio = { filtro = it })

            if (cargando && !refrescando) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    color = Naranja
                )
            }
            if (mensaje.isNotEmpty()) {
                Text(
                    mensaje,
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = Morado,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Deslizar hacia abajo recarga volúmenes y la carpeta actual
            PullToRefreshBox(
                isRefreshing = refrescando,
                onRefresh = { refrescando = true; recarga++ },
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 90.dp)
            ) {
                if (visibles.isEmpty() && !cargando) {
                    item {
                        Text(
                            if (elementos.isNotEmpty() && filtro.activo) "Ningún archivo coincide con el filtro" else "Carpeta vacía",
                            color = Gris,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                items(visibles, key = { it.nombre }) { item ->
                    FilaArchivo(
                        item = item,
                        seleccionado = item.nombre in seleccion,
                        modoSeleccion = modoSeleccion,
                        onTocar = { alternarSeleccion(item) },
                        onMantener = { alternarSeleccion(item) },
                        onAbrir = { cambiarCarpeta(rutaDe(item)) },
                        onVer = { abrirArchivo(item) },
                        onDescargar = { descargar(listOf(item)) },
                        onEliminar = { aBorrar = listOf(item) },
                        onMover = { aMover = listOf(item) },
                        onDetalles = { detalle = item },
                        onCompartir = { compartir(listOf(item)) }
                    )
                }
            }
            }
        }
    }

    if (mostrarAjustes) {
        AlertDialog(
            onDismissRequest = { mostrarAjustes = false },
            title = { Text("Ajustes", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Copia automática de fotos y videos", modifier = Modifier.weight(1f))
                        Switch(
                            checked = backupOn,
                            onCheckedChange = { on ->
                                if (on) {
                                    permisosLauncher.launch(permisosMedia())
                                } else {
                                    desactivarBackup(context)
                                    backupOn = false
                                    mensaje = "Copia automática desactivada"
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Se guarda en Fotos-Telefono/AAAA/MM según la fecha de cada foto. " +
                        "Mientras sube, verás el progreso en la barra de notificaciones.",
                        color = Gris
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Solo con Wi‑Fi", modifier = Modifier.weight(1f))
                        Switch(
                            checked = soloWifi,
                            onCheckedChange = { s ->
                                soloWifi = s
                                preferencias.edit().putBoolean("solo_wifi", s).apply()
                                if (backupOn) programarBackup(context, s)
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mostrarAjustes = false }) { Text("Listo") }
            }
        )
    }

    if (mostrarNueva) {
        AlertDialog(
            onDismissRequest = { mostrarNueva = false },
            title = { Text("Nueva carpeta", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = nombreNueva,
                    onValueChange = { nombreNueva = it.replace("/", "").trim() },
                    singleLine = true,
                    label = { Text("Nombre") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nombre = nombreNueva
                        mostrarNueva = false
                        crearCarpeta(nombre)
                    },
                    enabled = nombreNueva.isNotEmpty()
                ) { Text("Crear") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarNueva = false }) { Text("Cancelar") }
            }
        )
    }

    if (aMover.isNotEmpty()) {
        CarpetaPicker(
            titulo = "Mover ${aMover.size} elemento(s)",
            inicio = carpeta,
            onElegir = { destino ->
                val lista = aMover
                aMover = emptyList()
                moverItems(lista, destino)
            },
            onCerrar = { aMover = emptyList() }
        )
    }

    abriendo?.let { (nombre, bajado, total) ->
        AbriendoDialog(nombre, bajado, total, onCancelar = { trabajoAbrir?.cancel(); abriendo = null })
    }

    visor?.let { item ->
        VisorDialog(
            ruta = rutaDe(item),
            nombre = item.nombre,
            onCerrar = { visor = null }
        )
    }

    if (aBorrar.isNotEmpty()) {
        val lista = aBorrar
        AlertDialog(
            onDismissRequest = { aBorrar = emptyList() },
            title = { Text("¿Eliminar ${lista.size} elemento(s)?", fontWeight = FontWeight.Bold) },
            text = { Text("Se borrarán en el NAS. Las carpetas se borran con todo su contenido. No se puede deshacer.") },
            confirmButton = {
                Button(
                    onClick = { aBorrar = emptyList(); borrarItems(lista) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C))
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { aBorrar = emptyList() }) { Text("Cancelar") }
            }
        )
    }

    if (pedirToken) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Token del NAS", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = tokenEscrito,
                    onValueChange = { tokenEscrito = it.trim() },
                    singleLine = true,
                    label = { Text("Pega tu token") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        TOKEN = tokenEscrito
                        preferencias.edit().putString("token", tokenEscrito).apply()
                        pedirToken = false
                        recarga++
                    },
                    enabled = tokenEscrito.isNotEmpty()
                ) { Text("Guardar") }
            }
        )
    }

    detalle?.let { item ->
        AlertDialog(
            onDismissRequest = { detalle = null },
            title = { Text(item.nombre, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Tipo: ${if (item.esCarpeta) "Carpeta" else "Archivo"}\n" +
                    "Tamaño: ${formatoTamano(item.tamano).ifEmpty { "—" }}\n" +
                    "Subido: ${formatoFecha(item.subido).ifEmpty { "—" }}\n" +
                    "Modificado: ${formatoFecha(item.modificado).ifEmpty { "—" }}\n" +
                    "Ubicación: /$carpeta"
                )
            },
            confirmButton = {
                TextButton(onClick = { detalle = null }) { Text("Cerrar") }
            }
        )
    }

    actualizacion?.let { rel ->
        AlertDialog(
            onDismissRequest = { actualizacion = null },
            title = { Text("Nueva versión ${rel.version}", fontWeight = FontWeight.Bold) },
            text = { Text("Hay una actualización disponible. ¿Quieres descargarla e instalarla?") },
            confirmButton = {
                Button(
                    onClick = { actualizar(rel) },
                    colors = ButtonDefaults.buttonColors(containerColor = Verde)
                ) { Text("Actualizar") }
            },
            dismissButton = {
                TextButton(onClick = { actualizacion = null }) { Text("Después") }
            }
        )
    }
}