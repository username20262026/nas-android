package com.juan.nas

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.unit.sp
import androidx.compose.material3.lightColorScheme

// Letra base un poco más grande que la de Material por defecto
private fun tipografia(): Typography {
    val t = Typography()
    return t.copy(
        bodyLarge = t.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodySmall = t.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = t.labelLarge.copy(fontSize = 16.sp),
        labelMedium = t.labelMedium.copy(fontSize = 14.sp),
        titleMedium = t.titleMedium.copy(fontSize = 18.sp),
        titleLarge = t.titleLarge.copy(fontSize = 23.sp),
        headlineSmall = t.headlineSmall.copy(fontSize = 24.sp)
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Barras del sistema claras con íconos oscuros
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        TOKEN = getSharedPreferences("nas", MODE_PRIVATE).getString("token", "") ?: ""
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Acento,
                    onPrimary = Superficie,
                    primaryContainer = AcentoSuave,
                    onPrimaryContainer = Acento,
                    secondary = Acento,
                    secondaryContainer = AcentoSuave,
                    onSecondaryContainer = Acento,
                    background = Fondo,
                    onBackground = Texto,
                    surface = Superficie,
                    onSurface = Texto,
                    onSurfaceVariant = Texto2,
                    surfaceContainer = Superficie,
                    surfaceContainerLow = Superficie,
                    surfaceContainerHigh = Superficie,
                    surfaceContainerHighest = Fondo,
                    outline = Borde,
                    outlineVariant = Borde,
                    error = Rojo
                ),
                typography = tipografia()
            ) {
                NasScreen()
            }
        }
    }
}
