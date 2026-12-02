package com.juan.nas

import androidx.compose.ui.graphics.Color

// Paleta minimalista: neutros + un solo color de acento
val Acento = Color(0xFF6C4BFF)
val AcentoSuave = Color(0xFFF1EEFF)
val Texto = Color(0xFF18181B)
val Texto2 = Color(0xFF71717A)
val Texto3 = Color(0xFFA1A1AA)
val Fondo = Color(0xFFFAFAFA)
val Superficie = Color(0xFFFFFFFF)
val Borde = Color(0xFFECECEF)
val Rojo = Color(0xFFDC2626)

// Nombres anteriores, apuntando a la nueva paleta
val Morado = Acento
val Azul = Acento
val Naranja = Acento
val Verde = Acento
val Gris = Texto2

// Colores suaves para el ícono de cada tipo de archivo (fondo, texto)
fun coloresTipo(item: Item): Pair<Color, Color> {
    if (item.esCarpeta) return Color(0xFFFEF3C7) to Color(0xFFD97706)
    val e = extension(item.nombre)
    return when {
        e in TipoFiltro.IMAGENES.extensiones -> Color(0xFFE0F2FE) to Color(0xFF0284C7)
        e in TipoFiltro.VIDEOS.extensiones -> Color(0xFFFCE7F3) to Color(0xFFDB2777)
        e in TipoFiltro.AUDIO.extensiones -> Color(0xFFDCFCE7) to Color(0xFF16A34A)
        e in TipoFiltro.DOCUMENTOS.extensiones -> Color(0xFFF1F5F9) to Color(0xFF475569)
        e == "apk" -> Color(0xFFECFCCB) to Color(0xFF4D7C0F)
        e in TipoFiltro.COMPRIMIDOS.extensiones -> Color(0xFFF3E8FF) to Color(0xFF9333EA)
        else -> Color(0xFFF4F4F5) to Color(0xFF71717A)
    }
}
