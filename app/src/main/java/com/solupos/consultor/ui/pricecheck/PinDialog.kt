package com.solupos.consultor.ui.pricecheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.solupos.consultor.security.KioskPinStore
import com.solupos.consultor.security.PinCheck
import com.solupos.consultor.security.PinCrypto

/** Pide el PIN de administrador; tras varios fallos el PIN queda bloqueado un tiempo. */
@Composable
fun PinDialog(pinStore: KioskPinStore, onDismiss: () -> Unit, onOk: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var message by remember {
        val locked = pinStore.lockedSeconds()
        mutableStateOf(if (locked > 0) "Demasiados intentos. Espere $locked s." else null)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PIN de administrador") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(PinCrypto.MAX_LENGTH); message = null },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                message?.let { Text(it, color = Color(0xFFB3261E)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when (val r = pinStore.verify(pin)) {
                    PinCheck.Ok -> onOk()
                    is PinCheck.Wrong -> { message = "PIN incorrecto. Intentos restantes: ${r.attemptsBeforeLock}"; pin = "" }
                    is PinCheck.Locked -> { message = "Demasiados intentos. Espere ${r.seconds} s."; pin = "" }
                }
            }) { Text("Abrir ajustes") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
