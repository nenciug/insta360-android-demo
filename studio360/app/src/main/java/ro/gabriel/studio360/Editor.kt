package ro.gabriel.studio360

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val EditorCardBg = Color(0xFF161C28)
private val EditorAccent = Color(0xFFFFC400)
private val EditorMuted = Color(0xFF8A94A8)

data class Viewpoint(val atMs: Long, val yaw: Float, val pitch: Float, val fov: Float)

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun StudioEditorScreen(item: MediaItem?, media: List<MediaItem>, onPick: (MediaItem) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var speed by remember(item?.id) { mutableFloatStateOf(1f) }
    var brightness by remember(item?.id) { mutableFloatStateOf(0f) }
    var contrast by remember(item?.id) { mutableFloatStateOf(0f) }
    var saturation by remember(item?.id) { mutableFloatStateOf(0f) }
    var temperature by remember(item?.id) { mutableFloatStateOf(0f) }
    var grayscale by remember(item?.id) { mutableStateOf(false) }
    var overlayText by remember(item?.id) { mutableStateOf("") }
    var sticker by remember(item?.id) { mutableStateOf("") }
    var trim by remember(item?.id) { mutableStateOf(0f..1f) }
    var aspect by remember(item?.id) { mutableStateOf("16:9") }
    var resolution by remember(item?.id) { mutableStateOf("1080p") }
    var fps by remember(item?.id) { mutableStateOf(30) }
    var yaw by remember(item?.id) { mutableFloatStateOf(0f) }
    var pitch by remember(item?.id) { mutableFloatStateOf(0f) }
    var fov by remember(item?.id) { mutableFloatStateOf(90f) }
    val viewpoints = remember(item?.id) { mutableStateListOf<Viewpoint>() }
    val splits = remember(item?.id) { mutableStateListOf<Float>() }
    var musicUri by remember(item?.id) { mutableStateOf<Uri?>(null) }
    var musicVolume by remember(item?.id) { mutableFloatStateOf(0.7f) }
    var frames by remember(item?.id) { mutableStateOf<List<Bitmap>>(emptyList()) }
    val musicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> musicUri = uri }

    LaunchedEffect(item?.id) {
        frames = if (item?.isVideo == true) {
            withContext(Dispatchers.IO) { extractFrames(context, item.uri, 8) }
        } else emptyList()
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Editor", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (item == null) {
            EditorInfo("Alege un material", "Deschide Albumul și atinge un clip sau o poză, sau alege de mai jos.")
            media.take(10).forEach { m ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onPick(m) },
                    colors = CardDefaults.cardColors(containerColor = EditorCardBg),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        "${if (m.isVideo) "▶" else "▦"}  ${m.name}",
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            return@Column
        }
        Text(item.name, color = Color(0xFFB8C0D0))
        if (item.name.lowercase().endsWith(".insv") || item.name.lowercase().endsWith(".insp")) {
            EditorInfo(
                "Fișier 360 brut",
                "Acesta e fișierul brut de pe cameră. Deschide-l din Album → " +
                    "„Descărcate de pe cameră” sau din Galeria camerei: acolo îl vezi " +
                    "360 cu degetul și îl exporți plat sau 360, cu sunet și ajustări."
            )
            return@Column
        }

        if (item.isVideo) {
            EditorVideoPlayer(item, speed, aspect)
            if (frames.isNotEmpty()) {
                Text("Timeline", fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    frames.forEach { frame ->
                        Image(
                            bitmap = frame.asImageBitmap(), contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 72.dp, height = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
            Text("Tăiere (început – sfârșit)", fontWeight = FontWeight.SemiBold)
            RangeSlider(value = trim, onValueChange = { trim = it }, valueRange = 0f..1f)
            Text(
                "De la ${formatDuration((trim.start * item.durationMs).toLong())} " +
                    "la ${formatDuration((trim.endInclusive * item.durationMs).toLong())}",
                color = EditorMuted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val mid = (trim.start + trim.endInclusive) / 2f
                        if (splits.none { kotlin.math.abs(it - mid) < 0.01f }) splits += mid
                        status = "Clip împărțit la ${formatDuration((mid * item.durationMs).toLong())}. " +
                            "Exportul unește segmentele în ordine."
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Împarte la mijloc") }
                OutlinedButton(
                    onClick = { splits.clear(); status = "Împărțirile au fost șterse." },
                    modifier = Modifier.weight(1f)
                ) { Text("Șterge împărțirile") }
            }
            if (splits.isNotEmpty()) {
                Text(
                    "Segmente: ${splits.size + 1} (tăieturi la " +
                        splits.sorted().joinToString { formatDuration((it * item.durationMs).toLong()) } + ")",
                    color = EditorMuted, fontSize = 13.sp
                )
            }
            AdjustmentSlider("Viteză: ${"%.2f".format(speed)}x", speed, 0.25f..3f) { speed = it }
        } else {
            PhotoPreview(item, brightness, contrast, saturation, temperature, grayscale, aspect)
        }

        Text("Ajustări imagine", fontWeight = FontWeight.SemiBold)
        AdjustmentSlider("Luminozitate", brightness, -0.5f..0.5f) { brightness = it }
        AdjustmentSlider("Contrast", contrast, -0.5f..0.5f) { contrast = it }
        AdjustmentSlider("Saturație", saturation, -100f..100f) { saturation = it }
        AdjustmentSlider("Temperatură (rece ↔ cald)", temperature, -1f..1f) { temperature = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !grayscale, onClick = { grayscale = false },
                label = { Text("Culori") })
            FilterChip(selected = grayscale, onClick = { grayscale = true },
                label = { Text("Alb-negru") })
            OutlinedButton(onClick = {
                brightness = 0f; contrast = 0f; saturation = 0f; temperature = 0f; grayscale = false
            }) { Text("Resetează") }
        }

        Text("Format / reframe", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("16:9", "9:16", "1:1", "4:5", "Original").forEach { fmt ->
                FilterChip(selected = aspect == fmt, onClick = { aspect = fmt },
                    label = { Text(fmt) })
            }
        }
        if (item.isVideo) {
            Text("Punct de vedere 360 (reframe)", fontWeight = FontWeight.SemiBold)
            AdjustmentSlider("Rotire stânga-dreapta: ${yaw.toInt()}°", yaw, -180f..180f) { yaw = it }
            AdjustmentSlider("Înclinare sus-jos: ${pitch.toInt()}°", pitch, -90f..90f) { pitch = it }
            AdjustmentSlider("Câmp vizual: ${fov.toInt()}°", fov, 40f..140f) { fov = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val at = ((trim.start + trim.endInclusive) / 2f * item.durationMs).toLong()
                        viewpoints += Viewpoint(at, yaw, pitch, fov)
                        status = "Punct de vedere salvat la ${formatDuration(at)} " +
                            "(rotire ${yaw.toInt()}°, înclinare ${pitch.toInt()}°, câmp ${fov.toInt()}°)."
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Adaugă punct de vedere") }
                OutlinedButton(
                    onClick = { viewpoints.clear() },
                    modifier = Modifier.weight(1f)
                ) { Text("Șterge punctele") }
            }
            if (viewpoints.isNotEmpty()) {
                Text(
                    viewpoints.joinToString("\n") {
                        "• ${formatDuration(it.atMs)} — rotire ${it.yaw.toInt()}°, " +
                            "înclinare ${it.pitch.toInt()}°, câmp ${it.fov.toInt()}°"
                    },
                    color = EditorMuted, fontSize = 13.sp
                )
            }
            Text(
                "La export, cadrul e decupat după punctul de vedere ales (primul salvat, " +
                    "sau cel curent dacă nu ai salvat niciunul).",
                color = EditorMuted, fontSize = 13.sp
            )
        }

        OutlinedTextField(
            value = overlayText, onValueChange = { overlayText = it },
            label = { Text("Text pe material") }, modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("", "⭐", "❤️", "🔥", "😀", "🎄").forEach { s ->
                FilterChip(
                    selected = sticker == s, onClick = { sticker = s },
                    label = { Text(if (s.isEmpty()) "Fără sticker" else s) }
                )
            }
        }

        if (item.isVideo) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { musicLauncher.launch(arrayOf("audio/*")) },
                    modifier = Modifier.weight(1f)
                ) { Text(if (musicUri == null) "Adaugă muzică" else "Schimbă muzica") }
                if (musicUri != null) {
                    OutlinedButton(onClick = { musicUri = null }, modifier = Modifier.weight(1f)) {
                        Text("Scoate muzica")
                    }
                }
            }
            if (musicUri != null) {
                Text("Muzica se mixează peste sunetul clipului la export și se repetă până la final.",
                    color = EditorMuted, fontSize = 13.sp)
            }
            Text("Export", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("720p", "1080p", "4K").forEach { r ->
                    FilterChip(selected = resolution == r, onClick = { resolution = r },
                        label = { Text(r) })
                }
                listOf(24, 30, 60).forEach { f ->
                    FilterChip(selected = fps == f, onClick = { fps = f },
                        label = { Text("${f}fps") })
                }
            }
        }

        Button(
            onClick = {
                status = "Export în curs…"
                if (item.isVideo) {
                    exportVideo(
                        context, item, trim, splits.sorted(), speed,
                        brightness, contrast, saturation, temperature, grayscale,
                        overlayText, sticker, aspect, resolution, fps,
                        viewpoints.firstOrNull() ?: Viewpoint(0, yaw, pitch, fov),
                        musicUri, musicVolume
                    ) { msg -> scope.launch { status = msg } }
                } else {
                    scope.launch {
                        status = withContext(Dispatchers.IO) {
                            exportPhoto(context, item, brightness, contrast, saturation,
                                temperature, grayscale, overlayText, sticker, aspect)
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (item.isVideo) "Exportă clipul" else "Salvează poza editată") }

        if (status.isNotEmpty()) EditorInfo("Stare", status)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AdjustmentSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Text(label, fontSize = 14.sp)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun EditorInfo(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = EditorCardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(body, color = Color(0xFFB8C0D0))
        }
    }
}

@Composable
private fun EditorVideoPlayer(item: MediaItem, speed: Float, aspect: String) {
    val context = LocalContext.current
    val player = remember(item.uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(ExoMediaItem.fromUri(item.uri))
            prepare()
            playWhenReady = false
        }
    }
    LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
    DisposableEffect(player) { onDispose { player.release() } }
    val ratio = when (aspect) {
        "9:16" -> 9f / 16f; "1:1" -> 1f; "4:5" -> 4f / 5f; else -> 16f / 9f
    }
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply { this.player = player } },
        modifier = Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(14.dp))
    )
}

@Composable
private fun PhotoPreview(
    item: MediaItem, brightness: Float, contrast: Float, saturation: Float,
    temperature: Float, grayscale: Boolean, aspect: String
) {
    val context = LocalContext.current
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id, brightness, contrast, saturation, temperature, grayscale, aspect) {
        bitmap = withContext(Dispatchers.IO) {
            loadBitmap(context, item.uri)?.let {
                applyPhotoAdjustments(it, brightness, contrast, saturation,
                    temperature, grayscale, aspect, "", "")
            }
        }
    }
    val ratio = when (aspect) {
        "9:16" -> 9f / 16f; "1:1" -> 1f; "4:5" -> 4f / 5f; else -> 4f / 3f
    }
    Box(
        modifier = Modifier.fillMaxWidth().aspectRatio(ratio)
            .clip(RoundedCornerShape(14.dp)).background(Color.Black)
    ) {
        bitmap?.let {
            Image(bitmap = it.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

private fun extractFrames(context: Context, uri: Uri, count: Int): List<Bitmap> {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val durationMs = retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        if (durationMs <= 0) emptyList()
        else (0 until count).mapNotNull { i ->
            val atUs = durationMs * 1000L * i / count
            retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }
    } catch (e: Exception) {
        emptyList()
    } finally {
        runCatching { retriever.release() }
    }
}

private fun loadBitmap(context: Context, uri: Uri): Bitmap? = try {
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
} catch (e: Exception) { null }

internal fun applyPhotoAdjustments(
    src: Bitmap, brightness: Float, contrast: Float, saturation: Float,
    temperature: Float, grayscale: Boolean, aspect: String,
    overlayText: String, sticker: String
): Bitmap {
    var bmp = src
    val targetRatio = when (aspect) {
        "16:9" -> 16f / 9f; "9:16" -> 9f / 16f; "1:1" -> 1f; "4:5" -> 4f / 5f; else -> null
    }
    if (targetRatio != null) {
        val srcRatio = bmp.width.toFloat() / bmp.height
        bmp = if (srcRatio > targetRatio) {
            val w = (bmp.height * targetRatio).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(bmp, (bmp.width - w) / 2, 0, w, bmp.height)
        } else {
            val h = (bmp.width / targetRatio).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(bmp, 0, (bmp.height - h) / 2, bmp.width, h)
        }
    }
    val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val matrix = ColorMatrix()
    if (grayscale) matrix.setSaturation(0f)
    else matrix.setSaturation(1f + saturation / 100f)
    val c = 1f + contrast
    val b = brightness * 255f
    val warm = temperature * 30f
    val adjust = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, b + warm,
            0f, c, 0f, 0f, b,
            0f, 0f, c, 0f, b - warm,
            0f, 0f, 0f, 1f, 0f
        )
    )
    matrix.postConcat(adjust)
    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
    canvas.drawBitmap(bmp, 0f, 0f, paint)
    drawOverlayText(canvas, overlayText, sticker)
    return out
}

private fun drawOverlayText(canvas: Canvas, overlayText: String, sticker: String) {
    val text = listOf(sticker, overlayText).filter { it.isNotBlank() }.joinToString(" ")
    if (text.isBlank()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = canvas.width / 14f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
    }
    val x = (canvas.width - paint.measureText(text)) / 2f
    canvas.drawText(text, x.coerceAtLeast(8f), canvas.height - canvas.width / 16f, paint)
}

private fun exportPhoto(
    context: Context, item: MediaItem, brightness: Float, contrast: Float,
    saturation: Float, temperature: Float, grayscale: Boolean,
    overlayText: String, sticker: String, aspect: String
): String {
    val src = loadBitmap(context, item.uri)
        ?: return "Nu am putut citi poza."
    val out = applyPhotoAdjustments(src, brightness, contrast, saturation,
        temperature, grayscale, aspect, overlayText, sticker)
    val name = "360studio-${System.currentTimeMillis()}.jpg"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/360Studio")
    }
    val uri = context.contentResolver.insert(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
    ) ?: return "Nu am putut crea fișierul în galerie."
    context.contentResolver.openOutputStream(uri)?.use { stream ->
        out.compress(Bitmap.CompressFormat.JPEG, 95, stream)
    } ?: return "Nu am putut scrie poza."
    return "Poză salvată în galerie: Pictures/360Studio/$name"
}

@UnstableApi
private fun exportVideo(
    context: Context, item: MediaItem, trim: ClosedFloatingPointRange<Float>,
    splits: List<Float>, speed: Float, brightness: Float, contrast: Float,
    saturation: Float, temperature: Float, grayscale: Boolean,
    overlayText: String, sticker: String, aspect: String,
    resolution: String, fps: Int, viewpoint: Viewpoint,
    musicUri: Uri?, musicVolume: Float,
    onDone: (String) -> Unit
) {
    exportVideoUri(
        context, item.uri, item.durationMs, trim, splits, speed,
        brightness, contrast, saturation, temperature, grayscale,
        overlayText, sticker, aspect, resolution, fps, viewpoint,
        musicUri, musicVolume
    ) { file, msg ->
        if (file != null) {
            val saved = saveFileToGallery(context, file, isVideo = true)
            onDone(
                if (saved != null) "Gata! Clip salvat în galerie: $saved"
                else "Gata! Clip salvat la: ${file.absolutePath}"
            )
        } else onDone(msg)
    }
}

/** Media3 edit/export pipeline, reusable for gallery clips and SDK exports. */
@UnstableApi
internal fun exportVideoUri(
    context: Context, uri: Uri, durationMs: Long,
    trim: ClosedFloatingPointRange<Float>,
    splits: List<Float>, speed: Float, brightness: Float, contrast: Float,
    saturation: Float, temperature: Float, grayscale: Boolean,
    overlayText: String, sticker: String, aspect: String,
    resolution: String, fps: Int, viewpoint: Viewpoint,
    musicUri: Uri?, musicVolume: Float,
    onDone: (File?, String) -> Unit
) {
    try {
        val outDir = File(context.getExternalFilesDir(null), "Movies/360Studio")
            .apply { mkdirs() }
        val outFile = File(outDir, "export-${System.currentTimeMillis()}.mp4")

        val bounds = (listOf(trim.start) + splits.filter { it > trim.start && it < trim.endInclusive }
            + listOf(trim.endInclusive)).sorted()
        val segments = bounds.zipWithNext().filter { it.second > it.first }

        val videoEffects = buildList {
            if (speed != 1f) add(SpeedChangeEffect(speed))
            if (brightness != 0f) add(Brightness(brightness))
            if (contrast != 0f) add(Contrast(contrast))
            if (saturation != 0f) {
                add(HslAdjustment.Builder().adjustSaturation(saturation).build())
            }
            if (temperature != 0f) {
                val warm = temperature * 0.15f
                add(RgbMatrix { _, _ ->
                    floatArrayOf(
                        1f + warm, 0f, 0f, 0f,
                        0f, 1f, 0f, 0f,
                        0f, 0f, 1f - warm, 0f,
                        0f, 0f, 0f, 1f
                    )
                })
            }
            if (grayscale) add(RgbFilter.createGrayscaleFilter())
            // Reframe crop from viewpoint: yaw shifts the visible window,
            // pitch shifts vertically, fov narrows the crop.
            if (viewpoint.yaw != 0f || viewpoint.pitch != 0f || viewpoint.fov < 140f) {
                val halfW = (viewpoint.fov / 360f).coerceIn(0.1f, 1f)
                val centerX = (viewpoint.yaw / 180f).coerceIn(-1f + halfW, 1f - halfW)
                val halfH = (viewpoint.fov / 180f).coerceIn(0.1f, 1f)
                val centerY = (-viewpoint.pitch / 90f).coerceIn(-1f + halfH, 1f - halfH)
                add(Crop(centerX - halfW, centerX + halfW, centerY - halfH, centerY + halfH))
            }
            val text = listOf(sticker, overlayText).filter { it.isNotBlank() }.joinToString(" ")
            if (text.isNotBlank()) {
                add(OverlayEffect(ImmutableList.of(BitmapOverlay.createStaticBitmapOverlay(textBitmap(text)))))
            }
            val (w, h) = outputSize(aspect, resolution)
            if (w > 0 && h > 0) {
                add(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT))
            }
        }

        val editedSegments = segments.map { (from, to) ->
            val clipping = ExoMediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs((from * durationMs).toLong().coerceAtLeast(0))
                .setEndPositionMs((to * durationMs).toLong())
                .build()
            val mediaItem = ExoMediaItem.Builder()
                .setUri(uri).setClippingConfiguration(clipping).build()
            EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(emptyList(), videoEffects))
                .setFrameRate(fps)
                .build()
        }
        // Media3 1.4.1: EditedMediaItemSequence has no Builder; use the
        // (List<EditedMediaItem>, isLooping) constructor directly.
        val sequences = mutableListOf(EditedMediaItemSequence(editedSegments))
        if (musicUri != null) {
            val musicItem = EditedMediaItem.Builder(ExoMediaItem.fromUri(musicUri))
                .setRemoveVideo(true)
                .build()
            sequences += EditedMediaItemSequence(listOf(musicItem), true)
        }
        val composition = Composition.Builder(sequences).build()
        Transformer.Builder(context)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(c: Composition, result: ExportResult) {
                    onDone(outFile, "Gata!")
                }
                override fun onError(c: Composition, result: ExportResult, e: ExportException) {
                    onDone(null, "Exportul a eșuat: ${e.message}")
                }
            })
            .build()
            .start(composition, outFile.absolutePath)
    } catch (e: Exception) {
        onDone(null, "Exportul nu a pornit: ${e.message}")
    }
}

private fun outputSize(aspect: String, resolution: String): Pair<Int, Int> {
    val short = when (resolution) { "720p" -> 720; "4K" -> 2160; else -> 1080 }
    return when (aspect) {
        "16:9" -> (short * 16 / 9) to short
        "9:16" -> short to (short * 16 / 9)
        "1:1" -> short to short
        "4:5" -> (short * 4 / 5) to short
        else -> 0 to 0
    }
}

private fun textBitmap(text: String): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 64f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
    }
    val width = (paint.measureText(text) + 32).toInt().coerceAtLeast(64)
    val bitmap = Bitmap.createBitmap(width, 96, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawText(text, 16f, 68f, paint)
    return bitmap
}
