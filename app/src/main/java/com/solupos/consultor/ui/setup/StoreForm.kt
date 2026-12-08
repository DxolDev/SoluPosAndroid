package com.solupos.consultor.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.solupos.consultor.config.StoreConfig
import com.solupos.consultor.pos.LoginCheck
import com.solupos.consultor.pos.StoreConnectionProvider
import com.solupos.consultor.security.PinCrypto

/** Motivo visible de un login fallido en "Probar y guardar". */
fun LoginCheck.errorMessage(): String? = when (this) {
    LoginCheck.Ok -> null
    LoginCheck.WrongCredentials -> "Usuario o contraseña incorrectos"
    LoginCheck.StoreNotFound -> "No se encontró la tienda. Revise la dirección y la conexión a internet."
    LoginCheck.Offline -> "Sin internet. Revise la conexión e intente de nuevo."
}

/** Prueba el login con la configuración nueva; devuelve el motivo si falla. */
suspend fun testLogin(config: StoreConfig): String? = StoreConnectionProvider.create(config).login().errorMessage()

@Composable
fun StoreFields(
    url: String, onUrl: (String) -> Unit,
    username: String, onUsername: (String) -> Unit,
    password: String, onPassword: (String) -> Unit,
    passwordLabel: String = "Contraseña del POS"
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = url, onValueChange = onUrl, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Tienda") },
            supportingText = { Text("Solo el nombre (por ejemplo: avitec) o la dirección https") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedTextField(
            value = username, onValueChange = onUsername, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Usuario del POS") }
        )
        OutlinedTextField(
            value = password, onValueChange = onPassword, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(passwordLabel) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
    }
}

@Composable
fun PinFields(pin: String, onPin: (String) -> Unit, confirm: String, onConfirm: (String) -> Unit, label: String = "PIN") {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = pin, onValueChange = { onPin(it.filter(Char::isDigit).take(PinCrypto.MAX_LENGTH)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("$label (${PinCrypto.MIN_LENGTH} a ${PinCrypto.MAX_LENGTH} dígitos)") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
        OutlinedTextField(
            value = confirm, onValueChange = { onConfirm(it.filter(Char::isDigit).take(PinCrypto.MAX_LENGTH)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Confirmar $label") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
    }
}
