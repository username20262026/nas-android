package com.juan.nas

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Configuración del servidor SFTP del NAS: usuario, contraseña, puerto y encendido
@Composable
fun SftpDialog(onMensaje: (String) -> Unit, onCerrar: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var info by remember { mutableStateOf<SftpInfo?>(null) }
    var error by remember { mutableStateOf("") }
    var guardando by remember { mutableStateOf(false) }
    var desbloqueando by remember { mutableStateOf<String?>(null) }

    var activo by remember { mutableStateOf(false) }
    var usuario by remember { mutableStateOf("") }
    var contrasena by remember { mutableStateOf("") }
    var verContrasena by remember { mutableStateOf(false) }
    var puerto by remember { mutableStateOf("2222") }

    fun cargarCampos(i: SftpInfo) {
        info = i
        activo = i.activo
        usuario = i.usuario
        puerto = i.puerto.toString()
        contrasena = ""
    }

    LaunchedEffect(Unit) {
        try {
            cargarCampos(withContext(Dispatchers.IO) { sftpRemoto() })
        } catch (e: Exception) {
            error = "No se pudo leer la configuración: ${e.message}"
        }
    }

    fun copiar(texto: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("SFTP", texto))
        onMensaje("Copiado")
    }

    fun guardar() {
        val p = puerto.toIntOrNull()
        if (p == null) { error = "Puerto inválido"; return }
        guardando = true
        error = ""
        scope.launch {
            try {
                val nueva = withContext(Dispatchers.IO) { guardarSftpRemoto(activo, usuario.trim(), contrasena, p) }
                cargarCampos(nueva)
                onMensaje(
                    when {
                        nueva.error != null -> "❌ SFTP no pudo iniciar: ${nueva.error}"
                        nueva.escuchando -> "✅ SFTP activo en el puerto ${nueva.puerto}"
                        else -> "SFTP desactivado"
                    }
                )
            } catch (e: Exception) {
                error = e.message ?: "Error al guardar"
            }
            guardando = false
        }
    }

    fun desbloquear(ip: String) {
        desbloqueando = ip
        error = ""
        scope.launch {
            try {
                // Solo se actualiza la lista: no se pisan los campos que estés editando
                info = withContext(Dispatchers.IO) { desbloquearIpRemoto(ip) }
                onMensaje("✅ IP $ip desbloqueada")
            } catch (e: Exception) {
                error = "No se pudo desbloquear: ${e.message}"
                try { info = withContext(Dispatchers.IO) { sftpRemoto() } } catch (_: Exception) {}
            }
            desbloqueando = null
        }
    }

    val i = info
    val faltaContrasena = activo && contrasena.isEmpty() && i?.tieneContrasena != true

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Servidor SFTP", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (i == null && error.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    return@Column
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Acceso SFTP", fontSize = 17.sp)
                        Text(
                            when {
                                i?.error != null -> "Error: ${i.error}"
                                i?.escuchando == true -> "Encendido"
                                else -> "Apagado"
                            },
                            color = if (i?.error != null) Rojo else Gris, fontSize = 14.sp
                        )
                    }
                    Switch(checked = activo, onCheckedChange = { activo = it })
                }
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = usuario,
                    onValueChange = { usuario = it.trim() },
                    singleLine = true,
                    label = { Text("Usuario") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = contrasena,
                    onValueChange = { contrasena = it },
                    singleLine = true,
                    label = { Text(if (i?.tieneContrasena == true) "Nueva contraseña (vacío = no cambiar)" else "Contraseña") },
                    visualTransformation = if (verContrasena) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(onClick = { verContrasena = !verContrasena }) {
                            Text(if (verContrasena) "Ocultar" else "Ver")
                        }
                    },
                    supportingText = { Text("Mínimo 10 caracteres") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = puerto,
                    onValueChange = { puerto = it.filter(Char::isDigit).take(5) },
                    singleLine = true,
                    label = { Text("Puerto") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                if (i != null && i.escuchando && i.usuario.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("Cómo conectarse", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    if (i.hostPublico.isNotEmpty()) {
                        DatoConexion("Desde Internet", "sftp://${i.usuario}@${i.hostPublico}:${i.puerto}", ::copiar)
                    }
                    DatoConexion("En casa", "sftp://${i.usuario}@${i.hostLocal}:${i.puerto}", ::copiar)
                    Text(
                        "Sirve con FileZilla, WinSCP, Cyberduck o el explorador de archivos del teléfono. " +
                        "Verás cada disco del NAS como una carpeta. Para usarlo fuera de casa, abre el puerto ${i.puerto} (TCP) " +
                        "en el router hacia ${i.hostLocal}.",
                        color = Gris, fontSize = 14.sp
                    )
                    if (i.huella.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Huella del servidor (para verificar la primera conexión):", color = Gris, fontSize = 13.sp)
                        Text(i.huella, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }

                if (i != null && i.ipsBloqueadas.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("IPs bloqueadas", fontWeight = FontWeight.Bold)
                    Text(
                        "Se bloquean 30 minutos tras 5 contraseñas incorrectas. " +
                        "Desbloquea solo las que reconozcas.",
                        color = Gris, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    i.ipsBloqueadas.forEach { b ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .background(AcentoSuave, RoundedCornerShape(10.dp))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(b.ip, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                                Text("hasta las ${b.hasta.substringAfter('T').take(5)}", color = Gris, fontSize = 13.sp)
                            }
                            TextButton(
                                onClick = { desbloquear(b.ip) },
                                enabled = desbloqueando == null
                            ) { Text(if (desbloqueando == b.ip) "…" else "Desbloquear") }
                        }
                    }
                }

                if (error.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(error, color = Rojo)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { guardar() },
                enabled = !guardando && i != null && !faltaContrasena && usuario.length >= 3,
                shape = RoundedCornerShape(10.dp)
            ) { Text(if (guardando) "Guardando…" else "Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cerrar") }
        }
    )
}

@Composable
private fun DatoConexion(titulo: String, valor: String, onCopiar: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .background(AcentoSuave, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(titulo, color = Gris, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(valor, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { onCopiar(valor) }) { Text("Copiar") }
        }
    }
}
