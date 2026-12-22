package ro.gabriel.studio360.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.gabriel.studio360.data.OscClient
import ro.gabriel.studio360.data.prettyJson

/**
 * Camera tab: LOCAL connection only.
 * - Scans Wi-Fi / BLE nearby (no location tracking, neverForLocation).
 * - Talks to the camera hotspot via the open OSC protocol.
 * - No vendor servers, no account, no serial check, no telemetry.
 */
@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wifiResults = remember { mutableStateListOf<String>() }
    val bleResults = remember { mutableStateListOf<String>() }
    var scanningWifi by remember { mutableStateOf(false) }
    var scanningBle by remember { mutableStateOf(false) }
    var oscStatus by remember { mutableStateOf<String?>(null) }
    var oscBusy by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }

    val permissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
            else add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }.toTypedArray()
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    fun hasPerm(p: String) =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    fun scanWifi() {
        if (permissions.any { !hasPerm(it) }) { permLauncher.launch(permissions); return }
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        scanningWifi = true
        wifiResults.clear()
        val receiver = object : BroadcastReceiver() {
            @SuppressLint("MissingPermission")
            override fun onReceive(c: Context, i: Intent) {
                runCatching {
                    wifi.scanResults
                        .map { it.SSID }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .sortedWith(compareByDescending { looksLikeCamera(it) })
                        .forEach { if (it !in wifiResults) wifiResults += it }
                }
                scanningWifi = false
                runCatching { context.unregisterReceiver(this) }
            }
        }
        context.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        @Suppress("DEPRECATION")
        if (!wifi.startScan()) {
            scanningWifi = false
            runCatching { context.unregisterReceiver(receiver) }
            oscStatus = "Scanarea Wi-Fi a fost refuzată de sistem (limită Android). " +
                "Deschide Setări > Wi-Fi și conectează-te manual la hotspotul camerei."
        }
    }

    var bleCallback by remember { mutableStateOf<ScanCallback?>(null) }
    fun scanBle() {
        if (permissions.any { !hasPerm(it) }) { permLauncher.launch(permissions); return }
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val scanner = manager?.adapter?.bluetoothLeScanner
        if (scanner == null) {
            oscStatus = "Bluetooth indisponibil sau oprit. Pornește Bluetooth și reîncearcă."
            return
        }
        bleResults.clear()
        scanningBle = true
        val cb = object : ScanCallback() {
            @SuppressLint("MissingPermission")
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = runCatching { result.device.name }.getOrNull()
                    ?: result.scanRecord?.deviceName
                    ?: return
                val line = "$name  (${result.rssi} dBm)"
                if (bleResults.none { it.startsWith(name) }) bleResults += line
            }
        }
        bleCallback = cb
        @SuppressLint("MissingPermission")
        scanner.startScan(cb)
        scope.launch {
            kotlinx.coroutines.delay(8000)
            @SuppressLint("MissingPermission")
            runCatching { scanner.stopScan(cb) }
            scanningBle = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            @SuppressLint("MissingPermission")
            bleCallback?.let { cb -> runCatching { manager?.adapter?.bluetoothLeScanner?.stopScan(cb) } }
        }
    }

    fun oscCall(label: String, block: (OscClient) -> OscClient.Result) {
        oscBusy = true
        oscStatus = "$label…"
        scope.launch {
            val result = withContext(Dispatchers.IO) { block(OscClient()) }
            oscBusy = false
            oscStatus = if (result.ok) {
                "$label: OK\n${prettyJson(result.body).take(1500)}"
            } else {
                "$label: fără răspuns (${result.error}).\n" +
                    "Verifică: ești conectat la Wi-Fi-ul camerei? Camera e pornită? " +
                    "Dacă hotspotul nu se termină în .OSC, firmware-ul poate să nu expună OSC — " +
                    "atunci controlul complet cere SDK-ul oficial Insta360 (vezi README)."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Cameră X5", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Conexiune 100% locală. Fără cont, fără cloud, fără verificări de serie, " +
                "fără telemetrie. Aplicația nu vorbește cu niciun server.",
            color = TextDim
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = Surface),
            shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cum te conectezi", style = MaterialTheme.typography.titleLarge)
                Step(1, "Pornește camera X5 și activează Wi-Fi din setările ei.")
                Step(2, "Pe telefon, conectează-te la hotspotul camerei (numele conține modelul; parola e în Setări > Wi-Fi pe cameră).")
                Step(3, "Revino aici și apasă „Verifică camera (OSC)”. Comenzile merg direct la cameră, local.")
                Text(
                    "Notă onestă: protocolul deschis OSC poate fi limitat pe firmware-urile noi. " +
                        "Preview live, stitching și control complet sunt în SDK-ul oficial Insta360, " +
                        "care se obține prin aplicație la ei (appId + secretKey).",
                    color = Accent2, style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { scanWifi() }, enabled = !scanningWifi, modifier = Modifier.weight(1f).height(50.dp)) {
                if (scanningWifi) CircularProgressIndicator(Modifier.size(18.dp))
                else Icon(Icons.Filled.Wifi, null)
                Text("  Scanează Wi-Fi", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = { scanBle() }, enabled = !scanningBle, modifier = Modifier.weight(1f).height(50.dp)) {
                if (scanningBle) CircularProgressIndicator(Modifier.size(18.dp))
                else Icon(Icons.Filled.Bluetooth, null)
                Text("  Scanează BLE")
            }
        }

        if (wifiResults.isNotEmpty()) {
            Text("Rețele Wi-Fi din jur", style = MaterialTheme.typography.titleMedium)
            wifiResults.take(12).forEach { ssid ->
                val camera = looksLikeCamera(ssid)
                Card(
                    colors = CardDefaults.cardColors(containerColor = if (camera) Accent.copy(alpha = 0.14f) else Surface),
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Wifi, null, tint = if (camera) Accent else TextDim)
                        Text("  $ssid", fontWeight = if (camera) FontWeight.Bold else FontWeight.Normal)
                        if (camera) Text("   • probabil camera", color = Accent)
                    }
                }
            }
        }
        if (bleResults.isNotEmpty()) {
            Text("Dispozitive Bluetooth", style = MaterialTheme.typography.titleMedium)
            bleResults.take(12).forEach { line ->
                Text("• $line", color = TextDim)
            }
        }

        Spacer(Modifier.height(2.dp))
        Text("Control local (OSC)", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { oscCall("Verificare cameră") { it.info() } },
                enabled = !oscBusy, modifier = Modifier.weight(1f).height(50.dp)
            ) { Icon(Icons.Filled.Info, null); Text("  Verifică (OSC)") }
            OutlinedButton(
                onClick = { oscCall("Fișiere pe cameră") { it.listFiles() } },
                enabled = !oscBusy, modifier = Modifier.weight(1f).height(50.dp)
            ) { Icon(Icons.Filled.PhotoLibrary, null); Text("  Fișiere") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { oscCall("Fotografie") { it.takePicture() } },
                enabled = !oscBusy, modifier = Modifier.weight(1f).height(50.dp)
            ) { Icon(Icons.Filled.CameraAlt, null); Text("  Foto") }
            Button(
                onClick = {
                    if (!recording) {
                        recording = true
                        oscCall("Start înregistrare") { it.startCapture() }
                    } else {
                        recording = false
                        oscCall("Stop înregistrare") { it.stopCapture() }
                    }
                },
                enabled = !oscBusy, modifier = Modifier.weight(1f).height(50.dp)
            ) {
                Icon(if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, null)
                Text(if (recording) "  Stop" else "  Rec")
            }
        }

        if (oscBusy) CircularProgressIndicator()
        oscStatus?.let {
            Card(
                colors = CardDefaults.cardColors(containerColor = Surface),
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    it, Modifier.padding(14.dp),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$n.", color = Accent, fontWeight = FontWeight.Bold)
        Text(text, color = TextMain)
    }
}

private fun looksLikeCamera(ssid: String): Boolean {
    val s = ssid.lowercase()
    return s.endsWith(".osc") || "insta" in s || "x5" in s || "x4" in s || "one x" in s
}
