package ro.gabriel.studio360

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.arashivision.inskmp.insble.data.BleDeviceCore
import com.arashivision.sdk.camera.api.CameraDevice
import com.arashivision.sdk.camera.api.preview.CameraStreamListener
import com.arashivision.sdk.camera.api.preview.PreviewStreamParamsUpdate
import com.arashivision.sdk.camera.core.callback.BleScanCallback
import com.arashivision.sdk.camera.core.model.ConnectType
import com.arashivision.sdk.camera.core.model.option.WiFiData
import com.arashivision.sdk.common.exception.InstaException
import com.arashivision.sdk.common.exception.NativeException
import com.arashivision.sdk.media.api.common.RenderModel
import com.arashivision.sdk.media.api.listener.PlayerViewListener
import com.arashivision.sdk.media.api.params.PreviewParams
import com.arashivision.sdk.media.api.work.WorkManager
import com.arashivision.sdk.media.api.work.WorkWrapper
import com.arashivision.sdk.media.core.model.WindowCropInfo as MediaWindowCropInfo
import com.arashivision.sdk.media.player.preview.InstaCapturePlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Live preview + camera media, following the official SDK demo flow:
 * BLE scan -> BLE connect -> camera Wi-Fi AP -> system Wi-Fi connect ->
 * CameraDevice(WIFI).connect -> preview.init/register/startStream ->
 * onOpened: playerView.prepare+play -> onLoadingFinish: setPipeline.
 * Media: WorkManager.getAllCameraWorks / loadThumbnail / download.
 * Everything is local, phone <-> camera only.
 */
object CameraController {
    var status by mutableStateOf("Neconectat. Pornește camera X5 și apasă „Caută camera”.")
    var connected by mutableStateOf(false)
    var busy by mutableStateOf(false)
    val scanned = mutableStateListOf<BleDeviceCore>()
    val works = mutableStateListOf<WorkWrapper>()
    var worksLoading by mutableStateOf(false)
    var downloadProgress by mutableStateOf<String?>(null)

    var device: CameraDevice? = null
        private set
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var previewStarted = false
    private var playerView: InstaCapturePlayerView? = null
    private var previewWidth = 1280
    private var previewHeight = 960
    private var previewFps = 30
    private var prepareNonce = 0L

    private val streamListener = object : CameraStreamListener {
        override fun onOpening() {}
        override fun onOpened() {
            val dev = device ?: return
            val pv = playerView ?: return
            dev.preview.requestStreamIframe()
            pv.post {
                pv.destroyRender()
                prepareAndPlay(pv)
            }
        }
        override fun onIdle() {}
        override fun onParamsChanged(update: PreviewStreamParamsUpdate) {
            val pv = playerView ?: return
            if (update.previewWidth > 0 && update.previewHeight > 0 && update.previewFps > 0) {
                val resChanged = previewWidth != update.previewWidth || previewHeight != update.previewHeight
                val fpsChanged = previewFps != update.previewFps
                previewWidth = update.previewWidth
                previewHeight = update.previewHeight
                previewFps = update.previewFps
                if (resChanged) pv.setPreviewResolution(previewWidth, previewHeight)
                if (fpsChanged) pv.setFps(previewFps)
            }
            update.windowCropInfo?.let {
                pv.setWindowCropInfo(
                    MediaWindowCropInfo(
                        srcWidth = it.src_width, srcHeight = it.src_height,
                        dstWidth = it.dst_width, dstHeight = it.dst_height,
                        offsetX = it.crop_offset_x, offsetY = it.crop_offset_y
                    )
                )
            }
        }
    }

    private fun prepareAndPlay(pv: InstaCapturePlayerView) {
        prepareNonce++
        val expect = prepareNonce
        pv.setListener(object : PlayerViewListener {
            override fun onLoadingStatusChanged(isLoading: Boolean) {}
            override fun onLoadingFinish() {
                if (expect != prepareNonce) return
                val dev = device ?: return
                val pipeline = pv.getPipeline() ?: return
                dev.preview.setPipeline(pipeline)
                dev.preview.requestStreamIframe()
                status = "Preview live activ."
            }
            override fun onFail(exception: InstaException) {
                if (expect != prepareNonce) return
                if (exception is NativeException && exception.nativeErrorCode == -4042) {
                    pv.destroyRender()
                    pv.post { prepareAndPlay(pv) }
                } else {
                    status = "Preview-ul a eșuat: ${exception.message ?: exception.javaClass.simpleName}"
                }
            }
            override fun onFirstFrameRendered() {
                if (expect == prepareNonce) status = "Preview live activ."
            }
            override fun onReleaseCameraPipeline() {
                if (expect == prepareNonce) device?.preview?.setPipeline(null)
            }
        })
        pv.prepare(
            PreviewParams(
                width = previewWidth, height = previewHeight, fps = previewFps,
                isGestureEnabled = true, renderModel = RenderModel.AUTO
            )
        )
        pv.play()
    }

    fun attachPlayerView(pv: InstaCapturePlayerView) { playerView = pv }

    fun startPreview(context: Context) {
        val dev = device ?: run { status = "Conectează-te întâi la cameră."; return }
        if (previewStarted) return
        try {
            dev.preview.init(context.applicationContext as Application)
            dev.preview.registerCameraStreamListener(streamListener)
            previewStarted = true
            dev.preview.startStream()
            status = "Pornesc preview-ul…"
        } catch (e: Exception) {
            previewStarted = false
            runCatching {
                dev.preview.unregisterCameraStreamListener(streamListener)
                dev.preview.setPipeline(null)
            }
            status = "Preview-ul nu a pornit: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun stopPreview() {
        val dev = device
        if (dev != null && previewStarted) {
            runCatching {
                dev.preview.unregisterCameraStreamListener(streamListener)
                dev.preview.setPipeline(null)
                dev.preview.stopStream()
            }
        } else {
            runCatching { dev?.preview?.setPipeline(null) }
        }
        previewStarted = false
        prepareNonce++
        playerView?.setListener(null)
        runCatching { playerView?.destroy() }
        playerView = null
    }

    fun scan(context: Context, scope: CoroutineScope) {
        if (busy) return
        SdkBridge.init(context)
        busy = true
        scanned.clear()
        status = "Caut camera prin Bluetooth… ține X5 pornit, lângă telefon."
        scope.launch {
            val ble = CameraDevice.get(ConnectType.BLE)
            runCatching { ble.stopScan() }
            ble.scan(10_000L, object : BleScanCallback {
                override fun onStarted() {}
                override fun onScanning(bleDevice: BleDeviceCore) {
                    if (scanned.none { it.address == bleDevice.address }) scanned += bleDevice
                }
                override fun onFinished(bleDeviceList: List<BleDeviceCore>) {
                    busy = false
                    status = if (scanned.isEmpty())
                        "Nicio cameră găsită. Verifică: X5 pornit, Bluetooth și Wi-Fi pornite pe telefon, locația activă."
                    else "Am găsit ${scanned.size} dispozitiv(e). Apasă pe camera ta ca să te conectezi."
                }
                override fun onError(throwable: Throwable) {
                    busy = false
                    status = "Scanarea a eșuat: ${throwable.message ?: throwable.javaClass.simpleName}. " +
                        "Verifică permisiunile Bluetooth/locație."
                }
            })
        }
    }

    fun connect(context: Context, scope: CoroutineScope, bleDevice: BleDeviceCore) {
        if (busy) return
        busy = true
        status = "Mă conectez la ${bleDevice.name} prin Bluetooth…"
        scope.launch {
            try {
                val ble = CameraDevice.get(ConnectType.BLE)
                runCatching { ble.stopScan() }
                val bleResult = ble.connect(bleDevice, false)
                if (bleResult.isFailure) {
                    fail("Conectarea Bluetooth a eșuat: ${bleResult.exceptionOrNull()?.message}")
                    return@launch
                }
                status = "Bluetooth conectat. Trec camera pe Wi-Fi…"
                if (!ensureApMode(ble)) {
                    fail("Camera nu a trecut pe Wi-Fi AP. Încearcă din nou.")
                    return@launch
                }
                val wifiData = ble.system.getWifiData().getOrNull()
                if (wifiData == null) {
                    fail("Nu am primit datele Wi-Fi ale camerei.")
                    return@launch
                }
                status = "Mă conectez la Wi-Fi-ul camerei (${wifiData.ssid})… aprobă cererea Android dacă apare."
                val network = connectSystemWifi(context, wifiData.ssid, wifiData.pwd)
                if (network == null) {
                    fail("Conectarea la Wi-Fi-ul camerei a eșuat. Aprobă cererea de conectare când apare.")
                    return@launch
                }
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                runCatching { cm.bindProcessToNetwork(network) }
                runCatching { ble.release() }
                val wifi = CameraDevice.get(ConnectType.WIFI)
                val result = wifi.connect(network.networkHandle)
                if (result.isFailure) {
                    fail("Conectarea la cameră prin Wi-Fi a eșuat: ${result.exceptionOrNull()?.message}")
                    return@launch
                }
                device = wifi
                connected = true
                busy = false
                status = "Conectat la cameră. Preview-ul pornește automat."
                startPreview(context)
                loadWorks(scope)
            } catch (e: Exception) {
                fail("Conectarea a eșuat: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Direct Wi-Fi connect when the phone is already on the camera hotspot. */
    fun connectDirectWifi(context: Context, scope: CoroutineScope) {
        if (busy) return
        SdkBridge.init(context)
        busy = true
        status = "Mă conectez direct prin Wi-Fi (telefonul trebuie să fie pe hotspotul camerei)…"
        scope.launch {
            try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val network = cm.allNetworks.firstOrNull { n ->
                    val caps = cm.getNetworkCapabilities(n) ?: return@firstOrNull false
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                        cm.getLinkProperties(n)?.interfaceName == "wlan0"
                }
                val wifi = CameraDevice.get(ConnectType.WIFI)
                val result = wifi.connect(network?.networkHandle ?: -1L)
                if (result.isFailure) {
                    fail("Conectarea directă a eșuat: ${result.exceptionOrNull()?.message}. " +
                        "Folosește „Caută camera” pentru conectare automată.")
                    return@launch
                }
                device = wifi
                connected = true
                busy = false
                status = "Conectat la cameră. Preview-ul pornește automat."
                startPreview(context)
                loadWorks(scope)
            } catch (e: Exception) {
                fail("Conectarea directă a eșuat: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun fail(message: String) {
        busy = false
        connected = false
        status = message
    }

    private suspend fun ensureApMode(ble: CameraDevice): Boolean {
        val current = ble.system.fetchWifiData().getOrNull()?.mode
        if (current == WiFiData.Mode.AP) return true
        if (!ble.system.setWifiMode(WiFiData.Mode.AP, "").isSuccess) return false
        repeat(10) {
            if (ble.system.fetchWifiData().getOrNull()?.mode == WiFiData.Mode.AP) return true
            delay(500)
        }
        return false
    }

    private suspend fun connectSystemWifi(context: Context, ssid: String, password: String): Network? {
        val wifiManager = context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifiManager.isWifiEnabled) return null
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        wifiCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        return suspendCancellableCoroutine { cont ->
            val specifier = WifiNetworkSpecifier.Builder()
                .setSsid(ssid)
                .setWpa2Passphrase(password)
                .build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .setNetworkSpecifier(specifier)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                private var finished = false
                private fun finishOnce(network: Network?) {
                    if (finished) return
                    finished = true
                    if (cont.isActive) cont.resume(network)
                }
                override fun onAvailable(network: Network) = finishOnce(network)
                override fun onUnavailable() = finishOnce(null)
            }
            wifiCallback = callback
            cm.requestNetwork(request, callback)
        }
    }

    fun disconnect(context: Context) {
        stopPreview()
        runCatching { device?.release() }
        device = null
        connected = false
        works.clear()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        wifiCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        wifiCallback = null
        runCatching { cm.bindProcessToNetwork(null) }
        status = "Deconectat."
    }

    fun loadWorks(scope: CoroutineScope) {
        if (!connected || worksLoading) return
        worksLoading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { WorkManager.getAllCameraWorks() }
            }
            worksLoading = false
            result.getOrNull()?.let { res ->
                res.onSuccess { items ->
                    works.clear()
                    works += items.sortedByDescending { it.getCreationTime() }
                    if (items.isEmpty()) status = "Conectat. Pe cameră nu sunt materiale."
                }.onFailure {
                    status = "Nu am putut citi media de pe cameră: ${it.message}"
                }
            } ?: run {
                status = "Nu am putut citi media de pe cameră: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    /** Downloads at original quality (the SDK transfers the camera files as-is). */
    fun download(scope: CoroutineScope, work: WorkWrapper, onDone: (String) -> Unit) {
        scope.launch {
            val ok = downloadOne(work)
            onDone(if (ok) "Descărcat pe telefon la calitate originală. Îl găsești în Album."
                   else "Descărcarea a eșuat. Apasă din nou pe material ca să reiei.")
            if (ok) loadWorks(scope)
        }
    }

    fun downloadMany(scope: CoroutineScope, selected: List<WorkWrapper>, onDone: (String) -> Unit) {
        scope.launch {
            var done = 0
            var failed = 0
            for ((index, work) in selected.withIndex()) {
                downloadProgress = "Fișierul ${index + 1} din ${selected.size}…"
                if (downloadOne(work)) done++ else failed++
            }
            downloadProgress = null
            onDone("Descărcate $done din ${selected.size} la calitate originală." +
                if (failed > 0) " $failed au eșuat — selectează-le din nou ca să reiei." else "")
            loadWorks(scope)
        }
    }

    private suspend fun downloadOne(work: WorkWrapper): Boolean {
        downloadProgress = "Descarc… 0%"
        var success = false
        work.download { total, progress ->
            val pct = if (total > 0) (progress * 100 / total) else 0
            downloadProgress = "Descarc… $pct% (${progress / 1048576} / ${total / 1048576} MB)"
        }.onSuccess { success = true }.onFailure { success = false }
        downloadProgress = null
        return success
    }
}

@Composable
fun LivePreviewCard() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(4f / 3f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (CameraController.connected) {
            AndroidView(
                factory = { ctx ->
                    InstaCapturePlayerView(ctx).also { pv ->
                        pv.setLifecycle(lifecycleOwner.lifecycle)
                        CameraController.attachPlayerView(pv)
                        CameraController.startPreview(context)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                "Preview live\nConectează camera ca să vezi imaginea aici.",
                color = Color(0xFF8A94A8), fontSize = 15.sp
            )
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (!CameraController.connected) CameraController.stopPreview() }
    }
}

@Composable
fun CameraMediaSection(onDownloaded: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val selected = remember { mutableStateListOf<String>() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Media de pe cameră", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            OutlinedButton(
                onClick = { CameraController.loadWorks(scope) },
                enabled = CameraController.connected && !CameraController.worksLoading
            ) { Text("Reîncarcă") }
        }
        when {
            !CameraController.connected ->
                Text("Conectează camera ca să vezi pozele și clipurile de pe ea.",
                    color = Color(0xFF8A94A8), fontSize = 14.sp)
            CameraController.worksLoading ->
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator()
                    Text("Citesc media de pe cameră…")
                }
            CameraController.works.isEmpty() ->
                Text("Niciun material pe cameră.", color = Color(0xFF8A94A8), fontSize = 14.sp)
            else -> {
                CameraController.downloadProgress?.let {
                    Text(it, color = Color(0xFFFFC400), fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        selected.clear()
                        selected += CameraController.works.map { it.getIdenticalKey() }
                    }) { Text("Selectează tot") }
                    Button(
                        onClick = {
                            val chosen = CameraController.works
                                .filter { it.getIdenticalKey() in selected }
                            selected.clear()
                            CameraController.downloadMany(scope, chosen, onDownloaded)
                        },
                        enabled = selected.isNotEmpty()
                    ) { Text("Descarcă selectate (${selected.size})") }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(420.dp)
                ) {
                    items(CameraController.works, key = { it.getIdenticalKey() }) { work ->
                        WorkCell(work, selected = work.getIdenticalKey() in selected) {
                            val key = work.getIdenticalKey()
                            if (key in selected) selected -= key else selected += key
                        }
                    }
                }
                Text("Apasă pe materiale ca să le selectezi, apoi „Descarcă selectate” — calitate originală, cu progres. După descărcare apar în Album, de unde le poți edita.",
                    color = Color(0xFF8A94A8), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun WorkCell(work: WorkWrapper, selected: Boolean, onClick: () -> Unit) {
    var thumb by remember(work.getIdenticalKey()) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(work.getIdenticalKey()) {
        thumb = withContext(Dispatchers.IO) { runCatching { work.loadThumbnail() }.getOrNull() }
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161C28))
            .clickable { onClick() }
    ) {
        thumb?.let {
            Image(
                bitmap = it.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        if (selected) {
            Text("✓", color = Color(0xFFFFC400), fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)) {
            Text(
                if (work.isVideo()) "▶ ${formatDuration(work.getDurationInMs())}" else "Foto",
                color = Color(0xFFFFC400), fontSize = 11.sp, fontWeight = FontWeight.Bold
            )
            Text(
                SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ro"))
                    .format(Date(work.getCreationTime())),
                color = Color.White, fontSize = 10.sp
            )
            Text("${work.getFileSize() / 1048576} MB", color = Color.White, fontSize = 10.sp)
        }
    }
}
