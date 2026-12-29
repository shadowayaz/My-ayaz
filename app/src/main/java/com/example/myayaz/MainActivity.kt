package com.example.myayaz

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

data class RadyoKanali(val ad: String, val tur: String, val url: String)

private fun linkKur(protokol: String, alanAdi: String, yol: String): String = "$protokol://$alanAdi/$yol"

val radyoListesi = listOf(
    RadyoKanali("TRT FM", "Pop / Türkçe Müzik", linkKur("https", "trt.radyotvonline.net", "trtfm")),
    RadyoKanali("TRT Türkü", "Türk Halk Müziği", linkKur("https", "trt.radyotvonline.net", "trtturku")),
    RadyoKanali("TRT Nağme", "Türk Sanat Müziği", linkKur("https", "trt.radyotvonline.net", "trtnagme")),
    RadyoKanali("TRT Radyo 1", "Haber / Kültür", linkKur("https", "trt.radyotvonline.net", "trtradyo1")),
    RadyoKanali("Alem FM", "Türkçe Pop", linkKur("https", "https://radyotvonline.com", "turkmedya/alemfm.stream/playlist.m3u8")),
    RadyoKanali("PowerTürk", "Türkçe Pop", linkKur("http", "https://listenpowerapp.com", "powerturk/mpeg/128/home")),
    RadyoKanali("Power Pop", "Yabancı Hit", linkKur("https", "https://powerapp.com.tr", "powerpop/abr/playlist.m3u8")),
    RadyoKanali("Show Radyo", "Türkçe Pop", linkKur("https", "moondigitaledge.radyotvonline.net", "show/playlist.m3u8")),
    RadyoKanali("Slow Türk", "Slow / Romantik", linkKur("https", "radyo.duhnet.tv", "slowturk")),
    RadyoKanali("Radyo Turkuvaz", "Arabesk / Fantezi", linkKur("https", "trkvz-radyolar.ercdn.net", "radyoturkuvaz/playlist.m3u8"))
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
        Configuration.getInstance().userAgentValue = packageName
        setContent {
            var geceModu by remember { mutableStateOf(true) }
            MaterialTheme(colorScheme = if (geceModu) darkColorScheme() else lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AracAsistaniEkrani(geceModu = geceModu, onTemaDegistir = { geceModu = !geceModu })
                }
            }
        }
    }
}
@SuppressLint("MissingPermission")
@Composable
fun AracAsistaniEkrani(geceModu: Boolean, onTemaDegistir: () -> Unit) {
    val context = LocalContext.current
    var hedefMetni by remember { mutableStateOf("") }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var locationOverlayRef by remember { mutableStateOf<MyLocationNewOverlay?>(null) }

    var hizKmH by remember { mutableStateOf(0) }
    var rakimMetre by remember { mutableStateOf(0) }
    var yonMetni by remember { mutableStateOf("--") }
    var gpsAktifMi by remember { mutableStateOf(false) }

    var sicaklikMetni by remember { mutableStateOf("--°C") }
    var havaDurumuMetni by remember { mutableStateOf("Yükleniyor...") }
    var havaKodu by remember { mutableStateOf(0) }
    var havaGuncellendiMi by remember { mutableStateOf(false) }

    var toplamMesafeMetre by remember { mutableStateOf(0.0) }
    var gecenSaniye by remember { mutableStateOf(0L) }
    var sonKonum by remember { mutableStateOf<Location?>(null) }

    var seciliKanalIndeks by remember { mutableStateOf(0) }
    var radyoCaliyorMu by remember { mutableStateOf(false) }
    var radyoYukleniyorMu by remember { mutableStateOf(false) }
    var sesSeviyesi by remember { mutableStateOf(0.85f) }
    var kanalListesiAcikMi by remember { mutableStateOf(false) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            setWakeMode(C.WAKE_MODE_NETWORK)
            volume = 0.85f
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

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            gecenSaniye++
        }
    }

    LaunchedEffect(sonKonum?.latitude?.toInt(), havaGuncellendiMi) {
        val enlem = sonKonum?.latitude ?: 39.3578
        val boylam = sonKonum?.longitude ?: 33.7239
        if (!havaGuncellendiMi || sonKonum != null) {
            try {
                val sonuc = withContext(Dispatchers.IO) {
                    val apiUrl = linkKur("https", "https://open-meteo.com", "v1/forecast?latitude=$enlem&longitude=$boylam&current_weather=true")
                    val yanit = URL(apiUrl).readText()
                    val json = JSONObject(yanit).getJSONObject("current_weather")
                    Pair(json.getDouble("temperature").roundToInt(), json.getInt("weathercode"))
                }
                sicaklikMetni = "${sonuc.first}°C"
                havaKodu = sonuc.second
                havaDurumuMetni = havaKodunuMetneCevir(sonuc.second)
                if (sonKonum != null) havaGuncellendiMi = true
            } catch (_: Exception) {
                if (sicaklikMetni == "--°C") havaDurumuMetni = "Bağlantı Yok"
            }
        }
    }

    LaunchedEffect(geceModu, mapViewRef) {
        mapViewRef?.let { harita ->
            if (geceModu) {
                val koyuMatris = ColorMatrix(
                    floatArrayOf(
                        -0.85f, 0f, 0f, 0f, 240f,
                        0f, -0.85f, 0f, 0f, 240f,
                        0f, 0f, -0.80f, 0f, 245f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                harita.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(koyuMatris))
            } else {
                harita.overlayManager.tilesOverlay.setColorFilter(null)
            }
            harita.invalidate()
        }
    }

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
                sonKonum?.let { onceki ->
                    val mesafe = onceki.distanceTo(location).toDouble()
                    if (mesafe in 2.0..150.0 && anlikHiz >= 2) toplamMesafeMetre += mesafe
                }
                sonKonum = location
            }
        }
        if (konumIzniVerildi) {
            try { locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, listener) } catch (_: Exception) { }
        }
        onDispose { locationManager.removeUpdates(listener) }
    }

    val sureMetni = String.format(Locale.getDefault(), "%02d:%02d", gecenSaniye / 3600, (gecenSaniye % 3600) / 60)
    val mesafeKmMetni = String.format(Locale.getDefault(), "%.1f km", toplamMesafeMetre / 1000.0)
    val kartRengi = if (geceModu) Color(0xFF12161F).copy(alpha = 0.93f) else Color.White.copy(alpha = 0.94f)
    val yaziRengi = if (geceModu) Color.White else Color(0xFF1A202C)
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
            colors = CardDefaults.cardColors(containerColor = kartRengi)
        ) {
            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = hedefMetni, onValueChange = { hedefMetni = it },
                    placeholder = { Text("Gidilecek yer veya adres...") }, singleLine = true, modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(onClick = onTemaDegistir) {
                    Icon(
                        imageVector = if (geceModu) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Tema",
                        tint = if (geceModu) Color(0xFFFFD54F) else Color(0xFF3949AB)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Button(onClick = {
                    if (hedefMetni.isNotBlank()) {
                        val uri = Uri.parse("google.navigation:q=" + Uri.encode(hedefMetni))
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) {
                            val osmUrl = linkKur("https", "www.openstreetmap.org", "search?query=" + Uri.encode(hedefMetni))
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(osmUrl)))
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = kartRengi)) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when {
                                    havaKodu in 71..86 -> Icons.Default.AcUnit
                                    havaKodu in 51..67 || havaKodu >= 95 -> Icons.Default.WaterDrop
                                    havaKodu in 1..48 -> Icons.Default.Cloud
                                    else -> Icons.Default.WbSunny
                                },
                                contentDescription = "Hava",
                                tint = when {
                                    havaKodu in 71..86 -> Color(0xFF81D4FA)
                                    havaKodu in 51..67 || havaKodu >= 95 -> Color(0xFF4FC3F7)
                                    havaKodu in 1..48 -> Color(0xFFB0BEC5)
                                    else -> Color(0xFFFFCA28)
                                },
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = sicaklikMetni, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = yaziRengi)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = havaDurumuMetni, fontSize = 13.sp, color = Color.Gray)
                        }
                    }

                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = kartRengi)) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(text = String.format(Locale.getDefault(), "%d", hizKmH), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = if (hizKmH > 110) Color(0xFFFF5252) else Color(0xFF4CAF50))
                                Text(text = "km/s", fontSize = 11.sp, color = Color.Gray)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            HorizontalDivider(modifier = Modifier.height(54.dp).width(1.dp), color = Color.Gray.copy(alpha = 0.4f))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(text = "Mesafe: $mesafeKmMetni  |  Süre: $sureMetni", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = yaziRengi)
                                Text(text = "Rakım: $rakimMetre m  |  Yön: $yonMetni", fontSize = 12.sp, color = yaziRengi)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(text = if (gpsAktifMi) "GPS Aktif" else "Uydu Aranıyor...", fontSize = 11.sp, color = if (gpsAktifMi) Color(0xFF4CAF50) else Color(0xFFFF9800))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    TextButton(onClick = { toplamMesafeMetre = 0.0; gecenSaniye = 0L }, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(32.dp)) {
                                        Text("Sayacı Sıfırla", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                FloatingActionButton(onClick = {
                    locationOverlayRef?.myLocation?.let { mapViewRef?.controller?.animateTo(it); mapViewRef?.controller?.setZoom(16.5) }
                        ?: Toast.makeText(context, "GPS konumu bekleniyor...", Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Default.MyLocation, contentDescription = "Konumum") }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = kartRengi)) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).clickable { kanalListesiAcikMi = true }
                        ) {
                            Icon(Icons.Default.QueueMusic, contentDescription = "Kanal Listesi", tint = Color(0xFF29B6F6), modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(text = radyoListesi[seciliKanalIndeks].ad + " ▾", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = yaziRengi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(text = if (radyoYukleniyorMu) "Bağlanıyor..." else if (radyoCaliyorMu) "Canlı Yayın Çalıyor (Liste için dokun)" else "Duraklatıldı (Liste için dokun)", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { kanaliCal(if (seciliKanalIndeks - 1 < 0) radyoListesi.size - 1 else seciliKanalIndeks - 1) }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Önceki", tint = yaziRengi)
                            }
                            FilledIconButton(onClick = {
                                if (radyoCaliyorMu) exoPlayer.pause()
                                else if (exoPlayer.mediaItemCount == 0) kanaliCal(seciliKanalIndeks) else exoPlayer.play()
                            }) {
                                Icon(imageVector = if (radyoCaliyorMu) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Oynat")
                            }
                            IconButton(onClick = { kanaliCal((seciliKanalIndeks + 1) % radyoListesi.size) }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Sonraki", tint = yaziRengi)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    }
                    Icon(Icons.Default.VolumeDown, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(20.dp))
                    Slider(value = sesSeviyesi, onValueChange = { sesSeviyesi = it; exoPlayer.volume = it }, modifier = Modifier.weight(1f).height(28.dp).padding(horizontal = 8.dp))
                    Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    if (kanalListesiAcikMi) {
        AlertDialog(
            onDismissRequest = { kanalListesiAcikMi = false },
            title = { Text("Radyo Kanalı Seçin", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(radyoListesi) { indeks, kanal ->
                        val seciliMi = indeks == seciliKanalIndeks
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    kanaliCal(indeks)
                                    kanalListesiAcikMi = false
                                }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(text = kanal.ad, fontWeight = if (seciliMi) FontWeight.Bold else FontWeight.Normal, fontSize = 16.sp, color = if (seciliMi) Color(0xFF29B6F6) else Color.Unspecified)
                                Text(text = kanal.tur, fontSize = 12.sp, color = Color.Gray)
                            }
                            if (seciliMi) Icon(Icons.Default.VolumeUp, contentDescription = "Çalıyor", tint = Color(0xFF29B6F6))
                        }
                        HorizontalDivider(color = Color.Gray.copy(alpha = 0.2f))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { kanalListesiAcikMi = false }) { Text("Kapat") }
            }
        )
    }
}


fun dereceyiYoneCevir(derece: Float): String {
    val yonler = arrayOf("Kuzey", "Kuzeydoğu", "Doğu", "Güneydoğu", "Güney", "Güneybatı", "Batı", "Kuzeybatı")
    return yonler[((derece + 22.5f) / 45.0f).toInt() % 8]
}

fun havaKodunuMetneCevir(kod: Int): String = when (kod) {
    0 -> "Açık / Güneşli"
    1, 2, 3 -> "Parçalı Bulutlu"
    45, 48 -> "Sisli"
    51, 53, 55 -> "Çiseleyen Yağmur"
    61, 63, 65, 80, 81, 82 -> "Yağmurlu"
    71, 73, 75, 77, 85, 86 -> "Kar Yağışlı"
    95, 96, 99 -> "Fırtına / Gök Gürültülü"
    else -> "Bulutlu"
}
