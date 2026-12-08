package com.solupos.consultor.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solupos.consultor.config.FormCheck
import com.solupos.consultor.config.SetupForm
import com.solupos.consultor.config.StoreConfig
import com.solupos.consultor.ui.setup.PinFields
import com.solupos.consultor.ui.setup.StoreFields
import com.solupos.consultor.ui.setup.testLogin
import kotlinx.coroutines.launch

private val ErrorRed = Color(0xFFB3261E)
private val OkGreen = Color(0xFF1B7F4B)

/**
 * Ajustes del encargado (solo con PIN). Atrás o "Volver" regresan a Consulta;
 * nunca se cierra la sesión del POS desde aquí.
 */
@Composable
fun SettingsScreen(
    current: StoreConfig,
    kioskMode: Boolean,
    onSaveStore: (StoreConfig) -> Unit,
    onChangePin: (String) -> Unit,
    onKioskMode: (Boolean) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var confirmClear by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ajustes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Text("Volver") }
        }
        StoreSection(current, onSaveStore)
        HorizontalDivider()
        PinSection(onChangePin)
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Fijar en pantalla (modo quiosco)", fontWeight = FontWeight.SemiBold)
                Text(
                    "El cliente no puede salir de la app. Android pedirá confirmar la primera vez.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = kioskMode, onCheckedChange = onKioskMode)
        }
        HorizontalDivider()
        OutlinedButton(
            onClick = { confirmClear = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
        ) { Text("Borrar configuración") }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("¿Borrar configuración?") },
            text = { Text("Se borran la tienda, el usuario, la contraseña y el PIN de este equipo.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; onClearAll() }) { Text("Borrar", color = ErrorRed) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun StoreSection(current: StoreConfig, onSave: (StoreConfig) -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(current.store.base) }
    var username by remember { mutableStateOf(current.username) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var testing by remember { mutableStateOf(false) }

    fun submit() {
        // Contraseña vacía = se conserva la guardada.
        val config = when (val check = SetupForm.store(url, username, password.ifEmpty { current.password })) {
            is FormCheck.Ok -> check.value
            is FormCheck.Error -> { message = check.message to false; return }
        }
        testing = true
        message = null
        scope.launch {
            val failure = testLogin(config)
            testing = false
            if (failure == null) {
                onSave(config)
                password = ""
                message = "Guardado" to true
            } else {
                message = failure to false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tienda", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        StoreFields(
            url, { url = it }, username, { username = it }, password, { password = it },
            passwordLabel = "Contraseña nueva (vacía = no cambiar)"
        )
        message?.let { (text, ok) -> Text(text, color = if (ok) OkGreen else ErrorRed) }
        Button(onClick = ::submit, enabled = !testing, modifier = Modifier.fillMaxWidth()) {
            if (testing) CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
            else Text("Probar y guardar")
        }
    }
}

@Composable
private fun PinSection(onChangePin: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("PIN de administrador", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        PinFields(pin, { pin = it; message = null }, confirm, { confirm = it; message = null }, label = "PIN nuevo")
        message?.let { (text, ok) -> Text(text, color = if (ok) OkGreen else ErrorRed) }
        Button(
            onClick = {
                val error = SetupForm.pinError(pin, confirm)
                if (error != null) {
                    message = error to false
                } else {
                    onChangePin(pin)
                    pin = ""
                    confirm = ""
                    message = "PIN cambiado" to true
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Cambiar PIN") }
    }
}
