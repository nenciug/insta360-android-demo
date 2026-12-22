package ro.gabriel.studio360.ui

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import ro.gabriel.studio360.data.LocalMedia
import ro.gabriel.studio360.data.formatDuration
import java.io.File

data class FilterPreset(val name: String, val brightness: Float, val contrast: Float, val saturation: Float)

val FilterPresets = listOf(
    FilterPreset("Original", 0f, 0f, 0f),
    FilterPreset("Vivid", 0.05f, 0.15f, 35f),
    FilterPreset("Cald", 0.08f, 0.05f, 15f),
    FilterPreset("Rece", -0.02f, 0.10f, -10f),
    FilterPreset("Mono", 0f, 0.20f, -100f),
    FilterPreset("Noapte", 0.18f, -0.05f, 10f)
)

@Composable
fun EditorScreen(
    initial: LocalMedia?,
    onConsumeInitial: () -> Unit
) {
    val context = LocalContext.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var durationSec by remember { mutableFloatStateOf(0f) }
    var trim by remember { mutableStateOf(0f..1f) }
    var speed by remember { mutableFloatStateOf(1f) }
    var preset by remember { mutableStateOf(FilterPresets[0]) }
    var overlayText by remember { mutableStateOf("") }
    var musicName by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    if (initial != null && uri != initial.uri) {
        uri = initial.uri
        name = initial.name
        durationSec = (initial.durationMs / 1000f).coerceAtLeast(1f)
        trim = 0f..durationSec
        onConsumeInitial()
    }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            uri = picked
            name = picked.lastPathSegment ?: "video"
            durationSec = probeDurationSec(context, picked)
            trim = 0f..durationSec.coerceAtLeast(1f)
            status = null
        }
    }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) musicName = picked.lastPathSegment ?: "muzică"
    }

    val player = rememberPlayer(uri, speed)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Editor", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Totul se procesează local, pe telefon. Nimic nu pleacă în cloud.",
            color = TextDim, style = MaterialTheme.typography.bodyMedium
        )

        if (uri == null) {
            Card(
                onClick = { pickVideo.launch(arrayOf("video/*")) },
                colors = CardDefaults.cardColors(containerColor = Surface),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(Accent.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Add, null, tint = Accent, modifier = Modifier.size(32.dp)) }
                    Text("Alege un clip", style = MaterialTheme.typography.titleLarge)
                    Text("Din Album sau din fișierele telefonului", color = TextDim)
                }
            }
        } else {
            VideoSurface(player)
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(
                "Durată ${formatDuration((durationSec * 1000).toLong())}  •  " +
                    "Selectat ${formatDuration(((trim.endInclusive - trim.start) * 1000).toLong())}",
                color = TextDim, style = MaterialTheme.typography.bodySmall
            )

            SectionTitle(Icons.Filled.ContentCut, "Taie (trim)")
            RangeSlider(
                value = trim,
                onValueChange = { trim = it },
                valueRange = 0f..durationSec.coerceAtLeast(1f)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration((trim.start * 1000).toLong()), color = TextDim)
                Text(formatDuration((trim.endInclusive * 1000).toLong()), color = TextDim)
            }

            SectionTitle(Icons.Filled.Speed, "Viteză: ${"%.2f".format(speed)}x")
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.25f..3f, steps = 10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 1f, 1.5f, 2f).forEach { s ->
                    FilterChip(selected = speed == s, onClick = { speed = s }, label = { Text("${s}x") })
                }
            }

            SectionTitle(Icons.Filled.Palette, "Filtru")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilterPresets.take(3).forEach { p ->
                    FilterChip(selected = preset == p, onClick = { preset = p }, label = { Text(p.name) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilterPresets.drop(3).forEach { p ->
                    FilterChip(selected = preset == p, onClick = { preset = p }, label = { Text(p.name) })
                }
            }

            SectionTitle(Icons.Filled.TextFields, "Text pe video")
            OutlinedTextField(
                value = overlayText, onValueChange = { overlayText = it },
                placeholder = { Text("Ex: Brașov, iarna 2026") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            SectionTitle(Icons.Filled.MusicNote, "Muzică")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { pickMusic.launch(arrayOf("audio/*")) }) { Text("Alege piesă") }
                Text(musicName ?: "Nicio piesă (se păstrează sunetul original)", color = TextDim)
            }
            if (musicName != null) {
                Text(
                    "Notă: mixarea muzicii în export vine în pasul următor; deocamdată piesa e doar selectată în proiect.",
                    color = Accent2, style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    val src = uri ?: return@Button
                    exporting = true
                    status = "Se exportă local…"
                    exportVideo(
                        context = context,
                        src = src,
                        startMs = (trim.start * 1000).toLong(),
                        endMs = (trim.endInclusive * 1000).toLong(),
                        speed = speed,
                        preset = preset,
                        overlayText = overlayText,
                        onDone = { msg -> exporting = false; status = msg }
                    )
                },
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) {
                if (exporting) CircularProgressIndicator(Modifier.size(20.dp), color = Color(0xFF04211C))
                else Icon(Icons.Filled.Download, null)
                Text(if (exporting) "  Export în curs…" else "  Exportă în galerie", fontWeight = FontWeight.Bold)
            }
            status?.let { Text(it, color = if (it.startsWith("Gata")) Accent else TextDim) }

            Button(onClick = { pickVideo.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Schimbă clipul")
            }
        }
    }
}

@Composable
private fun SectionTitle(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

private fun probeDurationSec(context: Context, uri: Uri): Float {
    val retriever = android.media.MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val ms = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
        (ms / 1000f).coerceAtLeast(1f)
    } catch (e: Exception) {
        1f
    } finally {
        runCatching { retriever.release() }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun exportVideo(
    context: Context,
    src: Uri,
    startMs: Long,
    endMs: Long,
    speed: Float,
    preset: FilterPreset,
    overlayText: String,
    onDone: (String) -> Unit
) {
    val outFile = File(context.cacheDir, "studio360-export-${System.currentTimeMillis()}.mp4")

    val clipping = MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(startMs.coerceAtLeast(0))
        .apply { if (endMs > startMs) setEndPositionMs(endMs) }
        .build()
    val mediaItem = MediaItem.Builder().setUri(src).setClippingConfiguration(clipping).build()

    val videoEffects = mutableListOf<Effect>()
    if (preset.brightness != 0f) videoEffects += Brightness(preset.brightness)
    if (preset.contrast != 0f) videoEffects += Contrast(preset.contrast)
    if (preset.saturation != 0f) {
        videoEffects += HslAdjustment.Builder().adjustSaturation(preset.saturation).build()
    }
    if (overlayText.isNotBlank()) {
        val styled = SpannableString(overlayText).apply {
            setSpan(ForegroundColorSpan(android.graphics.Color.WHITE), 0, length, 0)
            setSpan(RelativeSizeSpan(1.6f), 0, length, 0)
        }
        videoEffects += OverlayEffect(listOf(TextOverlay.createStaticTextOverlay(styled)))
    }

    val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
    if (speed != 1f) {
        audioProcessors += androidx.media3.exoplayer.audio.SonicAudioProcessor().apply { setSpeed(speed) }
        // Video speed change needs a frame-rate effect; Sonic keeps audio in sync
        // for the common slow/fast cases and Transformer re-times the track.
        videoEffects += androidx.media3.effect.SpeedChangeEffect(speed)
    }

    val edited = EditedMediaItem.Builder(mediaItem)
        .setEffects(Effects(audioProcessors, videoEffects))
        .build()
    val composition = Composition.Builder(
        EditedMediaItemSequence.withAudioAndVideoFrom(listOf(edited))
    ).build()

    val transformer = Transformer.Builder(context)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                val saved = saveToGallery(context, outFile)
                onDone(
                    if (saved) "Gata! Clipul exportat e în galerie (Movies/360Studio)."
                    else "Export terminat, dar salvarea în galerie a eșuat. Fișier: ${outFile.absolutePath}"
                )
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                onDone("Export eșuat: ${exportException.message ?: "eroare necunoscută"}")
            }
        })
        .build()
    transformer.start(composition, outFile.absolutePath)
}

private fun saveToGallery(context: Context, file: File): Boolean {
    if (!file.exists() || file.length() == 0L) return false
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "360Studio-${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/360Studio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        } ?: return false
        if (Build.VERSION.SDK_INT >= 29) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        true
    } catch (e: Exception) {
        false
    }
}
