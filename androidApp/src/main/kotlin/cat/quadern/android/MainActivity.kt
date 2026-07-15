package cat.quadern.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cat.quadern.shared.api.QuadernClient
import cat.quadern.shared.model.ActivityCreate
import cat.quadern.shared.model.CampOut
import cat.quadern.shared.model.MembershipOut
import cat.quadern.shared.model.TreatmentIn
import cat.quadern.shared.storage.StateStore
import cat.quadern.shared.sync.Outbox
import cat.quadern.shared.sync.PendingActivity
import cat.quadern.shared.sync.SyncManager
import java.time.LocalDate
import cat.quadern.shared.model.VEHICLE_TYPES
import cat.quadern.shared.model.VehicleCreate
import cat.quadern.shared.model.VehicleOut
import kotlinx.coroutines.launch

// 10.0.2.2 = localhost de la màquina amfitriona des de l'emulador Android
private const val API_URL = "http://10.0.2.2:8000"
private const val KEYCLOAK_URL = "http://10.0.2.2:8081"

sealed interface Screen {
    data object Login : Screen
    data object PickTenant : Screen
    data object Vehicles : Screen
    data object AddVehicle : Screen
    data object Camps : Screen
    data object Quadern : Screen
    data object AddTreatment : Screen
}

/** Última posició coneguda (GPS o xarxa); null si no n'hi ha. */
@SuppressLint("MissingPermission")
fun lastKnownLocation(context: Context): Pair<Double, Double>? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
        try {
            lm.getLastKnownLocation(provider)?.let { return it.latitude to it.longitude }
        } catch (_: Exception) {
            // proveïdor no disponible
        }
    }
    return null
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StateStore.init(applicationContext)
        setContent {
            MaterialTheme {
                QuadernApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuadernApp() {
    val client = remember { QuadernClient(API_URL, KEYCLOAK_URL) }
    val outbox = remember { Outbox() }
    val syncManager = remember { SyncManager(client, outbox) }
    val scope = rememberCoroutineScope()

    var screen by remember { mutableStateOf<Screen>(Screen.Login) }
    var memberships by remember { mutableStateOf<List<MembershipOut>>(emptyList()) }
    var vehicles by remember { mutableStateOf<List<VehicleOut>>(emptyList()) }
    var camps by remember { mutableStateOf<List<CampOut>>(emptyList()) }
    var located by remember { mutableStateOf<CampOut?>(null) }
    var pending by remember { mutableStateOf<List<PendingActivity>>(outbox.pending()) }
    var syncMsg by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun syncNow() {
        scope.launch {
            val result = syncManager.fullSync()
            pending = outbox.pending()
            camps = syncManager.cachedCamps().ifEmpty { camps }
            vehicles = syncManager.cachedVehicles().ifEmpty { vehicles }
            syncMsg = buildString {
                append("Enviades: ${result.pushed} · pendents: ${result.pendingPush}")
                if (result.offline) append(" · SENSE CONNEXIÓ (es reintentarà)")
                else append(" · dades actualitzades")
            }
        }
    }

    fun loadCamps() {
        scope.launch {
            loading = true
            error = null
            try {
                camps = client.camps()
            } catch (e: Exception) {
                // offline: tira de cache local
                camps = syncManager.cachedCamps()
                if (camps.isEmpty()) error = e.message
            } finally {
                loading = false
                screen = Screen.Camps
            }
        }
    }

    fun loadVehicles() {
        scope.launch {
            loading = true
            error = null
            try {
                vehicles = client.vehicles()
            } catch (e: Exception) {
                // offline: tira de cache local
                vehicles = syncManager.cachedVehicles()
                if (vehicles.isEmpty()) error = e.message
            } finally {
                loading = false
                screen = Screen.Vehicles
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("🌱 Quadern Agrícola") }) },
    ) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
            }
            if (loading) {
                CircularProgressIndicator()
            }
            when (screen) {
                Screen.Login -> LoginScreen { username, password ->
                    scope.launch {
                        loading = true
                        error = null
                        try {
                            client.login(username, password)
                            val me = client.me()
                            memberships = me.memberships
                            when (memberships.size) {
                                0 -> error =
                                    "No ets membre de cap explotació. Demana a l'OWNER " +
                                        "que t'hi afegeixi (o crea-la des de la web)."
                                1 -> {
                                    client.tenantId = memberships.first().tenantId
                                    syncNow() // primera sincronització (cache offline)
                                    loadVehicles()
                                }
                                else -> screen = Screen.PickTenant
                            }
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            loading = false
                        }
                    }
                }

                Screen.PickTenant -> PickTenantScreen(memberships) { m ->
                    client.tenantId = m.tenantId
                    syncNow() // primera sincronització (cache offline)
                    loadVehicles()
                }

                Screen.Vehicles -> VehiclesScreen(
                    vehicles = vehicles,
                    onAdd = { screen = Screen.AddVehicle },
                    onRefresh = { loadVehicles() },
                    onCamps = { loadCamps() },
                )

                Screen.Camps -> CampsScreen(
                    camps = camps,
                    located = located,
                    onLocate = { lat, lng ->
                        scope.launch {
                            loading = true
                            error = null
                            try {
                                located = client.locateCamp(lat, lng)
                            } catch (e: Exception) {
                                located = null
                                error = "Cap camp conté la teva posició."
                            } finally {
                                loading = false
                            }
                        }
                    },
                    onVehicles = { loadVehicles() },
                    onQuadern = { screen = Screen.Quadern },
                )

                Screen.Quadern -> QuadernScreen(
                    pending = pending,
                    syncMsg = syncMsg,
                    onRegister = { screen = Screen.AddTreatment },
                    onSync = { syncNow() },
                    onDiscard = { clientId ->
                        outbox.remove(clientId)
                        pending = outbox.pending()
                    },
                    onCamps = { loadCamps() },
                )

                Screen.AddTreatment -> AddTreatmentScreen(
                    camps = camps,
                    located = located,
                    onCancel = { screen = Screen.Quadern },
                    onSave = { payload ->
                        // OFFLINE-FIRST: sempre a la cua local primer
                        outbox.enqueue(payload)
                        pending = outbox.pending()
                        screen = Screen.Quadern
                        syncNow() // intenta enviar de seguida si hi ha xarxa
                    },
                )

                Screen.AddVehicle -> AddVehicleScreen(
                    onCancel = { screen = Screen.Vehicles },
                    onSave = { vehicle ->
                        scope.launch {
                            loading = true
                            error = null
                            try {
                                client.addVehicle(vehicle)
                                loadVehicles()
                            } catch (e: Exception) {
                                error = e.message
                            } finally {
                                loading = false
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun LoginScreen(onLogin: (String, String) -> Unit) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Inicia sessió", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Usuari") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Contrasenya") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onLogin(username, password) },
            enabled = username.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Entra")
        }
    }
}

@Composable
fun PickTenantScreen(memberships: List<MembershipOut>, onPick: (MembershipOut) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tria l'explotació", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(memberships) { m ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(m.tenantName, style = MaterialTheme.typography.titleMedium)
                        Text(m.role, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { onPick(m) }) { Text("Selecciona") }
                    }
                }
            }
        }
    }
}

@Composable
fun VehiclesScreen(
    vehicles: List<VehicleOut>,
    onAdd: () -> Unit,
    onRefresh: () -> Unit,
    onCamps: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Vehicles", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(0.dp))
            Button(onClick = onAdd) { Text("+ Afegeix") }
            Button(onClick = onRefresh) { Text("Refresca") }
            Button(onClick = onCamps) { Text("Camps") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vehicles) { v ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(v.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(
                                v.vehicleType,
                                "${v.brand} ${v.model}".trim().ifBlank { null },
                                v.romaNumber.ifBlank { null }?.let { "ROMA $it" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        if (vehicles.isEmpty()) {
            Text("Cap vehicle. Afegeix-ne un amb «+ Afegeix».")
        }
    }
}

@Composable
fun CampsScreen(
    camps: List<CampOut>,
    located: CampOut?,
    onLocate: (Double, Double) -> Unit,
    onVehicles: () -> Unit,
    onQuadern: () -> Unit,
) {
    val context = LocalContext.current
    var gpsError by remember { mutableStateOf<String?>(null) }

    fun locateNow() {
        gpsError = null
        val pos = lastKnownLocation(context)
        if (pos == null) {
            gpsError = "Sense posició GPS coneguda. Obre Maps un moment i torna-ho a provar."
        } else {
            onLocate(pos.first, pos.second)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) locateNow() else gpsError = "Permís de localització denegat."
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Camps", style = MaterialTheme.typography.headlineSmall)
            Button(onClick = {
                val granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) locateNow()
                else permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }) { Text("📍 On soc?") }
            Button(onClick = onQuadern) { Text("Quadern") }
            Button(onClick = onVehicles) { Text("Vehicles") }
        }
        gpsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        located?.let {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Ets a: ${it.name}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                            it.sigpacCode.ifBlank { null }?.let { c -> "SIGPAC $c" },
                            it.crop.ifBlank { null },
                            it.areaHa?.let { a -> "$a ha" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(camps) { c ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(
                                c.sigpacCode.ifBlank { null }?.let { s -> "SIGPAC $s" },
                                c.crop.ifBlank { null },
                                c.areaHa?.let { a -> "$a ha" },
                                if (c.irrigated) "regadiu" else "secà",
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        if (camps.isEmpty()) {
            Text("Cap camp. Dona'ls d'alta o importa la DUN/PAC des de la web.")
        }
    }
}

@Composable
fun QuadernScreen(
    pending: List<PendingActivity>,
    syncMsg: String?,
    onRegister: () -> Unit,
    onSync: () -> Unit,
    onDiscard: (String) -> Unit,
    onCamps: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Quadern", style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onRegister) { Text("+ Tractament") }
            Button(onClick = onSync) { Text("Sincronitza") }
            Button(onClick = onCamps) { Text("Camps") }
        }
        syncMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (pending.isEmpty()) {
            Text("Res pendent d'enviar. ✔")
        } else {
            Text("Pendents d'enviar (${pending.size}):")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pending) { p ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "${p.payload.activityDate} · " +
                                (p.payload.treatment?.productName?.ifBlank { null }
                                    ?: p.payload.treatment?.productRegistration ?: ""),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        p.lastError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { onDiscard(p.clientId) }) { Text("Descarta") }
                    }
                }
            }
        }
    }
}

@Composable
fun AddTreatmentScreen(
    camps: List<CampOut>,
    located: CampOut?,
    onCancel: () -> Unit,
    onSave: (ActivityCreate) -> Unit,
) {
    var campId by remember { mutableStateOf(located?.id ?: camps.firstOrNull()?.id ?: "") }
    var productReg by remember { mutableStateOf("") }
    var productName by remember { mutableStateOf("") }
    var pest by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var applicator by remember { mutableStateOf("") }
    var ropo by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Nou tractament", style = MaterialTheme.typography.headlineSmall)
        Text("Camp:", style = MaterialTheme.typography.titleSmall)
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.height(120.dp),
        ) {
            items(camps) { c ->
                FilterChip(
                    selected = campId == c.id,
                    onClick = { campId = c.id },
                    label = { Text(c.name) },
                )
            }
        }
        OutlinedTextField(value = productReg, onValueChange = { productReg = it },
            label = { Text("Nº registre MAPA *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = productName, onValueChange = { productName = it },
            label = { Text("Nom del producte") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = pest, onValueChange = { pest = it },
            label = { Text("Plaga / motiu") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = dose, onValueChange = { dose = it },
            label = { Text("Dosi (l/ha) *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = quantity, onValueChange = { quantity = it },
            label = { Text("Quantitat total (l) *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = applicator, onValueChange = { applicator = it },
            label = { Text("Aplicador") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = ropo, onValueChange = { ropo = it },
            label = { Text("Nº ROPO") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onSave(
                        ActivityCreate(
                            campId = campId,
                            activityDate = LocalDate.now().toString(),
                            applicatorName = applicator.trim(),
                            applicatorRopo = ropo.trim(),
                            treatment = TreatmentIn(
                                productRegistration = productReg.trim(),
                                productName = productName.trim(),
                                pest = pest.trim(),
                                dose = dose.toDoubleOrNull() ?: 0.0,
                                quantity = quantity.toDoubleOrNull() ?: 0.0,
                            ),
                        )
                    )
                },
                enabled = campId.isNotBlank() && productReg.isNotBlank() &&
                    (dose.toDoubleOrNull() ?: 0.0) > 0 &&
                    (quantity.toDoubleOrNull() ?: 0.0) > 0,
            ) {
                Text("Desa (s'enviarà quan hi hagi xarxa)")
            }
            Button(onClick = onCancel) { Text("Cancel·la") }
        }
    }
}

@Composable
fun AddVehicleScreen(onCancel: () -> Unit, onSave: (VehicleCreate) -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(VEHICLE_TYPES.first()) }
    var brand by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var roma by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Nou vehicle", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Nom *") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VEHICLE_TYPES.forEach { t ->
                FilterChip(
                    selected = type == t,
                    onClick = { type = t },
                    label = { Text(t) },
                )
            }
        }
        OutlinedTextField(
            value = brand,
            onValueChange = { brand = it },
            label = { Text("Marca") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Model") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = roma,
            onValueChange = { roma = it },
            label = { Text("Nº ROMA") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onSave(
                        VehicleCreate(
                            name = name.trim(),
                            vehicleType = type,
                            brand = brand.trim(),
                            model = model.trim(),
                            romaNumber = roma.trim(),
                        )
                    )
                },
                enabled = name.isNotBlank(),
            ) {
                Text("Desa")
            }
            Button(onClick = onCancel) { Text("Cancel·la") }
        }
    }
}
