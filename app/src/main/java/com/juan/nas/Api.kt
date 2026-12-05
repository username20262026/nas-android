package com.juan.nas

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// Dirección dentro de casa y dirección remota (HTTPS por Caddy)
const val BASE_LOCAL = "http://192.168.100.90:8000"
const val BASE_REMOTA = "https://nass993.duckdns.org"

// Se llena al arrancar desde las preferencias guardadas en el teléfono
var TOKEN = ""

private var baseActiva = ""
private var baseMomento = 0L

data class Item(
    val nombre: String,
    val esCarpeta: Boolean,
    val tamano: Long?,
    val modificado: String?,
    val subido: String? = modificado,
    // Enlace público (sin token) si el archivo o carpeta está compartido
    val publico: String? = null
)

// "2026-12-01T18:30:05" -> "01/12/2026 18:30"
fun formatoFecha(iso: String?): String {
    if (iso.isNullOrEmpty() || iso.length < 16) return iso ?: ""
    return "${iso.substring(8, 10)}/${iso.substring(5, 7)}/${iso.substring(0, 4)} ${iso.substring(11, 16)}"
}
data class Volumen(
    val id: String,
    val nombre: String,
    val conectado: Boolean,
    val activo: Boolean,
    val total: Long?,
    val usado: Long?,
    val libre: Long?
)

fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

fun formatoTamano(bytes: Long?): String {
    if (bytes == null) return ""
    if (bytes < 1024) return "$bytes B"
    val u = listOf("KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var i = -1
    while (v >= 1024 && i < u.size - 1) { v /= 1024; i++ }
    return "%.1f %s".format(v, u[i])
}

// Prueba la dirección de casa primero; si no responde, usa la remota.
fun base(): String {
    val ahora = System.currentTimeMillis()
    if (baseActiva.isNotEmpty() && ahora - baseMomento < 60_000) return baseActiva

    var elegida = BASE_REMOTA
    for (candidata in listOf(BASE_LOCAL, BASE_REMOTA)) {
        try {
            val c = URL("$candidata/api/volumenes").openConnection() as HttpURLConnection
            c.connectTimeout = 1500
            c.readTimeout = 1500
            c.responseCode
            c.disconnect()
            elegida = candidata
            break
        } catch (e: Exception) {
            // no responde, probamos la siguiente
        }
    }
    baseActiva = elegida
    baseMomento = ahora
    return elegida
}

private fun conexion(ruta: String, metodo: String = "GET"): HttpURLConnection {
    val c = URL(base() + ruta).openConnection() as HttpURLConnection
    c.requestMethod = metodo
    c.connectTimeout = 10_000
    c.readTimeout = 60_000
    c.setRequestProperty("Authorization", "Bearer $TOKEN")
    return c
}

fun leerTexto(c: HttpURLConnection): String {
    if (c.responseCode !in 200..299) throw Exception("código ${c.responseCode}")
    return c.inputStream.bufferedReader().readText()
}

fun listarRemoto(carpeta: String): List<Item> {
    val arr = JSONObject(leerTexto(conexion("/api/listar?carpeta=${enc(carpeta)}"))).getJSONArray("elementos")
    return (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        val modificado = if (o.isNull("modificado")) null else o.getString("modificado")
        Item(
            o.getString("nombre"),
            o.getBoolean("es_carpeta"),
            if (o.isNull("tamano")) null else o.getLong("tamano"),
            modificado,
            // Servidores viejos no mandan "subido": usamos la fecha de modificación
            if (!o.has("subido") || o.isNull("subido")) modificado else o.getString("subido"),
            if (!o.has("publico") || o.isNull("publico")) null else o.getString("publico")
        )
    }
}

fun volumenesRemotos(): List<Volumen> {
    val arr = JSONArray(leerTexto(conexion("/api/volumenes")))
    return (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        Volumen(
            id = o.getString("id"),
            nombre = o.getString("nombre"),
            conectado = o.getBoolean("conectado"),
            activo = o.getBoolean("activo"),
            total = if (o.isNull("total")) null else o.getLong("total"),
            usado = if (o.isNull("usado")) null else o.getLong("usado"),
            libre = if (o.isNull("libre")) null else o.getLong("libre")
        )
    }
}

fun activarVolumenRemoto(id: String) {
    leerTexto(conexion("/api/volumen-activo?id=${enc(id)}", "POST"))
}

// Sube desde un stream por bloques y avisa el avance en bytes enviados
fun subirStream(
    carpeta: String,
    nombre: String,
    input: InputStream,
    mime: String = "application/octet-stream",
    onProgreso: (Long) -> Unit = {}
) {
    val limite = "----NasLimite" + System.currentTimeMillis()
    val c = conexion("/api/subir?carpeta=${enc(carpeta)}", "POST")
    c.doOutput = true
    c.setChunkedStreamingMode(64 * 1024)
    c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$limite")
    DataOutputStream(c.outputStream).use { out ->
        out.writeBytes("--$limite\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"archivo\"; filename=\"${nombre.replace("\"", "")}\"\r\n")
        out.writeBytes("Content-Type: $mime\r\n\r\n")
        val buffer = ByteArray(64 * 1024)
        var enviado = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            enviado += n
            onProgreso(enviado)
        }
        out.writeBytes("\r\n--$limite--\r\n")
    }
    if (c.responseCode !in 200..299) throw Exception("código ${c.responseCode}")
}

fun descargarBytes(ruta: String): ByteArray {
    val c = conexion("/api/descargar?ruta=${enc(ruta)}")
    if (c.responseCode !in 200..299) throw Exception("código ${c.responseCode}")
    return c.inputStream.use { it.readBytes() }
}

fun descargarRemoto(ruta: String, destino: File) {
    val c = conexion("/api/descargar?ruta=${enc(ruta)}")
    if (c.responseCode !in 200..299) throw Exception("código ${c.responseCode}")
    c.inputStream.use { input -> destino.outputStream().use { input.copyTo(it) } }
}

// Descarga por bloques avisando (bytes bajados, total). Total = -1 si el servidor no lo informa.
fun descargarConProgreso(ruta: String, destino: java.io.OutputStream, onProgreso: (Long, Long) -> Unit) {
    val c = conexion("/api/descargar?ruta=${enc(ruta)}")
    c.readTimeout = 120_000
    if (c.responseCode !in 200..299) throw Exception("código ${c.responseCode}")
    val total = c.contentLengthLong
    c.inputStream.use { input ->
        val buffer = ByteArray(64 * 1024)
        var bajado = 0L
        onProgreso(0, total)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            destino.write(buffer, 0, n)
            bajado += n
            onProgreso(bajado, total)
        }
        if (total > 0 && bajado < total) throw Exception("conexión cortada")
    }
}

fun borrarRemoto(ruta: String) {
    leerTexto(conexion("/api/borrar?ruta=${enc(ruta)}", "DELETE"))
}

fun crearCarpetaRemoto(ruta: String) {
    leerTexto(conexion("/api/crear-carpeta?ruta=${enc(ruta)}", "POST"))
}

// Crea (o devuelve si ya existe) el enlace público y regresa la URL
fun hacerPublicoRemoto(ruta: String): String =
    JSONObject(leerTexto(conexion("/api/publico?ruta=${enc(ruta)}", "POST"))).getString("url")

fun quitarPublicoRemoto(ruta: String) {
    leerTexto(conexion("/api/publico?ruta=${enc(ruta)}", "DELETE"))
}

// ---------- Servidor SFTP ----------

data class SftpInfo(
    val activo: Boolean,
    val puerto: Int,
    val usuario: String,
    val tieneContrasena: Boolean,
    val hostLocal: String,
    val hostPublico: String,
    val huella: String,
    val escuchando: Boolean,
    val error: String?,
    val bloqueadas: Int,
    val ipsBloqueadas: List<IpBloqueada> = emptyList()
)

// IP bloqueada por intentos fallidos y hasta cuándo ("2026-12-04T13:15:37")
data class IpBloqueada(val ip: String, val hasta: String)

private fun sftpDesdeJson(o: JSONObject) = SftpInfo(
    activo = o.optBoolean("activo"),
    puerto = o.optInt("puerto", 2222),
    usuario = o.optString("usuario"),
    tieneContrasena = o.optBoolean("tiene_contrasena"),
    hostLocal = o.optString("host_local"),
    hostPublico = o.optString("host_publico"),
    huella = o.optString("huella"),
    escuchando = o.optBoolean("escuchando"),
    error = if (o.isNull("error")) null else o.optString("error"),
    bloqueadas = o.optInt("bloqueadas"),
    ipsBloqueadas = o.optJSONArray("ips_bloqueadas")?.let { arr ->
        (0 until arr.length()).map {
            val b = arr.getJSONObject(it)
            IpBloqueada(b.optString("ip"), b.optString("hasta"))
        }
    } ?: emptyList()
)

fun desbloquearIpRemoto(ip: String): SftpInfo =
    sftpDesdeJson(JSONObject(leerTexto(conexion("/api/sftp/bloqueo?ip=${enc(ip)}", "DELETE"))))

fun sftpRemoto(): SftpInfo = sftpDesdeJson(JSONObject(leerTexto(conexion("/api/sftp"))))

// Solo se envía la contraseña si se escribió una nueva
fun guardarSftpRemoto(activo: Boolean, usuario: String, contrasena: String, puerto: Int): SftpInfo {
    val cuerpo = JSONObject()
        .put("activo", activo)
        .put("usuario", usuario)
        .put("puerto", puerto)
    if (contrasena.isNotEmpty()) cuerpo.put("contrasena", contrasena)
    val c = conexion("/api/sftp", "POST")
    c.doOutput = true
    c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
    c.outputStream.use { it.write(cuerpo.toString().toByteArray()) }
    if (c.responseCode !in 200..299) {
        // El servidor explica el motivo en "detail"
        val detalle = c.errorStream?.bufferedReader()?.readText()?.let {
            try { JSONObject(it).optString("detail") } catch (e: Exception) { null }
        }
        throw Exception(detalle?.takeIf { it.isNotEmpty() } ?: "código ${c.responseCode}")
    }
    return sftpDesdeJson(JSONObject(c.inputStream.bufferedReader().readText()))
}

fun moverRemoto(origen: String, destino: String) {
    leerTexto(conexion("/api/mover?origen=${enc(origen)}&destino=${enc(destino)}", "POST"))
}

fun nombreArchivo(resolver: ContentResolver, uri: Uri): String {
    resolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val i = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0) return cursor.getString(i)
        }
    }
    return "archivo_${System.currentTimeMillis()}"
}

fun tamanoArchivo(resolver: ContentResolver, uri: Uri): Long {
    resolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val i = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (i >= 0 && !cursor.isNull(i)) return cursor.getLong(i)
        }
    }
    return -1L
}
// ---------- Edición: renombrar y editar archivos de texto ----------

val EXTENSIONES_TEXTO = setOf(
    "txt", "md", "markdown", "rst", "log", "csv", "tsv", "json", "jsonl", "xml", "yaml", "yml",
    "toml", "ini", "cfg", "conf", "env", "properties", "gradle", "kts", "kt", "java", "py", "js",
    "mjs", "cjs", "ts", "tsx", "jsx", "c", "h", "cpp", "hpp", "cc", "cs", "go", "rs", "rb", "php",
    "swift", "dart", "lua", "sh", "bash", "ps1", "bat", "cmd", "sql", "css", "scss", "html", "htm",
    "vue", "svelte", "r", "m", "pl", "gitignore", "dockerfile", "makefile", "srt", "vtt",
    "lock", "plist", "pro", "cmake", "gd", "proto", "graphql", "tf", "nix", "sln", "csproj"
)

fun esTexto(nombre: String): Boolean =
    nombre.startsWith(".") || nombre.substringAfterLast('.', "").lowercase() in EXTENSIONES_TEXTO

data class TextoRemoto(val texto: String, val codificacion: String, val bom: Boolean)

// Lanza Exception con el mensaje del servidor (p. ej. "No es un archivo de texto")
private fun errorDe(c: HttpURLConnection): Exception {
    val detalle = try {
        JSONObject(c.errorStream?.bufferedReader()?.readText() ?: "").optString("detail")
    } catch (e: Exception) { "" }
    return Exception(detalle.ifEmpty { "código ${c.responseCode}" })
}

fun leerTextoRemoto(ruta: String): TextoRemoto {
    val c = conexion("/api/texto?ruta=${enc(ruta)}")
    if (c.responseCode !in 200..299) throw errorDe(c)
    val o = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).readText())
    return TextoRemoto(o.getString("texto"), o.optString("codificacion", "utf-8"), o.optBoolean("bom", false))
}

fun guardarTextoRemoto(ruta: String, texto: String, codificacion: String = "utf-8", bom: Boolean = false) {
    val c = conexion("/api/texto?ruta=${enc(ruta)}", "PUT")
    c.doOutput = true
    c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
    val cuerpo = JSONObject().put("texto", texto).put("codificacion", codificacion).put("bom", bom).toString()
    c.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }
    if (c.responseCode !in 200..299) throw errorDe(c)
}

fun renombrarRemoto(ruta: String, nombre: String) {
    val c = conexion("/api/renombrar?ruta=${enc(ruta)}&nombre=${enc(nombre)}", "POST")
    if (c.responseCode !in 200..299) throw errorDe(c)
}
