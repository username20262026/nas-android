package com.juan.nas

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme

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
                )
            ) {
                NasScreen()
            }
        }
    }
}
