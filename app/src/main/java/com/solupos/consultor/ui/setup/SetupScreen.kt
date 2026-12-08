package com.solupos.consultor.ui.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.solupos.consultor.R
import com.solupos.consultor.config.FormCheck
import com.solupos.consultor.config.SetupForm
import com.solupos.consultor.config.StoreConfig
import com.solupos.consultor.ui.theme.HeroGradientBottom
import com.solupos.consultor.ui.theme.HeroGradientTop
import kotlinx.coroutines.launch

/**
 * Configuración inicial: tienda, usuario y contraseña del POS y PIN de
 * administrador. Solo guarda si el login funciona.
 */
@Composable
fun SetupScreen(onSaved: (StoreConfig, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    fun submit() {
        val config = when (val check = SetupForm.store(url, username, password)) {
            is FormCheck.Ok -> check.value
            is FormCheck.Error -> { error = check.message; return }
        }
        SetupForm.pinError(pin, confirm)?.let { error = it; return }
        error = null
        testing = true
        scope.launch {
            val failure = testLogin(config)
            testing = false
            if (failure == null) onSaved(config, pin) else error = failure
        }
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(HeroGradientTop, HeroGradientBottom)))
                .statusBarsPadding()
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(painterResource(R.drawable.logo_solupos), contentDescription = "SoluPos", modifier = Modifier.height(48.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Configuración inicial", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Datos de la tienda que consultará este equipo y un PIN para abrir los ajustes.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            StoreFields(url, { url = it }, username, { username = it }, password, { password = it })
            PinFields(pin, { pin = it }, confirm, { confirm = it }, label = "PIN de administrador")
            error?.let { Text(it, color = Color(0xFFB3261E)) }
            Button(onClick = ::submit, enabled = !testing, modifier = Modifier.fillMaxWidth()) {
                if (testing) CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
                else Text("Probar y guardar")
            }
        }
    }
}
