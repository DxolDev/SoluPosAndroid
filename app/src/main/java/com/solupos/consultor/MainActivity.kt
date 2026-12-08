package com.solupos.consultor

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.solupos.consultor.config.ConfigStore
import com.solupos.consultor.security.KioskPinStore
import com.solupos.consultor.ui.ConsultorApp
import com.solupos.consultor.ui.theme.ConsultorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La pantalla no se apaga mientras la app está abierta.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val configStore = ConfigStore(applicationContext)
        val pinStore = KioskPinStore(applicationContext)
        setContent {
            ConsultorTheme {
                ConsultorApp(configStore, pinStore)
            }
        }
    }
}
