package com.solupos.escaner.ui.consult

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.solupos.escaner.R
import com.solupos.escaner.pricecheck.CatalogService
import com.solupos.escaner.pricecheck.CodeInterpreter
import com.solupos.escaner.pricecheck.CodeQuery
import com.solupos.escaner.pricecheck.GuatemalaZone
import com.solupos.escaner.pricecheck.LookupResult
import com.solupos.escaner.pricecheck.NameSearchResult
import com.solupos.escaner.pricecheck.PriceInfo
import com.solupos.escaner.pricecheck.SearchInput
import com.solupos.escaner.pricecheck.SearchRequest
import com.solupos.escaner.pricecheck.formatQuetzales
import com.solupos.escaner.security.KioskPinStore
import com.solupos.escaner.ui.pricecheck.ContinuousScanner
import com.solupos.escaner.ui.pricecheck.PinDialog
import com.solupos.escaner.ui.pricecheck.PriceResultSheet
import com.solupos.escaner.ui.theme.HeroGradientBottom
import com.solupos.escaner.ui.theme.HeroGradientTop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val RESULT_SECONDS = 8L
private const val ERROR_SECONDS = 5L
private const val SETTINGS_HOLD_MS = 3_000L

private sealed interface ConsultState {
    data object Idle : ConsultState
    data object Looking : ConsultState
    data class Showing(val result: LookupResult, val code: String) : ConsultState
    data class Matches(val text: String, val items: List<PriceInfo>) : ConsultState
}

/** Lo que no es una lista de coincidencias se muestra en la hoja de precio. */
private fun NameSearchResult.toState(text: String): ConsultState = when (this) {
    is NameSearchResult.Results ->
        if (items.isEmpty()) ConsultState.Showing(LookupResult.NotFound, text) else ConsultState.Matches(text, items)
    NameSearchResult.Unauthorized -> ConsultState.Showing(LookupResult.Unauthorized, text)
    NameSearchResult.Offline -> ConsultState.Showing(LookupResult.Offline, text)
    is NameSearchResult.Failure -> ConsultState.Showing(LookupResult.Failure(message), text)
}

private fun ConsultState.secondsVisible(): Long? = when (this) {
    is ConsultState.Showing -> if (result is LookupResult.Found) RESULT_SECONDS else ERROR_SECONDS
    is ConsultState.Matches -> RESULT_SECONDS
    ConsultState.Idle, ConsultState.Looking -> null
}

/**
 * Pantalla principal y la única que ve el cliente: escaneo continuo y
 * buscador. Mantener presionado el logo 3 s pide el PIN y abre Ajustes.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ConsultScreen(
    catalog: CatalogService,
    pinStore: KioskPinStore,
    onOpenSettings: () -> Unit,
    onCloseApp: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var state by remember { mutableStateOf<ConsultState>(ConsultState.Idle) }
    var text by remember { mutableStateOf("") }
    var interactions by remember { mutableIntStateOf(0) }
    /** Acción que espera el PIN: abrir Ajustes o cerrar la app. null = sin diálogo. */
    var pinFor by remember { mutableStateOf<PinAction?>(null) }
    val permission = rememberPermissionState(android.Manifest.permission.CAMERA)

    LaunchedEffect(Unit) { if (!permission.status.isGranted) permission.launchPermissionRequest() }

    // Sin interacción, vuelve solo al escaneo y limpia el buscador.
    LaunchedEffect(state, interactions) {
        val seconds = state.secondsVisible() ?: return@LaunchedEffect
        delay(seconds * 1000)
        state = ConsultState.Idle
        text = ""
    }

    fun runLookup(code: String, query: CodeQuery) {
        state = ConsultState.Looking
        scope.launch { state = ConsultState.Showing(catalog.lookup(query), code) }
    }

    fun onScanned(raw: String) {
        if (state != ConsultState.Idle) return
        runLookup(raw, CodeInterpreter.interpret(raw))
    }

    fun onSubmit() {
        focus.clearFocus()
        when (val request = SearchInput.decide(text)) {
            SearchRequest.Empty -> Unit
            is SearchRequest.ByCode -> runLookup(text.trim(), request.query)
            is SearchRequest.ByName -> {
                state = ConsultState.Looking
                scope.launch { state = catalog.searchByName(request.text).toState(request.text) }
            }
        }
    }

    fun reset() {
        state = ConsultState.Idle
        text = ""
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Header(
            onLongHold = { pinFor = PinAction.Settings },
            onSettings = { pinFor = PinAction.Settings },
            onClose = { pinFor = PinAction.Close }
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; interactions++ },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Código o nombre del producto") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() })
                )
                Button(onClick = ::onSubmit, enabled = state != ConsultState.Looking) { Text("Buscar") }
            }
            Text(
                "Escanee su producto",
                fontSize = 28.sp, fontWeight = FontWeight.Bold, color = HeroGradientTop, textAlign = TextAlign.Center
            )
            CameraArea(
                granted = permission.status.isGranted,
                active = state == ConsultState.Idle,
                onCode = ::onScanned,
                onRequestPermission = { permission.launchPermissionRequest() },
                modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()
            )
        }
    }

    val today = LocalDate.now(GuatemalaZone)
    when (val s = state) {
        ConsultState.Looking -> Box(
            Modifier.fillMaxSize().background(Color(0xCC041B4D)),
            contentAlignment = Alignment.Center
        ) { Text("Consultando…", color = Color.White, fontSize = 24.sp) }

        is ConsultState.Showing ->
            PriceResultSheet(
                result = s.result, scannedCode = s.code, today = today,
                onClose = ::reset, onScanAnother = ::reset, loadImage = catalog::image
            )

        is ConsultState.Matches -> MatchesSheet(
            matches = s,
            today = today,
            onPick = { state = ConsultState.Showing(LookupResult.Found(it), it.itemNumber ?: it.itemId.toString()) },
            onClose = ::reset
        )

        ConsultState.Idle -> Unit
    }

    pinFor?.let { action ->
        PinDialog(pinStore = pinStore, onDismiss = { pinFor = null }, onOk = {
            pinFor = null
            when (action) {
                PinAction.Settings -> onOpenSettings()
                PinAction.Close -> onCloseApp()
            }
        })
    }
}

@Composable
private fun Header(onLongHold: () -> Unit, onSettings: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(HeroGradientTop, HeroGradientBottom)))
            .statusBarsPadding()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.logo_solupos),
            contentDescription = "SoluPos",
            modifier = Modifier
                .height(48.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        val job = scope.launch { delay(SETTINGS_HOLD_MS); onLongHold() }
                        tryAwaitRelease()
                        job.cancel()
                    })
                }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            HeaderButton(Icons.Filled.Settings, "Configurar", onSettings)
            HeaderButton(Icons.Filled.Close, "Cerrar la aplicación", onClose)
        }
    }
}

/** Botón discreto del personal en la cabecera; siempre pasa por el PIN. */
@Composable
private fun HeaderButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))
    ) {
        Icon(icon, contentDescription = description, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
    }
}

/** Lo que se hace después de un PIN correcto. */
private enum class PinAction { Settings, Close }

@Composable
private fun CameraArea(
    granted: Boolean,
    active: Boolean,
    onCode: (String) -> Unit,
    onRequestPermission: () -> Unit,
    modifier: Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier.clip(shape).border(2.dp, HeroGradientBottom, shape).background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (granted) {
            ContinuousScanner(modifier = Modifier.fillMaxSize(), active = active, onCode = onCode)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text(
                    "Se necesita permiso de cámara para escanear. También puede escribir el código o el nombre arriba.",
                    color = Color.White, textAlign = TextAlign.Center
                )
                Button(onClick = onRequestPermission, modifier = Modifier.padding(top = 12.dp)) {
                    Text("Permitir cámara")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatchesSheet(
    matches: ConsultState.Matches,
    today: LocalDate,
    onPick: (PriceInfo) -> Unit,
    onClose: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Text(
            "Resultados para \"${matches.text}\"",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
        )
        LazyColumn(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            items(matches.items) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(item) }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(item.displayName, modifier = Modifier.weight(1f))
                    Text(
                        formatQuetzales(item.finalPrice(today)),
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary
                    )
                }
                HorizontalDivider()
            }
        }
    }
}
