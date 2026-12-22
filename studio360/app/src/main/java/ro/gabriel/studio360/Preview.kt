package ro.gabriel.studio360

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.arashivision.inskmp.insble.data.BleDeviceCore
import com.arashivision.sdk.camera.api.CameraDevice
import com.arashivision.sdk.camera.api.param.listener.CaptureStatusListener
import com.arashivision.sdk.camera.api.preview.CameraStreamListener
import com.arashivision.sdk.camera.api.preview.PreviewStreamParamsUpdate
import com.arashivision.sdk.camera.core.callback.BleScanCallback
import com.arashivision.sdk.camera.core.model.ConnectType
import com.arashivision.sdk.camera.core.model.FunctionMode
import com.arashivision.sdk.camera.core.model.FunctionType
import com.arashivision.sdk.camera.core.model.capture.CameraCaptureStatus
import com.arashivision.sdk.camera.core.model.option.SensorMode
import com.arashivision.sdk.camera.core.model.option.WiFiData
import com.arashivision.sdk.common.exception.InstaException
import com.arashivision.sdk.common.exception.NativeException
import com.arashivision.sdk.media.api.common.ExportMode
import com.arashivision.sdk.media.api.common.RenderModel
import com.arashivision.sdk.media.api.export.ExporterManager
import com.arashivision.sdk.media.api.export.IExportCallback
import com.arashivision.sdk.media.api.listener.PlayerViewListener
import com.arashivision.sdk.media.api.params.ImageExportParams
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

enum class CaptureKind { PHOTO, VIDEO }

/**
 * Camera control + live 360 preview + camera gallery, following the
 * official SDK demo flow:
 * BLE scan -> BLE connect -> camera Wi-Fi AP -> system Wi-Fi connect ->
 * CameraDevice(WIFI).connect -> capture config (lens ALL = 360,
 * functionMode Foto/Video) -> preview.init/register/startStream ->
 * onOpened: playerView.prepare(gesture enabled)+play ->
 * onLoadingFinish: setPipeline + requestStreamIframe.
 * Capture: capture.startCapture/stopCapture with CaptureStatusListener
 * confirmations. Media: WorkManager.getAllCameraWorks, thumbnails via
 * loadThumbnail with an SDK image-export fallback, download at original
 * quality. Everything is local, phone <-> camera only.
 */
object CameraController {
    var status by mutableStateOf("Neconectat. Pornește camera X5 și apasă „Caută camera”.")
    var connected by mutableStateOf(false)
    var busy by mutableStateOf(false)
    val scanned = mutableStateListOf<BleDeviceCore>()
    val works = mutableStateListOf<WorkWrapper>()
    val localWorks = mutableStateListOf<WorkWrapper>()
    var worksLoading by mutableStateOf(false)
    var localLoading by mutableStateOf(false)
    var downloadProgress by mutableStateOf<String?>(null)

    var captureKind by mutableStateOf(CaptureKind.VIDEO)
        private set
    var recording by mutableStateOf(false)
        private set
    var captureBusy by mutableStateOf(false)
        private set
    var recordingLabel by mutableStateOf("")
        private set
    var previewReady by mutableStateOf(false)
        private set
    var previewAspect by mutableFloatStateOf(4f / 3f)
        private set
    /** Visible confirmation of the last executed command. */
    var commandMessage by mutableStateOf<String?>(null)
        private set
    var commandOk by mutableStateOf(true)
        private set
    private var commandNonce = 0L

    val thumbCache = mutableStateMapOf<String, Bitmap>()
    private val thumbInProgress = mutableSetOf<String>()
    private val thumbSemaphore = Semaphore(2)

    var device: CameraDevice? = null
        private set
    private var appContext: Context? = null
    private var appScope: CoroutineScope? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var previewStarted = false
    private var configured = false
    private var configuring = false
    private var lensAll = true
    private var playerView: InstaCapturePlayerView? = null
    private var previewWidth = 1280
    private var previewHeight = 960
    private var previewFps = 30
    private var prepareNonce = 0L
    private var captureListener: CaptureStatusListener? = null

    fun confirm(message: String, ok: Boolean = true) {
        commandNonce++
        commandMessage = message
        commandOk = ok
    }

    // ---------- capture status confirmations ----------
    private fun attachCaptureListener(dev: CameraDevice) {
        detachCaptureListener()
        val listener = object : CaptureStatusListener {
            override fun onCaptureStarting(functionMode: FunctionMode) {
                confirm("⏳ Comanda a ajuns la cameră…")
            }
            override fun onCaptureWorking(functionMode: FunctionMode) {
                if (functionMode.functionType == FunctionType.VIDEO) {
                    recording = true
                    captureBusy = false
                    confirm("● Înregistrare pornită ✓")
                } else {
                    confirm("⏳ Se face poza…")
                }
            }
            override fun onCaptureStopping(functionMode: FunctionMode) {
                confirm("⏳ Se oprește înregistrarea…")
            }
            override fun onCaptureFinish(functionMode: FunctionMode, filePaths: List<String>) {
                val wasVideo = functionMode.functionType == FunctionType.VIDEO
                recording = false
                captureBusy = false
                recordingLabel = ""
                confirm(
                    if (wasVideo) "■ Înregistrare oprită și salvată pe cameră ✓"
                    else "📷 Poză făcută și salvată pe cameră ✓"
                )
                appScope?.let { scope -> scope.launch { delay(800); loadWorks(scope) } }
            }
            override fun onCaptureError(functionMode: FunctionMode, throwable: Throwable) {
                recording = false
                captureBusy = false
                recordingLabel = ""
                confirm("✗ Captura a eșuat: ${throwable.message ?: "eroare necunoscută"}", ok = false)
            }
            override fun onCaptureTimeChanged(functionMode: FunctionMode, captureTime: Long) {
                val s = captureTime.coerceAtLeast(0)
                recordingLabel = "%d:%02d".format(s / 60, s % 60)
            }
            override fun onCaptureCountChanged(functionMode: FunctionMode, captureCount: Int) {}
            override fun onCaptureSubStatusChanged(
                functionMode: FunctionMode,
                subStatus: CameraCaptureStatus.SubStatus
            ) {
                when (subStatus) {
                    CameraCaptureStatus.SubStatus.PHOTO_SAVE ->
                        confirm("⏳ Poza se salvează pe cameră…")
                    CameraCaptureStatus.SubStatus.RECORD_SAVE ->
                        confirm("⏳ Înregistrarea se salvează pe cameră…")
                    CameraCaptureStatus.SubStatus.PHOTO_CANCEL,
                    CameraCaptureStatus.SubStatus.RECORD_CANCEL -> {
                        recording = false
                        captureBusy = false
                        recordingLabel = ""
                        confirm("Captura a fost anulată pe cameră.", ok = false)
                    }
                    else -> {}
                }
            }
        }
        captureListener = listener
        runCatching { dev.capture.registerCaptureStatusListener(listener) }
    }

    private fun detachCaptureListener() {
        val listener = captureListener ?: return
        runCatching { device?.capture?.unregisterCaptureStatusListener(listener) }
        captureListener = null
    }

    // ---------- preview stream ----------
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
                val resChanged = previewWidth != update.previewWidth ||
                    previewHeight != update.previewHeight
                val fpsChanged = previewFps != update.previewFps
                previewWidth = update.previewWidth
                previewHeight = update.previewHeight
                previewFps = update.previewFps
                previewAspect = previewWidth.toFloat() / previewHeight.toFloat()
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
                applyGestures(pv)
            }
            override fun onFail(exception: InstaException) {
                if (expect != prepareNonce) return
                if (exception is NativeException && exception.nativeErrorCode == -4042) {
                    pv.destroyRender()
                    pv.post { prepareAndPlay(pv) }
                } else {
                    previewReady = false
                    status = "Preview-ul a eșuat: ${exception.message ?: exception.javaClass.simpleName}"
                }
            }
            override fun onFirstFrameRendered() {
                if (expect == prepareNonce) {
                    previewReady = true
                    status = "Preview live 360 activ. Trage cu degetul ca să te uiți în jur."
                }
            }
            override fun onReleaseCameraPipeline() {
                if (expect == prepareNonce) device?.preview?.setPipeline(null)
            }
        })
        pv.prepare(
            PreviewParams(
                width = previewWidth, height = previewHeight, fps = previewFps,
                isGestureEnabled = lensAll,
                renderModel = if (lensAll) RenderModel.AUTO else null
            )
        )
        applyGestures(pv)
        pv.play()
    }

    private fun applyGestures(pv: InstaCapturePlayerView) {
        runCatching {
            pv.setGestureEnabled(lensAll)
            pv.setGestureHorizontalEnabled(lensAll)
            pv.setGestureVerticalEnabled(lensAll)
            pv.setGestureZoomEnabled(lensAll)
        }
    }

    fun attachPlayerView(pv: InstaCapturePlayerView, scope: CoroutineScope) {
        playerView = pv
        appScope = scope
        applyGestures(pv)
        val ctx = appContext ?: return
        if (connected && configured) startPreview(ctx)
        else if (connected) ensureConfiguredThenPreview(ctx, scope)
    }

    fun startPreview(context: Context) {
        val dev = device ?: return
        if (previewStarted || playerView == null) return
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
        previewReady = false
        prepareNonce++
        playerView?.setListener(null)
        runCatching { playerView?.destroy() }
        playerView = null
    }

    /** Rebuild the player without stopping the stream (demo strategy for mode switches). */
    private fun rebuildPlayer() {
        val pv = playerView ?: return
        runCatching { device?.preview?.setPipeline(null) }
        pv.destroyRender()
        pv.post { prepareAndPlay(pv) }
    }

    // ---------- capture configuration (lens 360 + Foto/Video) ----------
    private fun ensureConfiguredThenPreview(context: Context, scope: CoroutineScope) {
        if (configured || configuring) return
        configuring = true
        scope.launch {
            configureCapture()
            configuring = false
            configured = true
            startPreview(context)
            delay(2000)
            loadWorks(scope)
        }
    }

    private suspend fun configureCapture() {
        val dev = device ?: return
        val cap = dev.capture
        runCatching { cap.syncAllParams() }
        // 360 = both lenses. Without SensorMode.ALL the preview is a single
        // lens and finger gestures do nothing.
        val supportedLenses = runCatching { cap.lensType.getSupported() }
            .getOrNull()?.getOrNull().orEmpty()
        if (SensorMode.ALL in supportedLenses) {
            val current = runCatching { cap.lensType.getValue() }.getOrNull()?.getOrNull()
            lensAll = if (current == SensorMode.ALL) true
            else runCatching { cap.lensType.setValue(SensorMode.ALL) }
                .getOrNull()?.isSuccess == true
        } else {
            lensAll = false
        }
        applyModeToCamera()
        runCatching { cap.syncAllParams() }
        recording = runCatching { cap.isWorking() }.getOrDefault(false) &&
            captureKind == CaptureKind.VIDEO
    }

    private suspend fun applyModeToCamera(): Boolean {
        val dev = device ?: return false
        val target = if (captureKind == CaptureKind.PHOTO)
            FunctionMode.PHOTO_NORMAL else FunctionMode.VIDEO_NORMAL
        val supported = runCatching { dev.capture.functionMode.getSupported() }
            .getOrNull()?.getOrNull().orEmpty()
        if (supported.isNotEmpty() && target !in supported) return false
        val current = runCatching { dev.capture.functionMode.getValue() }
            .getOrNull()?.getOrNull()
        if (current == target) return true
        return runCatching { dev.capture.functionMode.setValue(target) }
            .getOrNull()?.isSuccess == true
    }

    fun switchKind(kind: CaptureKind, scope: CoroutineScope) {
        appScope = scope
        if (!connected) {
            captureKind = kind
            confirm(
                if (kind == CaptureKind.PHOTO) "Mod Foto selectat. Conectează camera."
                else "Mod Video selectat. Conectează camera."
            )
            return
        }
        if (kind == captureKind || recording || captureBusy) return
        captureBusy = true
        confirm("⏳ Schimb modul pe ${if (kind == CaptureKind.PHOTO) "Foto" else "Video"}…")
        scope.launch {
            runCatching { device?.preview?.setPipeline(null) }
            captureKind = kind
            val ok = applyModeToCamera()
            runCatching { device?.capture?.syncAllParams() }
            rebuildPlayer()
            captureBusy = false
            confirm(
                if (ok) "Mod schimbat: ${if (kind == CaptureKind.PHOTO) "Foto" else "Video"} ✓"
                else "✗ Camera nu a acceptat schimbarea de mod.",
                ok = ok
            )
        }
    }

    /** Central shutter: photo, or start/stop video recording. */
    fun shutter(scope: CoroutineScope) {
        appScope = scope
        val dev = device
        if (!connected || dev == null) {
            confirm("✗ Camera nu e conectată. Apasă „Caută camera”.", ok = false)
            return
        }
        if (captureBusy) return
        scope.launch {
            try {
                when {
                    captureKind == CaptureKind.PHOTO -> {
                        captureBusy = true
                        confirm("⏳ Se face poza…")
                        dev.capture.startCapture(null)
                        // Safety net if the finish callback never arrives.
                        launch {
                            delay(20_000)
                            if (captureBusy && !recording) captureBusy = false
                        }
                    }
                    recording -> {
                        confirm("⏳ Se oprește înregistrarea…")
                        dev.capture.stopCapture(null)
                    }
                    else -> {
                        confirm("⏳ Pornesc înregistrarea…")
                        dev.capture.startCapture(null)
                    }
                }
            } catch (e: Exception) {
                captureBusy = false
                confirm("✗ Comanda a eșuat: ${e.message ?: e.javaClass.simpleName}", ok = false)
            }
        }
    }

    // ---------- connection ----------
    fun scan(context: Context, scope: CoroutineScope) {
        if (busy) return
        appContext = context.applicationContext
        appScope = scope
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
        appContext = context.applicationContext
        appScope = scope
        busy = true
        status = "Mă conectez la ${bleDevice.name ?: "cameră"} prin Bluetooth…"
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
                onConnected(context, scope, wifi)
            } catch (e: Exception) {
                fail("Conectarea a eșuat: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Direct Wi-Fi connect when the phone is already on the camera hotspot. */
    fun connectDirectWifi(context: Context, scope: CoroutineScope) {
        if (busy) return
        appContext = context.applicationContext
        appScope = scope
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
                onConnected(context, scope, wifi)
            } catch (e: Exception) {
                fail("Conectarea directă a eșuat: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun onConnected(context: Context, scope: CoroutineScope, wifi: CameraDevice) {
        device = wifi
        connected = true
        busy = false
        configured = false
        attachCaptureListener(wifi)
        status = "Conectat la cameră. Configurez 360 și pornesc preview-ul…"
        confirm("Conectat la cameră ✓")
        ensureConfiguredThenPreview(context, scope)
    }

    private fun fail(message: String) {
        busy = false
        connected = false
        status = message
        confirm("✗ $message", ok = false)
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
        detachCaptureListener()
        runCatching { device?.release() }
        device = null
        connected = false
        configured = false
        recording = false
        captureBusy = false
        recordingLabel = ""
        works.clear()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        wifiCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        wifiCallback = null
        runCatching { cm.bindProcessToNetwork(null) }
        status = "Deconectat."
        confirm("Deconectat de la cameră.")
    }

    // ---------- camera + local media ----------
    fun loadWorks(scope: CoroutineScope) {
        appScope = scope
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

    fun loadLocalWorks(context: Context, scope: CoroutineScope) {
        appContext = context.applicationContext
        appScope = scope
        if (localLoading) return
        SdkBridge.init(context)
        localLoading = true
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching { WorkManager.getAllLocalWorks() }.getOrDefault(emptyList())
            }
            localWorks.clear()
            localWorks += items.sortedByDescending { it.getCreationTime() }
            localLoading = false
        }
    }

    /** Real thumbnail: SDK thumbnail first, SDK image export as fallback. Cached, max 2 at a time. */
    suspend fun loadThumb(context: Context, work: WorkWrapper): Bitmap? {
        val key = work.getIdenticalKey()
        thumbCache[key]?.let { return it }
        synchronized(thumbInProgress) {
            if (key in thumbInProgress) return null
            thumbInProgress += key
        }
        try {
            val bmp = thumbSemaphore.withPermit {
                withContext(Dispatchers.IO) {
                    runCatching { work.loadThumbnail() }.getOrNull()
                        ?.let { scaleDown(it, 384) }
                        ?: exportThumb(context, work)?.let { scaleDown(it, 384) }
                }
            }
            if (bmp != null) thumbCache[key] = bmp
            return bmp
        } finally {
            synchronized(thumbInProgress) { thumbInProgress -= key }
        }
    }

    private fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src
        val scale = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    private suspend fun exportThumb(context: Context, work: WorkWrapper): Bitmap? {
        val dir = File(context.externalCacheDir, "360studio/thumbs").apply { mkdirs() }
        val out = File(dir, "thumb-${work.getIdenticalKey().hashCode()}-${System.nanoTime()}.jpg")
        val params = ImageExportParams(work).apply {
            exportMode = if (work.isPanoramaFile()) ExportMode.PANORAMA else ExportMode.SPHERE
            targetPath = out.absolutePath
            width = 512
            height = 256
            screenRatio = intArrayOf(2, 1)
        }
        if (!work.isExtraDataLoaded()) runCatching { work.loadExtraData() }
        val ok = suspendCancellableCoroutine<Boolean> { cont ->
            var resumed = false
            fun finish(value: Boolean) {
                if (!resumed && cont.isActive) {
                    resumed = true
                    cont.resume(value)
                }
            }
            val callback = object : IExportCallback {
                override fun onStart(id: Int) {}
                override fun onSuccess() = finish(true)
                override fun onFail(throwable: Throwable) = finish(false)
                override fun onCancel() = finish(false)
                override fun onProgress(progress: Float) {}
            }
            runCatching {
                if (work.isVideo()) ExporterManager.exportVideoToImage(params, callback)
                else ExporterManager.exportImage(params, callback)
            }.onFailure { finish(false) }
        }
        val bmp = if (ok && out.exists()) {
            runCatching { BitmapFactory.decodeFile(out.absolutePath) }.getOrNull()
        } else null
        runCatching { out.delete() }
        return bmp
    }

    /** Downloads at original quality (the SDK transfers the camera files as-is). */
    fun download(scope: CoroutineScope, work: WorkWrapper, onDone: (String) -> Unit) {
        appScope = scope
        scope.launch {
            confirm("⏳ Descarc materialul la calitate originală…")
            val ok = downloadOne(work)
            val msg = if (ok) "Descărcat pe telefon la calitate originală ✓ Îl găsești în Album → Descărcate."
            else "✗ Descărcarea a eșuat. Apasă din nou ca să reiei."
            confirm(msg, ok = ok)
            onDone(msg)
            if (ok) {
                loadWorks(scope)
                appContext?.let { loadLocalWorks(it, scope) }
            }
        }
    }

    fun downloadMany(scope: CoroutineScope, selected: List<WorkWrapper>, onDone: (String) -> Unit) {
        appScope = scope
        scope.launch {
            var done = 0
            var failed = 0
            for ((index, work) in selected.withIndex()) {
                downloadProgress = "Fișierul ${index + 1} din ${selected.size}…"
                if (downloadOne(work)) done++ else failed++
            }
            downloadProgress = null
            val msg = "Descărcate $done din ${selected.size} la calitate originală ✓" +
                if (failed > 0) " $failed au eșuat — selectează-le din nou ca să reiei." else ""
            confirm(msg, ok = failed == 0)
            onDone(msg)
            loadWorks(scope)
            appContext?.let { loadLocalWorks(it, scope) }
        }
    }

    private suspend fun downloadOne(work: WorkWrapper): Boolean {
        downloadProgress = "Descarc… 0%"
        var success = false
        var lastPct = -1
        work.download { total, progress ->
            val pct = if (total > 0) (progress * 100 / total).toInt() else 0
            if (pct != lastPct) {
                lastPct = pct
                downloadProgress = "Descarc… $pct% (${progress / 1048576} / ${total / 1048576} MB)"
            }
        }.onSuccess { success = true }.onFailure { success = false }
        downloadProgress = null
        return success
    }
}

/**
 * Live 360 preview with the controls Gabriel asked for, like the original
 * app: Foto/Video switch, big central shutter, gallery shortcut.
 * NOT inside a scroll container, so finger drag rotates the 360 image
 * instead of scrolling the page.
 */
@Composable
fun LivePreviewWithControls(onOpenGallery: () -> Unit, onOpenWork: (WorkWrapper) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val latest = CameraController.works.firstOrNull()
    var latestThumb by remember(latest?.getIdenticalKey()) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(latest?.getIdenticalKey()) {
        if (latest != null) latestThumb = CameraController.loadThumb(context, latest)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(CameraController.previewAspect.coerceIn(0.6f, 1.8f))
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black)
    ) {
        if (CameraController.connected) {
            AndroidView(
                factory = { ctx ->
                    InstaCapturePlayerView(ctx).also { pv ->
                        pv.setLifecycle(lifecycleOwner.lifecycle)
                        CameraController.attachPlayerView(pv, scope)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("◎", color = Color(0xFF8A94A8), fontSize = 40.sp)
                Text(
                    "Preview live 360\nConectează camera ca să vezi imaginea aici\nși să o miști cu degetul.",
                    color = Color(0xFF8A94A8), fontSize = 15.sp
                )
            }
        }

        // Top-left: live / recording state
        Box(
            modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                when {
                    CameraController.recording ->
                        "● REC ${CameraController.recordingLabel}"
                    CameraController.previewReady -> "● Preview live 360"
                    CameraController.connected -> "… Pornesc preview-ul"
                    else -> "○ Neconectat"
                },
                color = if (CameraController.recording) Color(0xFFFF5252) else Color.White,
                fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
        }
        if (CameraController.previewReady && !CameraController.recording) {
            Box(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                    .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text("Trage pentru 360° • ciupește pentru zoom",
                    color = Color.White, fontSize = 11.sp)
            }
        }

        // Command confirmation, always visible on the preview
        CameraController.commandMessage?.let { msg ->
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (CameraController.commandOk) Color(0xFF1B5E20).copy(alpha = 0.9f)
                        else Color(0xFF7F1D1D).copy(alpha = 0.92f)
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(msg, color = Color.White, fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }

        // Bottom controls: Foto/Video switch + gallery | shutter | spacer
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ModeButton("Foto", CameraController.captureKind == CaptureKind.PHOTO,
                    enabled = !CameraController.recording && !CameraController.captureBusy) {
                    CameraController.switchKind(CaptureKind.PHOTO, scope)
                }
                ModeButton("Video", CameraController.captureKind == CaptureKind.VIDEO,
                    enabled = !CameraController.recording && !CameraController.captureBusy) {
                    CameraController.switchKind(CaptureKind.VIDEO, scope)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery shortcut with the latest thumbnail
                Box(
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF161C28))
                        .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .clickable { if (latest != null) onOpenWork(latest) else onOpenGallery() },
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = latestThumb
                    if (thumb != null) {
                        Image(bitmap = thumb.asImageBitmap(), contentDescription = "Ultimul material",
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Text("▦", color = Color.White, fontSize = 22.sp)
                    }
                }
                ShutterButton(
                    kind = CameraController.captureKind,
                    recording = CameraController.recording,
                    busy = CameraController.captureBusy
                ) { CameraController.shutter(scope) }
                Spacer(Modifier.size(52.dp))
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { CameraController.stopPreview() }
    }
}

@Composable
private fun ModeButton(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) Color(0xFFFFC400) else Color.Transparent)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 22.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (selected) Color.Black else Color.White.copy(alpha = if (enabled) 1f else 0.4f),
            fontWeight = FontWeight.Bold, fontSize = 15.sp
        )
    }
}

@Composable
private fun ShutterButton(
    kind: CaptureKind, recording: Boolean, busy: Boolean, onClick: () -> Unit
) {
    Box(
        modifier = Modifier.size(76.dp).clip(CircleShape)
            .border(4.dp, Color.White, CircleShape)
            .clickable(enabled = !busy) { onClick() }
            .padding(7.dp),
        contentAlignment = Alignment.Center
    ) {
        if (busy) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(34.dp))
        } else if (recording) {
            Box(
                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFFFF3B30))
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize().clip(CircleShape)
                    .background(if (kind == CaptureKind.VIDEO) Color(0xFFFF3B30) else Color.White)
            )
        }
    }
}

@Composable
fun CameraMediaSection(
    onOpenWork: (WorkWrapper) -> Unit,
    onDownloaded: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val selected = remember { mutableStateListOf<String>() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Galeria camerei", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            OutlinedButton(
                onClick = { CameraController.loadWorks(scope) },
                enabled = CameraController.connected && !CameraController.worksLoading
            ) { Text("Reîncarcă") }
        }
        when {
            !CameraController.connected ->
                Text("Conectează camera ca să vezi pozele și clipurile de pe ea, cu miniaturi.",
                    color = Color(0xFF8A94A8), fontSize = 14.sp)
            CameraController.worksLoading && CameraController.works.isEmpty() ->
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
                    if (selected.isNotEmpty()) {
                        OutlinedButton(onClick = { selected.clear() }) { Text("Deselectează") }
                    }
                    Button(
                        onClick = {
                            val chosen = CameraController.works
                                .filter { it.getIdenticalKey() in selected }
                            selected.clear()
                            CameraController.downloadMany(scope, chosen, onDownloaded)
                        },
                        enabled = selected.isNotEmpty()
                    ) { Text("Descarcă (${selected.size})") }
                }
                Text(
                    "Apasă pe un material ca să-l deschizi și să-l editezi. " +
                        "Bifează ○ ca să selectezi mai multe pentru descărcare la calitate originală.",
                    color = Color(0xFF8A94A8), fontSize = 13.sp
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(460.dp)
                ) {
                    items(CameraController.works, key = { it.getIdenticalKey() }) { work ->
                        WorkCell(
                            work = work,
                            selected = work.getIdenticalKey() in selected,
                            onOpen = { onOpenWork(work) },
                            onToggleSelect = {
                                val key = work.getIdenticalKey()
                                if (key in selected) selected -= key else selected += key
                            },
                            onDownload = { CameraController.download(scope, work, onDownloaded) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WorkCell(
    work: WorkWrapper,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    onDownload: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(work.getIdenticalKey()) {
        mutableStateOf(CameraController.thumbCache[work.getIdenticalKey()])
    }
    var thumbFailed by remember(work.getIdenticalKey()) { mutableStateOf(false) }
    LaunchedEffect(work.getIdenticalKey()) {
        if (thumb == null) {
            thumb = CameraController.loadThumb(context, work)
            if (thumb == null) thumbFailed = true
        }
    }
    Column(
        modifier = Modifier.clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161C28))
            .clickable { onOpen() }
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f)) {
            val bmp = thumb
            when {
                bmp != null -> Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
                thumbFailed -> Box(
                    modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center
                ) {
                    Text(if (work.isVideo()) "▶" else "▦",
                        color = Color(0xFF8A94A8), fontSize = 26.sp)
                }
                else -> Box(
                    modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = Color(0xFFFFC400), modifier = Modifier.size(22.dp))
                }
            }
            // Select toggle
            Box(
                modifier = Modifier.align(Alignment.TopStart).padding(5.dp)
                    .size(28.dp).clip(CircleShape)
                    .background(
                        if (selected) Color(0xFFFFC400) else Color.Black.copy(alpha = 0.55f)
                    )
                    .border(1.5.dp, Color.White, CircleShape)
                    .clickable { onToggleSelect() },
                contentAlignment = Alignment.Center
            ) {
                Text(if (selected) "✓" else "",
                    color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            // Download one
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
                    .size(28.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { onDownload() },
                contentAlignment = Alignment.Center
            ) {
                Text("⬇", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            if (work.isVideo()) {
                Box(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("▶ ${formatDuration(work.getDurationInMs())}",
                        color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (work.isPanoramaFile()) {
                Box(
                    modifier = Modifier.align(Alignment.BottomStart).padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFFFC400))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("360°", color = Color.Black, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) {
            Text(
                SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ro"))
                    .format(Date(work.getCreationTime())),
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium
            )
            Text(
                "${work.getWidth()}×${work.getHeight()}" +
                    if (work.isVideo()) " • ${work.getFps().roundToInt()}fps" else "",
                color = Color(0xFF8A94A8), fontSize = 10.sp
            )
            Text(
                if (work.isLocalFile()) "Pe telefon • ${work.getFileSize() / 1048576} MB"
                else "Pe cameră • ${work.getFileSize() / 1048576} MB",
                color = Color(0xFF8A94A8), fontSize = 10.sp
            )
        }
    }
}
