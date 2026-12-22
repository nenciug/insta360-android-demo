package ro.gabriel.studio360

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.graphics.Bitmap
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.Alignment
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
import androidx.core.content.ContextCompat
import com.arashivision.sdk.media.api.work.WorkWrapper
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.RgbFilter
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Bg = Color(0xFF0B0E14)
private val CardBg = Color(0xFF161C28)
private val Accent = Color(0xFFFFC400)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    background = Bg,
                    surface = CardBg,
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
                    StudioApp()
                }
            }
        }
    }
}

private enum class Tab(val label: String) {
    HOME("Acasă"), ALBUM("Album"), CAMERA("Cameră"), EDITOR("Editor"), ME("Eu")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudioApp() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(Tab.HOME) }
    var media by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var selected by remember { mutableStateOf<MediaItem?>(null) }
    var workSelected by remember { mutableStateOf<WorkWrapper?>(null) }
    var granted by remember { mutableStateOf(hasMediaPermission(context)) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        granted = result.values.any { it } || hasMediaPermission(context)
    }

    LaunchedEffect(granted) {
        if (granted) {
            media = withContext(Dispatchers.IO) { MediaRepo.load(context) }
        }
    }

    Scaffold(
        containerColor = Bg,
        topBar = {
            TopAppBar(
                title = { Text("360 Studio", fontWeight = FontWeight.Bold) },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = Bg,
                    titleContentColor = Color.White
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CardBg) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Text(tabIcon(t), fontSize = 18.sp) },
                        label = { Text(t.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
          val work = workSelected
          if (work != null) {
            BackHandler { workSelected = null }
            WorkEditorScreen(work = work, onBack = { workSelected = null })
          } else {
            when (tab) {
                Tab.HOME -> HomeScreen(
                    media = media,
                    granted = granted,
                    onAskPermission = { launcher.launch(mediaPermissions()) },
                    onOpenAlbum = { tab = Tab.ALBUM },
                    onOpenCamera = { tab = Tab.CAMERA },
                    onPick = { selected = it; tab = Tab.EDITOR }
                )
                Tab.ALBUM -> AlbumScreen(
                    media = media,
                    granted = granted,
                    onAskPermission = { launcher.launch(mediaPermissions()) },
                    onPick = { selected = it; tab = Tab.EDITOR },
                    onOpenWork = { workSelected = it }
                )
                Tab.CAMERA -> CameraScreen(onOpenWork = { workSelected = it })
                Tab.EDITOR -> StudioEditorScreen(item = selected, media = media) { selected = it }
                Tab.ME -> MeScreen(mediaCount = media.size)
            }
          }
        }
    }
}

private fun tabIcon(tab: Tab): String = when (tab) {
    Tab.HOME -> "⌂"
    Tab.ALBUM -> "▦"
    Tab.CAMERA -> "◎"
    Tab.EDITOR -> "✂"
    Tab.ME -> "☺"
}

private fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

private fun hasMediaPermission(context: Context): Boolean =
    mediaPermissions().any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

@Composable
private fun HomeScreen(
    media: List<MediaItem>,
    granted: Boolean,
    onAskPermission: () -> Unit,
    onOpenAlbum: () -> Unit,
    onOpenCamera: () -> Unit,
    onPick: (MediaItem) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Salut! 👋", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            "Totul rămâne pe telefonul tău: fără cont, fără servere, fără verificări. " +
                "Conectează camera X5, descarcă materialele și editează-le local.",
            color = Color(0xFFB8C0D0)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onOpenCamera, modifier = Modifier.weight(1f)) {
                Text("Conectează camera")
            }
            OutlinedButton(onClick = onOpenAlbum, modifier = Modifier.weight(1f)) {
                Text("Deschide albumul")
            }
        }
        if (!granted) {
            InfoCard(
                "Acces la galerie",
                "Ca să-ți arăt clipurile și pozele, am nevoie de permisiunea de citire a galeriei. " +
                    "Nu trimit nimic nicăieri."
            )
            Button(onClick = onAskPermission) { Text("Permite accesul la galerie") }
        } else {
            Text(
                "Materiale găsite: ${media.size} " +
                    "(${media.count { it.isVideo }} video, ${media.count { !it.isVideo }} foto)",
                color = Color(0xFFB8C0D0)
            )
            Text("Recente", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            media.take(6).forEach { item ->
                MediaRow(item) { onPick(item) }
            }
            if (media.isEmpty()) {
                InfoCard(
                    "Nimic încă",
                    "Nu am găsit materiale în galerie. Filmează cu X5, descarcă-le pe telefon " +
                        "și vor apărea aici."
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlbumScreen(
    media: List<MediaItem>,
    granted: Boolean,
    onAskPermission: () -> Unit,
    onPick: (MediaItem) -> Unit,
    onOpenWork: (WorkWrapper) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf("Telefon") }
    var filter by remember { mutableStateOf("Toate") }
    LaunchedEffect(Unit) { CameraController.loadLocalWorks(context, scope) }
    val shown = when (filter) {
        "Video" -> media.filter { it.isVideo }
        "Foto" -> media.filter { !it.isVideo }
        "360" -> media.filter { it.looks360 }
        else -> media
    }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Telefon", "Descărcate de pe cameră").forEach { src ->
                FilterChip(
                    selected = source == src,
                    onClick = {
                        source = src
                        if (src != "Telefon") CameraController.loadLocalWorks(context, scope)
                    },
                    label = { Text(src) }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (source != "Telefon") {
            when {
                CameraController.localLoading && CameraController.localWorks.isEmpty() ->
                    InfoCard("Se încarcă", "Citesc materialele descărcate de pe cameră…")
                CameraController.localWorks.isEmpty() ->
                    InfoCard(
                        "Nimic descărcat încă",
                        "Conectează camera, deschide Galeria camerei și descarcă materiale. " +
                            "Apar aici, cu miniaturi, gata de editat 360."
                    )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(CameraController.localWorks, key = { it.getIdenticalKey() }) { work ->
                        WorkCell(
                            work = work,
                            selected = false,
                            onOpen = { onOpenWork(work) },
                            onToggleSelect = { onOpenWork(work) },
                            onDownload = { onOpenWork(work) }
                        )
                    }
                }
            }
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Toate", "Video", "Foto", "360").forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f) }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (!granted) {
            InfoCard("Galeria e blocată", "Permite accesul la galerie ca să vezi materialele.")
            Spacer(Modifier.height(10.dp))
            Button(onClick = onAskPermission) { Text("Permite accesul") }
        } else if (shown.isEmpty()) {
            InfoCard("Gol", "Nu există materiale pentru filtrul „$filter”.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.id.toString() + it.isVideo }) { item ->
                    MediaThumbCell(item) { onPick(item) }
                }
            }
        }
    }
}

@Composable
private fun MediaThumbCell(item: MediaItem, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(item.id, item.isVideo) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id, item.isVideo) {
        thumb = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(item.uri, Size(384, 384), null)
            }.getOrNull()
        }
    }
    Column(
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(CardBg)
            .clickable { onClick() }
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f)) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (item.isVideo) "▶" else "▦", color = Color(0xFF8A94A8), fontSize = 26.sp)
                }
            }
            if (item.isVideo) {
                Box(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("▶ ${formatDuration(item.durationMs)}",
                        color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (item.looks360) {
                Box(
                    modifier = Modifier.align(Alignment.BottomStart).padding(5.dp)
                        .clip(RoundedCornerShape(6.dp)).background(Accent)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("360°", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(
            item.name, fontSize = 11.sp, maxLines = 2,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun MediaRow(item: MediaItem, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(item.id, item.isVideo) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id, item.isVideo) {
        thumb = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(item.uri, Size(192, 192), null)
            }.getOrNull()
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(), contentDescription = null,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(if (item.isVideo) "▶" else "▦", color = Accent, fontSize = 20.sp)
                }
            }
            Spacer(Modifier.padding(horizontal = 6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, maxLines = 1, fontWeight = FontWeight.Medium)
                Text(
                    if (item.isVideo) "Video • ${formatDuration(item.durationMs)}" else "Foto",
                    color = Color(0xFFB8C0D0),
                    fontSize = 13.sp
                )
            }
            Text("Editează ›", color = Accent)
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBg),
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
private fun VideoPlayer(item: MediaItem, speed: Float) {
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
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply { this.player = player } },
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
    )
}

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
private fun EditorScreen(
    item: MediaItem?,
    media: List<MediaItem>,
    onPick: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var speed by remember { mutableFloatStateOf(1f) }
    var grayscale by remember { mutableStateOf(false) }
    var overlayText by remember { mutableStateOf("") }
    var trim by remember(item?.id) { mutableStateOf(0f..1f) }
    var reframe by remember { mutableStateOf("16:9") }
    var musicName by remember { mutableStateOf("") }
    val musicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) musicName = uri.lastPathSegment ?: "piesă audio" }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Editor", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (item == null) {
            InfoCard(
                "Alege un clip",
                "Deschide Albumul și atinge un material, sau alege unul de mai jos."
            )
            media.filter { it.isVideo }.take(8).forEach { m ->
                MediaRow(m) { onPick(m) }
            }
            return@Column
        }
        Text(item.name, color = Color(0xFFB8C0D0))
        if (item.isVideo) {
            VideoPlayer(item, speed)
        } else {
            InfoCard("Foto", "Previzualizarea foto și exportul sunt pentru clipuri video.")
        }

        Text("Tăiere (început – sfârșit)", fontWeight = FontWeight.SemiBold)
        RangeSlider(
            value = trim,
            onValueChange = { trim = it },
            valueRange = 0f..1f
        )
        Text(
            "De la ${formatDuration((trim.start * item.durationMs).toLong())} " +
                "la ${formatDuration((trim.endInclusive * item.durationMs).toLong())}",
            color = Color(0xFFB8C0D0)
        )

        Text("Viteză: ${"%.2f".format(speed)}x", fontWeight = FontWeight.SemiBold)
        Slider(
            value = speed,
            onValueChange = { speed = it },
            valueRange = 0.25f..3f,
            steps = 10
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !grayscale,
                onClick = { grayscale = false },
                label = { Text("Culori normale") }
            )
            FilterChip(
                selected = grayscale,
                onClick = { grayscale = true },
                label = { Text("Alb-negru") }
            )
        }

        OutlinedTextField(
            value = overlayText,
            onValueChange = { overlayText = it },
            label = { Text("Text pe clip (opțional, doar ca notă de export)") },
            modifier = Modifier.fillMaxWidth()
        )


        Text("Reframe 360 și format", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("16:9", "9:16", "1:1", "360°").forEach { fmt ->
                FilterChip(
                    selected = reframe == fmt,
                    onClick = { reframe = fmt },
                    label = { Text(fmt) }
                )
            }
        }
        Text(
            "Format ales: $reframe. Reframe-ul 360 complet (unghi, câmp vizual, urmărire) " +
                "cere SDK-ul oficial; exportul local păstrează imaginea întreagă.",
            color = Color(0xFF8A94A8), fontSize = 13.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { status = "Împărțirea clipului: exportul taie la intervalul ales mai sus; pentru două părți, exportă fiecare interval separat." },
                modifier = Modifier.weight(1f)
            ) { Text("Împarte clipul") }
            OutlinedButton(
                onClick = { musicLauncher.launch(arrayOf("audio/*")) },
                modifier = Modifier.weight(1f)
            ) { Text("Adaugă muzică") }
        }
        if (musicName.isNotEmpty()) {
            InfoCard(
                "Muzică aleasă",
                "$musicName\nMixarea piesei peste clip vine cu motorul de editare complet; " +
                    "exportul actual păstrează sunetul original."
            )
        }

        Button(
            enabled = item.isVideo,
            onClick = {
                status = "Export în curs…"
                exportClip(
                    context = context,
                    item = item,
                    trimStartMs = (trim.start * item.durationMs).toLong(),
                    trimEndMs = (trim.endInclusive * item.durationMs).toLong(),
                    speed = speed,
                    grayscale = grayscale
                ) { msg -> scope.launch { status = msg } }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Exportă clipul") }

        if (status.isNotEmpty()) {
            InfoCard("Stare export", status)
        }
        Text(
            "Exportul se face pe telefon, în Movies/360Studio. " +
                "Textul de mai sus e păstrat ca notă; suprapunerea textului pe imagine vine într-o versiune următoare.",
            color = Color(0xFF8A94A8),
            fontSize = 13.sp
        )
    }
}

@UnstableApi
private fun exportClip(
    context: Context,
    item: MediaItem,
    trimStartMs: Long,
    trimEndMs: Long,
    speed: Float,
    grayscale: Boolean,
    onDone: (String) -> Unit
) {
    try {
        val outDir = File(
            context.getExternalFilesDir(null),
            "Movies/360Studio"
        ).apply { mkdirs() }
        val outFile = File(outDir, "export-${System.currentTimeMillis()}.mp4")

        val clipping = ExoMediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(trimStartMs.coerceAtLeast(0))
            .apply { if (trimEndMs > trimStartMs) setEndPositionMs(trimEndMs) }
            .build()
        val mediaItem = ExoMediaItem.Builder()
            .setUri(item.uri)
            .setClippingConfiguration(clipping)
            .build()

        val videoEffects = buildList {
            if (speed != 1f) add(SpeedChangeEffect(speed))
            if (grayscale) add(RgbFilter.createGrayscaleFilter())
        }
        val edited = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()
        val composition = Composition.Builder(
            EditedMediaItemSequence(listOf(edited))
        ).build()

        val transformer = Transformer.Builder(context)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(
                    composition: Composition,
                    exportResult: ExportResult
                ) {
                    onDone("Gata! Clip salvat la: ${outFile.absolutePath}")
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    onDone("Exportul a eșuat: ${exportException.message}")
                }
            })
            .build()
        transformer.start(composition, outFile.absolutePath)
    } catch (e: Exception) {
        onDone("Exportul nu a pornit: ${e.message}")
    }
}

@Composable
private fun CameraScreen(onOpenWork: (WorkWrapper) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var log by remember { mutableStateOf("Nicio comandă trimisă încă.") }
    var showAdvanced by remember { mutableStateOf(false) }
    var sdkAppId by remember { mutableStateOf("") }
    var sdkSecretKey by remember { mutableStateOf("") }
    val wifiResults = remember { mutableStateListOf<String>() }
    val bleResults = remember { mutableStateListOf<String>() }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    fun run(label: String, block: suspend () -> String) {
        log = "⏳ $label…"
        CameraController.confirm("⏳ $label…")
        scope.launch {
            val result = block()
            val failed = result.startsWith("Eroare") || result.contains("\"state\":\"error\"")
            log = if (failed) "✗ $label a eșuat:\n$result"
                  else "✓ $label — executat.\n$result"
            CameraController.confirm(
                if (failed) "✗ $label a eșuat" else "✓ $label — executat",
                ok = !failed
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        // Preview + shutter stay fixed (not scrolling) so 360 drag works.
        LivePreviewWithControls(
            onOpenGallery = { CameraController.loadWorks(scope) },
            onOpenWork = onOpenWork
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            permLauncher.launch(cameraPermissions())
                            CameraController.scan(context, scope)
                        },
                        enabled = !CameraController.busy,
                        modifier = Modifier.weight(1f)
                    ) { Text(if (CameraController.connected) "Caută din nou" else "Caută camera") }
                    if (CameraController.connected) {
                        OutlinedButton(
                            onClick = { CameraController.disconnect(context) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Deconectează") }
                    } else {
                        OutlinedButton(
                            onClick = {
                                permLauncher.launch(cameraPermissions())
                                CameraController.connectDirectWifi(context, scope)
                            },
                            enabled = !CameraController.busy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Conectare Wi-Fi direct") }
                    }
                }
            }
            item { InfoCard("Stare conexiune", CameraController.status) }
            items(CameraController.scanned, key = { it.address }) { bleDevice ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        CameraController.connect(context, scope, bleDevice)
                    },
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(bleDevice.name ?: "Cameră 360", fontWeight = FontWeight.Bold)
                        Text("Apasă ca să te conectezi (Bluetooth → Wi-Fi → preview)",
                            color = Color(0xFF8A94A8), fontSize = 13.sp)
                    }
                }
            }
            item {
                CameraMediaSection(
                    onOpenWork = onOpenWork,
                    onDownloaded = { msg -> log = msg }
                )
            }
            item {
                InfoCard(
                    "Cum te conectezi",
                    "1. Pornește camera X5, lângă telefon.\n" +
                        "2. Apasă „Caută camera” și permite Bluetooth/locația.\n" +
                        "3. Apasă pe camera găsită; aprobă conectarea Wi-Fi când Android o cere.\n" +
                        "Preview-ul 360, butoanele Foto/Video, declanșatorul și galeria apar aici. " +
                        "Totul e local, fără cont, fără servere."
                )
            }
            item {
                OutlinedButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showAdvanced) "Ascunde opțiunile avansate"
                         else "Opțiuni avansate (protocol deschis, scanări, SDK)")
                }
            }
            if (showAdvanced) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { run("Conexiune verificată") { OscClient.info() } },
                                modifier = Modifier.weight(1f)
                            ) { Text("Verifică conexiunea") }
                            OutlinedButton(
                                onClick = { run("Listă fișiere primită") { OscClient.listFiles() } },
                                modifier = Modifier.weight(1f)
                            ) { Text("Fișiere pe cameră") }
                        }
                        Text("Caută dispozitive în jur", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    permLauncher.launch(cameraPermissions())
                                    wifiResults.clear()
                                    wifiResults += scanWifi(context)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Scanează Wi-Fi") }
                            OutlinedButton(
                                onClick = {
                                    permLauncher.launch(cameraPermissions())
                                    bleResults.clear()
                                    scanBle(context) { name ->
                                        if (name !in bleResults) bleResults += name
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Scanează Bluetooth") }
                        }
                        if (wifiResults.isNotEmpty()) {
                            InfoCard("Rețele Wi-Fi găsite", wifiResults.joinToString("\n"))
                        }
                        if (bleResults.isNotEmpty()) {
                            InfoCard("Dispozitive Bluetooth găsite", bleResults.joinToString("\n"))
                        }
                        Text("SDK oficial cameră", fontWeight = FontWeight.SemiBold)
                        InfoCard(
                            "Control complet prin SDK",
                            "Preview-ul, captura, galeria și editarea folosesc deja SDK-ul oficial, " +
                                "local pe telefon. Datele de dezvoltator de mai jos sunt opționale " +
                                "și rămân doar pe dispozitiv."
                        )
                        OutlinedTextField(
                            value = sdkAppId, onValueChange = { sdkAppId = it },
                            label = { Text("appId dezvoltator (opțional)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = sdkSecretKey, onValueChange = { sdkSecretKey = it },
                            label = { Text("secretKey dezvoltator (opțional)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (sdkAppId.isNotBlank() && sdkSecretKey.isNotBlank()) {
                                    SdkBridge.saveDeveloperKeys(context, sdkAppId, sdkSecretKey)
                                }
                                log = SdkBridge.init(context)
                                CameraController.confirm(log)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Inițializează SDK-ul oficial") }
                        InfoCard("Răspuns cameră", log)
                    }
                }
            }
        }
    }
}

private fun cameraPermissions(): Array<String> {
    val list = mutableListOf<String>()
    if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.NEARBY_WIFI_DEVICES
    if (Build.VERSION.SDK_INT >= 31) {
        list += Manifest.permission.BLUETOOTH_SCAN
        list += Manifest.permission.BLUETOOTH_CONNECT
        list += Manifest.permission.BLUETOOTH_ADVERTISE
    }
    list += Manifest.permission.ACCESS_FINE_LOCATION
    list += Manifest.permission.ACCESS_COARSE_LOCATION
    if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
    return list.toTypedArray()
}

private fun scanWifi(context: Context): List<String> {
    return try {
        val wifi = context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        wifi.startScan()
        @Suppress("DEPRECATION")
        val results = wifi.scanResults.orEmpty()
        if (results.isEmpty()) {
            listOf("Nicio rețea văzută încă. Apasă din nou peste câteva secunde.")
        } else {
            results.map { r ->
                val ssid = if (Build.VERSION.SDK_INT >= 33) {
                    r.wifiSsid?.toString()?.trim('"') ?: "(fără nume)"
                } else {
                    @Suppress("DEPRECATION") r.SSID ?: "(fără nume)"
                }
                "$ssid  (${r.level} dBm)"
            }.distinct()
        }
    } catch (e: SecurityException) {
        listOf("Permisiune lipsă pentru scanarea Wi-Fi.")
    } catch (e: Exception) {
        listOf("Scanarea Wi-Fi a eșuat: ${e.message}")
    }
}

private fun scanBle(context: Context, onFound: (String) -> Unit) {
    try {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val scanner = manager.adapter?.bluetoothLeScanner ?: run {
            onFound("Bluetooth oprit sau indisponibil.")
            return
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = try {
                    result.device.name
                } catch (e: SecurityException) {
                    null
                }
                onFound(name ?: result.device.address ?: "dispozitiv necunoscut")
            }
        }
        scanner.startScan(callback)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            try {
                scanner.stopScan(callback)
            } catch (e: SecurityException) {
                // Permission revoked mid-scan; nothing to clean up.
            }
        }, 8000)
    } catch (e: SecurityException) {
        onFound("Permisiune lipsă pentru scanarea Bluetooth.")
    } catch (e: Exception) {
        onFound("Scanarea Bluetooth a eșuat: ${e.message}")
    }
}

@Composable
private fun MeScreen(mediaCount: Int) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Eu", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        InfoCard(
            "Confidențialitate",
            "Aplicația funcționează 100% local, pe telefonul tău.\n" +
                "• Fără cont și fără autentificare\n" +
                "• Fără servere externe\n" +
                "• Fără verificări de număr de serie\n" +
                "• Fără telemetrie sau urmărire\n" +
                "Singura conexiune de rețea e cea directă, locală, către camera ta."
        )
        InfoCard(
            "Materialele tale",
            "În galerie sunt $mediaCount materiale vizibile pentru aplicație. " +
                "Exporturile se salvează local, în Movies/360Studio."
        )
        InfoCard(
            "Despre",
            "360 Studio, versiunea 1.0. Aplicație independentă, cu design și texte proprii, " +
                "făcută pentru editare locală a materialelor de pe camera ta."
        )
    }
}
