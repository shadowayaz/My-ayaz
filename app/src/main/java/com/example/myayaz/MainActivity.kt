package com.example.myayaz

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.preference.PreferenceManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.util.Locale
import kotlin.math.roundToInt

data class RadyoKanali(val ad: String, val url: String)

val radyoListesi = listOf(
    RadyoKanali("TRT FM", "https://radyotvonline.net"),
    RadyoKanali("TRT Türkü", "https://radyotvonline.net"),
    RadyoKanali("TRT Nağme", "https://radyotvonline.net"),
    RadyoKanali("TRT Haber", "https://radyotvonline.net"),
    RadyoKanali("Alem FM", "https://radyotvonline.net"),
    RadyoKanali("Kral FM", "https://radyotvonline.com")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
        Configuration.getInstance().userAgentValue = packageName
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) { AracAsistaniEkrani() }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun AracAsistaniEkrani() {
    val context = LocalContext.current
    var hedefMetni by remember { mutableStateOf("") }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var locationOverlayRef by remember { mutableStateOf<MyLocationNewOverlay?>(null) }
    var hizKmH by remember { mutableStateOf(0) }
    var rakimMetre by remember { mutableStateOf(0) }
    var yonMetni by remember { mutableStateOf("--") }
    var gpsAktifMi by remember { mutableStateOf(false) }
    var seciliKanalIndeks by remember { mutableStateOf(0) }
    var radyoCaliyorMu by remember { mutableStateOf(false) }
    var radyoYukleniyorMu by remember { mutableStateOf(false) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { radyoCaliyorMu = isPlaying }
                override fun onPlaybackStateChanged(playbackState: Int) { radyoYukleniyorMu = playbackState == Player.STATE_BUFFERING }
            })
        }
    }

    fun kanaliCal(indeks: Int) {
        seciliKanalIndeks = indeks
        exoPlayer.setMediaItem(MediaItem.fromUri(radyoListesi[indeks].url))
        exoPlayer.prepare()
        exoPlayer.play()
    }

    DisposableEffect(Unit) { onDispose { exoPlayer.release() } }

    var konumIzniVerildi by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val izinIsteyici = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { izinler ->
        if (izinler[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            konumIzniVerildi = true
            locationOverlayRef?.enableMyLocation()
            locationOverlayRef?.enableFollowLocation()
        }
    }
    LaunchedEffect(Unit) {
        if (!konumIzniVerildi) izinIsteyici.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    DisposableEffect(konumIzniVerildi) {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                gpsAktifMi = true
                val anlikHiz = (location.speed * 3.6f).roundToInt()
                hizKmH = if (anlikHiz < 2) 0 else anlikHiz
                if (location.hasAltitude()) rakimMetre = location.altitude.roundToInt()
                if (location.hasBearing()) yonMetni = dereceyiYoneCevir(location.bearing)
            }
        }
        if (konumIzniVerildi) {
            try { locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, listener) } catch (_: Exception) { }
        }
        onDispose { locationManager.removeUpdates(listener) }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    controller.setZoom(15.0)
                    controller.setCenter(GeoPoint(39.3578, 33.7239))
                    val locationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(ctx), this)
                    locationOverlay.enableMyLocation()
                    locationOverlay.enableFollowLocation()
                    overlays.add(locationOverlay)
                    mapViewRef = this
                    locationOverlayRef = locationOverlay
                }
            }
        )

        Card(
            modifier = Modifier.fillMaxWidth().padding(12.dp).align(Alignment.TopCenter),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
        ) {
            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = hedefMetni, onValueChange = { hedefMetni = it },
                    placeholder = { Text("Gidilecek yer veya adres...") }, singleLine = true, modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = {
                    if (hedefMetni.isNotBlank()) {
                        val uri = Uri.parse("google.navigation:q=" + Uri.encode(hedefMetni))
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://openstreetmap.org" + Uri.encode(hedefMetni))))
                        }
                    } else Toast.makeText(context, "Lütfen bir hedef yazın", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.Navigation, contentDescription = "Git")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Git")
                }
            }
        }

        Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF12161F).copy(alpha = 0.92f))) {
                    Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = String.format(Locale.getDefault(), "%d", hizKmH), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = if (hizKmH > 110) Color(0xFFFF5252) else Color(0xFF4CAF50))
                            Text(text = "km/s", fontSize = 11.sp, color = Color.LightGray)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        HorizontalDivider(modifier = Modifier.height(44.dp).width(1.dp), color = Color.Gray.copy(alpha = 0.4f))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(text = "Rakım: $rakimMetre m", fontSize = 12.sp, color = Color.White)
                            Text(text = "Yön: $yonMetni", fontSize = 12.sp, color = Color.White)
                            Text(text = if (gpsAktifMi) "GPS Aktif" else "Uydu Aranıyor", fontSize = 11.sp, color = Color(0xFF81C784))
                        }
                    }
                }
                FloatingActionButton(onClick = {
                    locationOverlayRef?.myLocation?.let { mapViewRef?.controller?.animateTo(it); mapViewRef?.controller?.setZoom(16.5) }
                        ?: Toast.makeText(context, "GPS konumu bekleniyor...", Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Default.MyLocation, contentDescription = "Konumum") }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF1A202C).copy(alpha = 0.95f))) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Radio, contentDescription = "Radyo", tint = Color(0xFF4FC3F7), modifier = Modifier.size(26.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(text = radyoListesi[seciliKanalIndeks].ad, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(text = if (radyoYukleniyorMu) "Bağlanıyor..." else if (radyoCaliyorMu) "Canlı Yayın Çalıyor" else "Duraklatıldı", fontSize = 12.sp, color = Color.LightGray)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { kanaliCal(if (seciliKanalIndeks - 1 < 0) radyoListesi.size - 1 else seciliKanalIndeks - 1) }) { Icon(Icons.Default.SkipPrevious, contentDescription = "Önceki", tint = Color.White) }
                        FilledIconButton(onClick = { if (radyoCaliyorMu) exoPlayer.pause() else if (exoPlayer.mediaItemCount == 0) kanaliCal(seciliKanalIndeks) else exoPlayer.play() }) {
                            Icon(imageVector = if (radyoCaliyorMu) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Oynat")
                        }
                        IconButton(onClick = { kanaliCal((seciliKanalIndeks + 1) % radyoListesi.size) }) { Icon(Icons.Default.SkipNext, contentDescription = "Sonraki", tint = Color.White) }
                    }
                }
            }
        }
    }
}

fun dereceyiYoneCevir(derece: Float): String {
    val yonler = arrayOf("Kuzey", "Kuzeydoğu", "Doğu", "Güneydoğu", "Güney", "Güneybatı", "Batı", "Kuzeybatı")
    return yonler[((derece + 22.5f) / 45.0f).toInt() % 8]
}
