package ro.gabriel.studio360.ui

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.gabriel.studio360.data.LocalMedia
import ro.gabriel.studio360.data.MediaRepo
import ro.gabriel.studio360.data.formatDuration
import ro.gabriel.studio360.data.formatSize

private enum class Tab(val label: String) { HOME("Acasă"), ALBUM("Album"), CAMERA("Cameră"), EDITOR("Editor"), ME("Eu") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Studio360App() {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var media by remember { mutableStateOf<List<LocalMedia>>(emptyList()) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var editorItem by remember { mutableStateOf<LocalMedia?>(null) }
    val context = LocalContext.current

    val mediaPerms = remember {
        if (Build.VERSION.SDK_INT >= 33)
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { reloadTick++ }

    LaunchedEffect(reloadTick) {
        media = withContext(Dispatchers.IO) { MediaRepo.load(context) }
        if (media.isEmpty()) permLauncher.launch(mediaPerms)
    }

    Scaffold(
        containerColor = Bg,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                                .background(Accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Filled.Videocam, null, tint = Accent, modifier = Modifier.size(20.dp)) }
                        Text("  360 Studio", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    Icon(
                        Icons.Filled.Refresh, "Reîncarcă",
                        tint = TextDim,
                        modifier = Modifier.padding(end = 16.dp).clickable { reloadTick++ }
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Surface) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.HOME -> Icons.Filled.Home
                                    Tab.ALBUM -> Icons.Filled.PhotoLibrary
                                    Tab.CAMERA -> Icons.Filled.CameraAlt
                                    Tab.EDITOR -> Icons.Filled.Edit
                                    Tab.ME -> Icons.Filled.Person
                                }, t.label
                            )
                        },
                        label = { Text(t.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                Tab.HOME -> HomeScreen(
                    media = media,
                    onOpenCamera = { tab = Tab.CAMERA },
                    onOpenEditor = { item -> editorItem = item; tab = Tab.EDITOR },
                    onOpenAlbum = { tab = Tab.ALBUM }
                )
                Tab.ALBUM -> AlbumScreen(
                    media = media,
                    onEdit = { item -> editorItem = item; tab = Tab.EDITOR },
                    onRequestPerms = { permLauncher.launch(mediaPerms) }
                )
                Tab.CAMERA -> CameraScreen()
                Tab.EDITOR -> EditorScreen(initial = editorItem, onConsumeInitial = { editorItem = null })
                Tab.ME -> ProfileScreen(mediaCount = media.size)
            }
        }
    }
}

@Composable
private fun HomeScreen(
    media: List<LocalMedia>,
    onOpenCamera: () -> Unit,
    onOpenEditor: (LocalMedia?) -> Unit,
    onOpenAlbum: () -> Unit
) {
    val videos = media.filter { it.isVideo }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Salut, Gabriel", style = MaterialTheme.typography.headlineLarge)
            Text("Camera ta X5, clipurile tale, totul local.", color = TextDim)
        }
        item {
            Card(
                onClick = onOpenCamera,
                colors = CardDefaults.cardColors(containerColor = Accent.copy(alpha = 0.16f)),
                shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CameraAlt, null, tint = Accent, modifier = Modifier.size(40.dp))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Conectează camera X5", style = MaterialTheme.typography.titleLarge)
                        Text("Wi-Fi / Bluetooth local, fără cont și fără cloud", color = TextDim)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("${videos.size}", "clipuri locale", Modifier.weight(1f))
                StatCard("${media.count { it.looks360 }}", "fișiere 360", Modifier.weight(1f))
                StatCard(formatSize(media.sumOf { it.sizeBytes }), "în album", Modifier.weight(1f))
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recente", style = MaterialTheme.typography.titleLarge)
                Text("Vezi albumul", color = Accent, modifier = Modifier.clickable { onOpenAlbum() })
            }
        }
        if (videos.isEmpty()) {
            item {
                Text(
                    "Niciun clip local încă. Descarcă de pe cameră sau dă acces la galerie din tab-ul Album.",
                    color = TextDim
                )
            }
        }
        items(videos.take(8)) { item ->
            MediaRow(item, onClick = { onOpenEditor(item) })
        }
        item {
            Button(onClick = { onOpenEditor(null) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Filled.Edit, null)
                Text("  Proiect nou în editor", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Surface),
        shape = RoundedCornerShape(18.dp), modifier = modifier
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = Accent)
            Text(label, color = TextDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AlbumScreen(
    media: List<LocalMedia>,
    onEdit: (LocalMedia) -> Unit,
    onRequestPerms: () -> Unit
) {
    var filter by remember { mutableStateOf("Toate") }
    var preview by remember { mutableStateOf<LocalMedia?>(null) }
    val shown = when (filter) {
        "Video" -> media.filter { it.isVideo }
        "Foto" -> media.filter { !it.isVideo }
        "360" -> media.filter { it.looks360 }
        else -> media
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Album local", style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Toate", "Video", "Foto", "360").forEach { f ->
                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f) })
            }
        }
        if (shown.isEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Nimic aici încă. Verifică permisiunea de acces la galerie.", color = TextDim)
                Button(onClick = onRequestPerms) { Text("Dă acces la galerie") }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shown) { item ->
                    MediaThumb(item, onClick = { preview = item })
                }
            }
        }
    }

    preview?.let { item ->
        Dialog(onDismissRequest = { preview = null }) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Surface),
                shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (item.isVideo) {
                        val player = rememberPlayer(item.uri)
                        VideoSurface(player)
                    } else {
                        ThumbImage(item, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                    }
                    Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Text(
                        "${if (item.isVideo) formatDuration(item.durationMs) + "  •  " else ""}${formatSize(item.sizeBytes)}",
                        color = TextDim
                    )
                    if (item.isVideo) {
                        Button(
                            onClick = { preview = null; onEdit(item) },
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Filled.Edit, null)
                            Text("  Deschide în editor", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaThumb(item: LocalMedia, onClick: () -> Unit) {
    Box(
        Modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(14.dp))
            .background(Surface2).clickable { onClick() }
    ) {
        ThumbImage(item, Modifier.fillMaxSize())
        if (item.isVideo) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(6.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text(formatDuration(item.durationMs), color = Color.White,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (item.looks360) {
            Text(
                "360",
                color = Color(0xFF04211C), fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Accent)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ThumbImage(item: LocalMedia, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(item.uri, Size(360, 480), null)
                } else {
                    @Suppress("DEPRECATION")
                    if (item.isVideo) MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null
                    ) else MediaStore.Images.Thumbnails.getThumbnail(
                        context.contentResolver, item.id, MediaStore.Images.Thumbnails.MINI_KIND, null
                    )
                }
            }.getOrNull()
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(bmp.asImageBitmap(), item.name, modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(Surface2), contentAlignment = Alignment.Center) {
            Icon(
                if (item.isVideo) Icons.Filled.Videocam else Icons.Filled.PhotoLibrary,
                null, tint = TextDim
            )
        }
    }
}

@Composable
private fun MediaRow(item: LocalMedia, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = Surface),
        shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(74.dp, 56.dp).clip(RoundedCornerShape(12.dp)).background(Surface2)) {
                ThumbImage(item, Modifier.fillMaxSize())
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    "${formatDuration(item.durationMs)}  •  ${formatSize(item.sizeBytes)}" +
                        if (item.looks360) "  •  360" else "",
                    color = TextDim, style = MaterialTheme.typography.bodySmall
                )
            }
            Icon(Icons.Filled.Edit, null, tint = Accent)
        }
    }
}

@Composable
private fun ProfileScreen(mediaCount: Int) {
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Eu", style = MaterialTheme.typography.headlineMedium)
        Card(
            colors = CardDefaults.cardColors(containerColor = Surface),
            shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(18.dp))
                        .background(Accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) { Text("G", style = MaterialTheme.typography.headlineMedium, color = Accent) }
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Gabriel", style = MaterialTheme.typography.titleLarge)
                    Text("Fără cont. Fără cloud. Doar tu și camera ta.", color = TextDim)
                }
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Surface),
            shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, tint = Accent)
                    Text("  Confidențialitate", style = MaterialTheme.typography.titleLarge)
                }
                Bullet("Nicio conexiune la servere externe, niciodată.")
                Bullet("Niciun cont, nicio verificare de număr de serie.")
                Bullet("Nicio telemetrie, niciun analytics, niciun SDK de urmărire.")
                Bullet("Camera se controlează doar local, prin Wi-Fi-ul ei (protocol deschis OSC).")
                Bullet("Editarea și exportul se fac pe telefon (Media3).")
                Bullet("Fișiere locale în album: $mediaCount.")
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Surface),
            shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Despre", style = MaterialTheme.typography.titleLarge)
                Text("360 Studio v1.0 — aplicație independentă, design original.", color = TextDim)
                Text(
                    "Nu este afiliată cu Insta360. Controlul complet al camerei (preview live, " +
                        "stitching) cere SDK-ul oficial Insta360, obținut prin aplicație la ei.",
                    color = TextDim, style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Bullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("•", color = Accent, fontWeight = FontWeight.Bold)
        Text(text)
    }
}
