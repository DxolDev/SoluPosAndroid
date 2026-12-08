package com.solupos.escaner

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.solupos.escaner.config.ConfigStore
import com.solupos.escaner.security.KioskPinStore
import com.solupos.escaner.ui.EscanerApp
import com.solupos.escaner.ui.theme.EscanerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La pantalla no se apaga mientras la app está abierta.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val configStore = ConfigStore(applicationContext)
        val pinStore = KioskPinStore(applicationContext)
        setContent {
            EscanerTheme {
                EscanerApp(configStore, pinStore)
            }
        }
    }
}
