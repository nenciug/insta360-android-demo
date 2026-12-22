package ro.gabriel.studio360

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import com.arashivision.sdk.common.exception.InstaException
import com.arashivision.sdk.media.api.common.ExportMode
import com.arashivision.sdk.media.api.common.OffsetType
import com.arashivision.sdk.media.api.common.RenderModel
import com.arashivision.sdk.media.api.common.StabType
import com.arashivision.sdk.media.api.export.ExporterManager
import com.arashivision.sdk.media.api.export.IExportCallback
import com.arashivision.sdk.media.api.listener.PlayerViewListener
import com.arashivision.sdk.media.api.listener.VideoStatusListener
import com.arashivision.sdk.media.api.params.ImageExportParams
import com.arashivision.sdk.media.api.params.ImagePlayerParams
import com.arashivision.sdk.media.api.params.VideoExportParams
import com.arashivision.sdk.media.api.params.VideoPlayerParams
import com.arashivision.sdk.media.api.work.WorkWrapper
import com.arashivision.sdk.media.player.image.InstaImagePlayerView
import com.arashivision.sdk.media.player.video.InstaVideoPlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private val WeCardBg = Color(0xFF161C28)
private val WeAccent = Color(0xFFFFC400)
private val WeMuted = Color(0xFF8A94A8)

/**
 * Editor for camera files (on the camera or already downloaded), using the
 * official media SDK exactly like the demo player screens:
 * loadExtraData -> InstaVideo/ImagePlayerView with 360 gestures ->
 * ExporterManager export (flat reframe from the current viewpoint, or full
 * 360 panorama). Optional second stage (trim/speed/adjustments/text/music)
 * runs locally through Media3. Export lands in the phone gallery.
 */
@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun WorkEditorScreen(work: WorkWrapper, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val key = work.getIdenticalKey()

    var ready by remember(key) { mutableStateOf(false) }
    var status by remember(key) { mutableStateOf("Pregătesc materialul…") }
    var exporting by remember(key) { mutableStateOf(false) }
    var exportProgress by remember(key) { mutableFloatStateOf(0f) }
    var playing by remember(key) { mutableStateOf(false) }
    var positionMs by remember(key) { mutableLongStateOf(0L) }
    var durationMs by remember(key) { mutableLongStateOf(work.getDurationInMs()) }

    var aspect by remember(key) { mutableStateOf("9:16") }
    var flatExport by remember(key) { mutableStateOf(true) }
    var resolution by remember(key) { mutableStateOf("1080p") }
    var fps by remember(key) { mutableStateOf(30) }
    var trim by remember(key) { mutableStateOf(0f..1f) }
    var speed by remember(key) { mutableFloatStateOf(1f) }
    var brightness by remember(key) { mutableFloatStateOf(0f) }
    var contrast by remember(key) { mutableFloatStateOf(0f) }
    var saturation by remember(key) { mutableFloatStateOf(0f) }
    var temperature by remember(key) { mutableFloatStateOf(0f) }
    var grayscale by remember(key) { mutableStateOf(false) }
    var overlayText by remember(key) { mutableStateOf("") }
    var sticker by remember(key) { mutableStateOf("") }
    var musicUri by remember(key) { mutableStateOf<Uri?>(null) }
    val musicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> musicUri = uri }

    var videoView by remember(key) { mutableStateOf<InstaVideoPlayerView?>(null) }
    var imageView by remember(key) { mutableStateOf<InstaImagePlayerView?>(null) }
    var playerNonce by remember(key) { mutableStateOf(0) }

    fun screenRatio(): IntArray = when (aspect) {
        "16:9" -> intArrayOf(16, 9)
        "1:1" -> intArrayOf(1, 1)
        "4:5" -> intArrayOf(4, 5)
        "2:1" -> intArrayOf(2, 1)
        else -> intArrayOf(9, 16)
    }

    fun prepareVideo() {
        val pv = videoView ?: return
        val params = VideoPlayerParams(work).apply {
            isAutoPlayAfterPrepared = true
            isLooping = true
            isGestureEnabled = work.isPanoramaFile()
            screenRatio = screenRatio()
            renderModel = RenderModel.AUTO
            stabType = StabType.AUTO
            offsetType = OffsetType.ORIGINAL
        }
        pv.setListener(object : PlayerViewListener {
            override fun onLoadingStatusChanged(isLoading: Boolean) {}
            override fun onLoadingFinish() { status = "Trage cu degetul ca să alegi cadrul 360." }
            override fun onFail(exception: InstaException) {
                status = "Redarea a eșuat: ${exception.message ?: exception.javaClass.simpleName}"
            }
            override fun onFirstFrameRendered() {}
            override fun onReleaseCameraPipeline() {}
        })
        pv.setVideoStatusListener(object : VideoStatusListener {
            override fun onProgressChanged(position: Long, length: Long) {
                positionMs = position
                if (length > 0) durationMs = length
            }
            override fun onPlayStateChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onSeekComplete() { runCatching { pv.resume() } }
            override fun onComplete() { playing = false }
            override fun onPlayingFluencyResult(
                fluentFactor: Double, srcTime: Double, detectTime: Double
            ) {}
        })
        pv.prepare(params)
        pv.play()
        playing = true
    }

    fun prepareImage() {
        val pv = imageView ?: return
        val params = ImagePlayerParams(work).apply {
            isGestureEnabled = work.isPanoramaFile()
            isGestureVerticalEnabled = work.isPanoramaFile()
            isGestureHorizontalEnabled = work.isPanoramaFile()
            isGestureZoomEnabled = work.isPanoramaFile()
            screenRatio = screenRatio()
            renderModel = RenderModel.AUTO
            stabType = StabType.AUTO
            offsetType = OffsetType.ORIGINAL
        }
        pv.setListener(object : PlayerViewListener {
            override fun onLoadingStatusChanged(isLoading: Boolean) {}
            override fun onLoadingFinish() { status = "Trage cu degetul ca să alegi cadrul 360." }
            override fun onFail(exception: InstaException) {
                status = "Afișarea a eșuat: ${exception.message ?: exception.javaClass.simpleName}"
            }
            override fun onFirstFrameRendered() {}
            override fun onReleaseCameraPipeline() {}
        })
        pv.prepare(params)
        pv.play()
    }

    LaunchedEffect(key) {
        SdkBridge.init(context)
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                if (!work.isExtraDataLoaded()) work.loadExtraData()
                work.isExtraDataLoaded()
            }.getOrDefault(false)
        }
        ready = ok
        status = if (ok) "Material pregătit. Alege cadrul cu degetul, apoi exportă."
        else "Nu am putut citi datele complete ale materialului. " +
            "Dacă e pe cameră, ține camera conectată și încearcă din nou."
        if (ok) {
            if (work.isVideo()) prepareVideo() else prepareImage()
        }
    }
    DisposableEffect(key) {
        onDispose {
            runCatching { videoView?.destroy() }
            runCatching { imageView?.destroy() }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack) { Text("‹ Înapoi") }
            Spacer(Modifier.padding(horizontal = 6.dp))
            Column {
                Text(
                    if (work.isVideo()) "Editor video 360" else "Editor foto 360",
                    fontSize = 20.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ro"))
                        .format(Date(work.getCreationTime())) +
                        " • ${work.getWidth()}×${work.getHeight()}" +
                        if (work.isLocalFile()) " • pe telefon" else " • pe cameră",
                    color = WeMuted, fontSize = 12.sp
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        // Player: outside any scroll container so 360 gestures work.
        val ratio = when (aspect) {
            "16:9" -> 16f / 9f; "1:1" -> 1f; "4:5" -> 4f / 5f; "2:1" -> 2f; else -> 9f / 16f
        }
        Box(
            modifier = Modifier.fillMaxWidth()
                .aspectRatio(ratio.coerceIn(0.5f, 2f))
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (!ready) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = WeAccent)
                    Spacer(Modifier.height(8.dp))
                    Text("Încarc materialul…", color = WeMuted)
                }
            } else if (work.isVideo()) {
                key(playerNonce) {
                AndroidView(
                    factory = { ctx ->
                        InstaVideoPlayerView(ctx).also { pv ->
                            pv.setLifecycle(lifecycleOwner.lifecycle)
                            videoView = pv
                            prepareVideo()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                }
            } else {
                key(playerNonce) {
                AndroidView(
                    factory = { ctx ->
                        InstaImagePlayerView(ctx).also { pv ->
                            pv.setLifecycle(lifecycleOwner.lifecycle)
                            imageView = pv
                            prepareImage()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                }
            }
            if (exporting) {
                Box(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text("Export… ${(exportProgress * 100).roundToInt()}%",
                        color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (work.isVideo() && ready) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(onClick = {
                    val pv = videoView ?: return@Button
                    if (playing) { runCatching { pv.pause() }; playing = false }
                    else { runCatching { pv.resume() }; playing = true }
                }) { Text(if (playing) "⏸ Pauză" else "▶ Redă") }
                Text(
                    "${formatDuration(positionMs)} / ${formatDuration(durationMs)}",
                    color = WeMuted, fontSize = 13.sp
                )
            }
            Slider(
                value = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f,
                onValueChange = { frac ->
                    positionMs = (frac * durationMs).toLong()
                },
                onValueChangeFinished = {
                    runCatching { videoView?.pause() }
                    runCatching { videoView?.seekTo(positionMs) }
                },
                valueRange = 0f..1f
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(status, color = Color(0xFFB8C0D0))
            }
            item {
                Text("Format cadru", fontWeight = FontWeight.SemiBold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("9:16", "16:9", "1:1", "4:5", "2:1").forEach { fmt ->
                        FilterChip(
                            selected = aspect == fmt,
                            onClick = {
                                if (aspect != fmt) {
                                    aspect = fmt
                                    // Recreate player like the demo does on param change.
                                    if (ready) playerNonce++
                                }
                            },
                            label = { Text(fmt) }
                        )
                    }
                }
            }
            item {
                Text("Tip export", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = flatExport, onClick = { flatExport = true },
                        label = { Text("Plat (cadrul ales)") })
                    FilterChip(selected = !flatExport, onClick = { flatExport = false },
                        label = { Text("360 întreg") })
                }
                Text(
                    if (flatExport) "Exportă exact cadrul pe care îl vezi acum, ca video/poză normală."
                    else "Exportă tot materialul 360, de privit în jur în player compatibil.",
                    color = WeMuted, fontSize = 13.sp
                )
            }
            item {
                Text("Rezoluție export", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("720p", "1080p", "4K").forEach { r ->
                        FilterChip(selected = resolution == r,
                            onClick = { resolution = r }, label = { Text(r) })
                    }
                    if (work.isVideo()) {
                        listOf(24, 30, 60).forEach { f ->
                            FilterChip(selected = fps == f,
                                onClick = { fps = f }, label = { Text("${f}fps") })
                        }
                    }
                }
            }
            if (work.isVideo()) {
                item {
                    Text("Tăiere (început – sfârșit)", fontWeight = FontWeight.SemiBold)
                    RangeSlider(value = trim, onValueChange = { trim = it }, valueRange = 0f..1f)
                    Text(
                        "De la ${formatDuration((trim.start * durationMs).toLong())} " +
                            "la ${formatDuration((trim.endInclusive * durationMs).toLong())}",
                        color = WeMuted
                    )
                    WeSlider("Viteză: ${"%.2f".format(speed)}x", speed, 0.25f..3f) { speed = it }
                }
            }
            item {
                Text("Ajustări imagine", fontWeight = FontWeight.SemiBold)
                WeSlider("Luminozitate", brightness, -0.5f..0.5f) { brightness = it }
                WeSlider("Contrast", contrast, -0.5f..0.5f) { contrast = it }
                WeSlider("Saturație", saturation, -100f..100f) { saturation = it }
                WeSlider("Temperatură (rece ↔ cald)", temperature, -1f..1f) { temperature = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !grayscale, onClick = { grayscale = false },
                        label = { Text("Culori") })
                    FilterChip(selected = grayscale, onClick = { grayscale = true },
                        label = { Text("Alb-negru") })
                    OutlinedButton(onClick = {
                        brightness = 0f; contrast = 0f; saturation = 0f
                        temperature = 0f; grayscale = false
                    }) { Text("Resetează") }
                }
            }
            item {
                OutlinedTextField(
                    value = overlayText, onValueChange = { overlayText = it },
                    label = { Text("Text pe material") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("", "⭐", "❤️", "🔥", "😀", "🎄").forEach { s ->
                        FilterChip(
                            selected = sticker == s, onClick = { sticker = s },
                            label = { Text(if (s.isEmpty()) "Fără sticker" else s) }
                        )
                    }
                }
            }
            if (work.isVideo()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { musicLauncher.launch(arrayOf("audio/*")) },
                            modifier = Modifier.weight(1f)
                        ) { Text(if (musicUri == null) "Adaugă muzică" else "Schimbă muzica") }
                        if (musicUri != null) {
                            OutlinedButton(onClick = { musicUri = null },
                                modifier = Modifier.weight(1f)) { Text("Scoate muzica") }
                        }
                    }
                    if (musicUri != null) {
                        Text("Muzica se mixează peste sunetul clipului la export.",
                            color = WeMuted, fontSize = 13.sp)
                    }
                }
            }
            item {
                Button(
                    enabled = ready && !exporting,
                    onClick = {
                        exporting = true
                        exportProgress = 0f
                        status = "Export în curs… nu închide aplicația."
                        scope.launch {
                            val result = exportWork(
                                context = context, work = work,
                                flat = flatExport, aspect = aspect,
                                resolution = resolution, fps = fps,
                                yaw = currentYaw(videoView, imageView),
                                pitch = currentPitch(videoView, imageView),
                                fov = currentFov(videoView, imageView),
                                distance = currentDistance(videoView, imageView),
                                roll = runCatching { videoView?.getRoll() }.getOrNull() ?: 0f,
                                onProgress = { exportProgress = it },
                                destroyPlayer = {
                                    runCatching { videoView?.destroy() }
                                    runCatching { imageView?.destroy() }
                                    videoView = null
                                    imageView = null
                                    // playerNonce++ only after export ends, so a new
                                    // player is not prepared during SDK export.
                                }
                            )
                            if (result == null) {
                                exporting = false
                                status = "✗ Exportul a eșuat. Verifică conexiunea cu camera " +
                                    "(dacă materialul e pe ea) și încearcă din nou."
                                CameraController.confirm(status, ok = false)
                                playerNonce++
                                return@launch
                            }
                            finishExport(
                                context, work, result, trim, speed,
                                brightness, contrast, saturation, temperature, grayscale,
                                overlayText, sticker, musicUri, durationMs
                            ) { msg ->
                                exporting = false
                                status = msg
                                playerNonce++
                                CameraController.confirm(msg, ok = msg.startsWith("Gata"))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (exporting) "Export… ${(exportProgress * 100).roundToInt()}%"
                        else if (work.isVideo()) "Exportă clipul în galerie"
                        else "Exportă poza în galerie"
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Totul se face pe telefon. Exportul plat folosește cadrul ales cu degetul; " +
                        "tăierea, viteza, ajustările, textul și muzica se aplică după.",
                    color = WeMuted, fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun WeSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Text(label, fontSize = 14.sp)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

private fun currentYaw(v: InstaVideoPlayerView?, i: InstaImagePlayerView?): Float =
    runCatching { v?.getYaw() }.getOrNull() ?: runCatching { i?.getYaw() }.getOrNull() ?: 0f

private fun currentPitch(v: InstaVideoPlayerView?, i: InstaImagePlayerView?): Float =
    runCatching { v?.getPitch() }.getOrNull() ?: runCatching { i?.getPitch() }.getOrNull() ?: 0f

private fun currentFov(v: InstaVideoPlayerView?, i: InstaImagePlayerView?): Float =
    runCatching { v?.getFov() }.getOrNull() ?: runCatching { i?.getFov() }.getOrNull() ?: 90f

private fun currentDistance(v: InstaVideoPlayerView?, i: InstaImagePlayerView?): Float =
    runCatching { v?.getDistance() }.getOrNull()
        ?: runCatching { i?.getDistance() }.getOrNull() ?: 0f

private fun outputDimensions(aspect: String, resolution: String, flat: Boolean): Pair<Int, Int> {
    if (!flat) {
        return when (resolution) {
            "720p" -> 2560 to 1280
            "4K" -> 5760 to 2880
            else -> 3840 to 1920
        }
    }
    val short = when (resolution) { "720p" -> 720; "4K" -> 2160; else -> 1080 }
    return when (aspect) {
        "16:9" -> (short * 16 / 9) to short
        "1:1" -> short to short
        "4:5" -> (short * 4 / 5) to short
        "2:1" -> (short * 2) to short
        else -> short to (short * 16 / 9)
    }
}

/** Stage 1: SDK stitch/reframe export. Player must be destroyed first (demo rule). */
private suspend fun exportWork(
    context: Context, work: WorkWrapper, flat: Boolean, aspect: String,
    resolution: String, fps: Int, yaw: Float, pitch: Float, fov: Float,
    distance: Float, roll: Float,
    onProgress: (Float) -> Unit, destroyPlayer: () -> Unit
): File? {
    val (w, h) = outputDimensions(aspect, resolution, flat)
    val ratio = when (aspect) {
        "16:9" -> intArrayOf(16, 9); "1:1" -> intArrayOf(1, 1)
        "4:5" -> intArrayOf(4, 5); "2:1" -> intArrayOf(2, 1)
        else -> intArrayOf(9, 16)
    }
    val dir = File(context.externalCacheDir, "360studio/export").apply { mkdirs() }
    val out = File(
        dir,
        "export-${System.currentTimeMillis()}.${if (work.isVideo()) "mp4" else "jpg"}"
    )
    destroyPlayer()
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
            override fun onProgress(progress: Float) = onProgress(progress.coerceIn(0f, 1f))
        }
        runCatching {
            if (work.isVideo()) {
                val params = VideoExportParams(work).apply {
                    exportMode = if (flat) ExportMode.SPHERE else ExportMode.PANORAMA
                    targetPath = out.absolutePath
                    width = w
                    height = h
                    this.fps = fps
                    bitrate = when (resolution) {
                        "720p" -> 8 * 1024 * 1024
                        "4K" -> 32 * 1024 * 1024
                        else -> 16 * 1024 * 1024
                    }
                    screenRatio = if (flat) ratio else intArrayOf(2, 1)
                    stabType = StabType.AUTO
                    offsetType = OffsetType.ORIGINAL
                    isDynamicStitch = true
                    this.yaw = yaw
                    this.pitch = pitch
                    this.fov = fov
                    this.distance = distance
                    this.roll = roll
                }
                ExporterManager.exportVideo(params, callback)
            } else {
                val params = ImageExportParams(work).apply {
                    exportMode = if (flat) ExportMode.SPHERE else ExportMode.PANORAMA
                    targetPath = out.absolutePath
                    width = w
                    height = h
                    screenRatio = if (flat) ratio else intArrayOf(2, 1)
                    stabType = StabType.AUTO
                    offsetType = OffsetType.ORIGINAL
                    isDynamicStitch = true
                    this.yaw = yaw
                    this.pitch = pitch
                    this.fov = fov
                    this.distance = distance
                }
                ExporterManager.exportImage(params, callback)
            }
        }.onFailure { finish(false) }
    }
    return if (ok && out.exists() && out.length() > 0) out else null
}

/** Stage 2: adjustments/trim/music when requested, then save to gallery. */
@UnstableApi
private suspend fun finishExport(
    context: Context, work: WorkWrapper, sdkFile: File,
    trim: ClosedFloatingPointRange<Float>, speed: Float,
    brightness: Float, contrast: Float, saturation: Float, temperature: Float,
    grayscale: Boolean, overlayText: String, sticker: String,
    musicUri: Uri?, durationMs: Long,
    onDone: (String) -> Unit
) {
    val needsStage2 = brightness != 0f || contrast != 0f || saturation != 0f ||
        temperature != 0f || grayscale || overlayText.isNotBlank() || sticker.isNotBlank() ||
        (work.isVideo() && (trim.start > 0.001f || trim.endInclusive < 0.999f ||
            speed != 1f || musicUri != null))
    if (!needsStage2) {
        val saved = withContext(Dispatchers.IO) {
            saveFileToGallery(context, sdkFile, work.isVideo())
        }
        onDone(
            if (saved != null) "Gata! Salvat în galerie: $saved ✓"
            else "Gata! Salvat la: ${sdkFile.absolutePath}"
        )
        return
    }
    if (!work.isVideo()) {
        val msg = withContext(Dispatchers.IO) {
            val bmp = BitmapFactory.decodeFile(sdkFile.absolutePath)
                ?: return@withContext "✗ Nu am putut citi poza exportată."
            val edited = applyPhotoAdjustments(
                bmp, brightness, contrast, saturation, temperature,
                grayscale, "Original", overlayText, sticker
            )
            val outFile = File(
                File(context.externalCacheDir, "360studio/export").apply { mkdirs() },
                "poza-${System.currentTimeMillis()}.jpg"
            )
            outFile.outputStream().use { stream ->
                edited.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, stream)
            }
            val saved = saveFileToGallery(context, outFile, isVideo = false)
            if (saved != null) "Gata! Poză salvată în galerie: $saved ✓"
            else "Gata! Poză salvată la: ${outFile.absolutePath}"
        }
        onDone(msg)
        return
    }
    exportVideoUri(
        context = context,
        uri = Uri.fromFile(sdkFile),
        durationMs = durationMs,
        trim = trim,
        splits = emptyList(),
        speed = speed,
        brightness = brightness, contrast = contrast, saturation = saturation,
        temperature = temperature, grayscale = grayscale,
        overlayText = overlayText, sticker = sticker,
        aspect = "Original", resolution = "1080p", fps = 30,
        viewpoint = Viewpoint(0, 0f, 0f, 140f),
        musicUri = musicUri, musicVolume = 0.7f
    ) { file, msg ->
        if (file != null) {
            val saved = saveFileToGallery(context, file, isVideo = true)
            onDone(
                if (saved != null) "Gata! Clip salvat în galerie: $saved ✓"
                else "Gata! Clip salvat la: ${file.absolutePath}"
            )
        } else {
            onDone("✗ $msg Exportul 360 fără ajustări ar funcționa; încearcă fără tăiere/muzică.")
        }
    }
}
