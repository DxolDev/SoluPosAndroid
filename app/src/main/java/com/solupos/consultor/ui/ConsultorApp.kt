package com.solupos.consultor.ui

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.solupos.consultor.config.ConfigStore
import com.solupos.consultor.pos.StoreConnectionProvider
import com.solupos.consultor.security.KioskPinStore
import com.solupos.consultor.ui.consult.ConsultScreen
import com.solupos.consultor.ui.settings.SettingsScreen
import com.solupos.consultor.ui.setup.SetupScreen

/**
 * Raíz de la app. Sin configuración se muestra la Configuración inicial; con
 * ella, Consulta, y Ajustes solo después del PIN.
 */
@Composable
fun ConsultorApp(configStore: ConfigStore, pinStore: KioskPinStore) {
    val activity = LocalContext.current as? Activity
    var config by remember { mutableStateOf(configStore.load()) }
    var kioskMode by remember { mutableStateOf(configStore.kioskMode) }
    var inSettings by remember { mutableStateOf(false) }
    // Una conexión por configuración: al cambiarla se empieza con sesión nueva.
    val connection = remember(config) { config?.let(StoreConnectionProvider::create) }

    LaunchedEffect(kioskMode, config) { activity?.applyLockTask(kioskMode && config != null) }

    val current = config
    when {
        current == null || connection == null -> SetupScreen(onSaved = { saved, pin ->
            configStore.save(saved)
            pinStore.setPin(pin)
            config = saved
        })

        inSettings -> SettingsScreen(
            current = current,
            kioskMode = kioskMode,
            onSaveStore = { configStore.save(it); config = it },
            onChangePin = pinStore::setPin,
            onKioskMode = { configStore.kioskMode = it; kioskMode = it },
            onClearAll = {
                configStore.clear()
                pinStore.clear()
                kioskMode = false
                inSettings = false
                config = null
            },
            onBack = { inSettings = false }
        )

        else -> ConsultScreen(catalog = connection, pinStore = pinStore, onOpenSettings = { inSettings = true })
    }
}

/** Fija o suelta la pantalla solo si cambia, para no pedir confirmación en cada recreación. */
private fun Activity.applyLockTask(locked: Boolean) {
    val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val isLocked = manager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    runCatching {
        if (locked && !isLocked) startLockTask()
        if (!locked && isLocked) stopLockTask()
    }
}
