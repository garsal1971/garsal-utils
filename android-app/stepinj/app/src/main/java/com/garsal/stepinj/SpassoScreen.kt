package com.garsal.stepinj

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

/**
 * 🚶 A spasso (v1.12.0): si tocca sulla mappa da dove partire e il telefono dice di
 * camminare per le strade vere, scegliendo a caso a ogni incrocio.
 *
 * [conMock] è il varco della scheda 📍: chiede i permessi, controlla che StepInj sia
 * l'app delle posizioni fittizie, e solo allora esegue.
 */
@Composable
internal fun RiquadroSpasso(avviso: String, doveSono: () -> Punto?, conMock: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val attivo by MockStato.attivo.collectAsState()
    val aSpasso by MockStato.aSpasso.collectAsState()
    val camminaAttiva by CamminataStato.attiva.collectAsState()

    var partenza by remember { mutableStateOf(MockGps.leggiPartenza(ctx)) }
    var minuti by remember { mutableStateOf(MockGps.leggiMinutiSpasso(ctx).toString()) }
    var kmh by remember { mutableStateOf(PassiRepository.kmhCamminata(ctx)) }
    var mappa by remember { mutableStateOf(false) }

    var pannello by remember { mutableStateOf(MockGps.leggiPannello(ctx) && Pannello.permesso(ctx)) }
    val pausa by MockStato.pausa.collectAsState()

    // Il permesso si concede in una pagina di Android: si guarda com'è andata al ritorno.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        pannello = MockGps.leggiPannello(ctx) && Pannello.permesso(ctx)
        MockStato.pannello.value = pannello
    }

    fun avvia() {
        val p = partenza ?: return
        conMock { MockGpsService.avviaSpasso(ctx, p, MockGps.leggiMinutiSpasso(ctx)) }
    }

    Riquadro("🚶 A SPASSO") {
        Text(
            "Scegli sulla mappa da dove partire: il telefono camminerà lungo le strade, " +
                "girando a caso a ogni incrocio.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            partenza?.let { "Partenza: ${it.testo()}" } ?: "Nessuna partenza scelta.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = minuti,
            onValueChange = {
                minuti = it.filter { c -> c.isDigit() }.take(3)
                minuti.toIntOrNull()?.takeIf { m -> m > 0 }?.let { m -> MockGps.salvaMinutiSpasso(ctx, m) }
            },
            label = { Text("Durata (minuti)") },
            singleLine = true,
            enabled = !attivo,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        // ⚠️ È la STESSA velocità della camminata 👣 di ⚡, non una sua: due cursori
        // darebbero passi e strada che non tornano fra loro.
        Text(
            "Velocità: ${"%.1f".format(kmh)} km/h, la stessa della camminata 👣",
            style = MaterialTheme.typography.bodyMedium,
        )
        Slider(
            value = kmh,
            onValueChange = { kmh = Math.round(it * 10) / 10f },
            onValueChangeFinished = { PassiRepository.salvaKmhCamminata(ctx, kmh) },
            valueRange = PassiRepository.KMH_MIN..PassiRepository.KMH_MAX,
            steps = 79,
            // La camminata la velocità la legge alla partenza: cambiarla adesso la
            // cambierebbe solo alla posizione.
            enabled = !camminaAttiva,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "🧭 Comandi sopra le altre app",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = pannello,
                onCheckedChange = { su ->
                    MockGps.salvaPannello(ctx, su)
                    if (su && !Pannello.permesso(ctx)) {
                        Pannello.chiediPermesso(ctx)
                    } else {
                        pannello = su
                        MockStato.pannello.value = su
                    }
                },
            )
        }
        Text(
            "N, S, E, O valgono per il prossimo incrocio, ↩ gira subito. Si trascina col dito. " +
                "⏸ e ■ valgono anche per la camminata 👣.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (aSpasso) {
            OutlinedButton(
                onClick = { MockStato.pausa.value = !pausa },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (pausa) "▶ Riprendi" else "⏸ Pausa") }
        }
        Button(onClick = { mappa = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (aSpasso) "🗺 Guarda sulla mappa" else "🗺 Scegli sulla mappa")
        }
        if (aSpasso) {
            OutlinedButton(
                onClick = { MockGpsService.ferma(ctx) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("■ Ferma") }
        } else {
            OutlinedButton(
                enabled = !attivo && partenza != null,
                onClick = { avvia() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("▶ Vai a spasso") }
        }
        Text(
            "I passi non li scrive questa: se li vuoi, accendi anche la camminata 👣 nella scheda ⚡.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    if (mappa) FinestraMappa(
        partenza = partenza,
        centro = remember { MockStato.posizione.value ?: partenza ?: doveSono() ?: MockGps.leggiPunti(ctx).firstOrNull() },
        avviso = avviso,
        scegli = { partenza = it; MockGps.salvaPartenza(ctx, it) },
        avvia = { avvia() },
        chiudi = { mappa = false },
    )
}

/**
 * La mappa a schermo intero.
 *
 * ⚠️ In una finestra sua e non dentro la scheda: la scheda scorre, e trascinare la
 * mappa col dito farebbe scorrere la pagina.
 */
@Composable
private fun FinestraMappa(
    partenza: Punto?,
    centro: Punto?,
    avviso: String,
    scegli: (Punto) -> Unit,
    avvia: () -> Unit,
    chiudi: () -> Unit,
) {
    val ctx = LocalContext.current
    val attivo by MockStato.attivo.collectAsState()
    val aSpasso by MockStato.aSpasso.collectAsState()
    val posizione by MockStato.posizione.collectAsState()
    val traccia by MockStato.traccia.collectAsState()

    // A mock acceso la partenza non si tocca: si starebbe scegliendo quella di un
    // altro giro guardando questo.
    val vista = remember { VistaMappa(ctx, centro) { if (!MockStato.attivo.value) scegli(it) } }

    Dialog(onDismissRequest = chiudi, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                AndroidView(
                    factory = { vista.mappa },
                    update = { vista.disegna(partenza, posizione, traccia) },
                    onRelease = { vista.chiudi() },
                    modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
                )
                Column(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        when {
                            avviso.isNotEmpty() -> avviso
                            partenza == null -> "Tocca la mappa dove vuoi partire."
                            else -> "Partenza scelta. Tocca altrove per spostarla."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (aSpasso) {
                            Button(onClick = { MockGpsService.ferma(ctx) }) { Text("■ Ferma") }
                            OutlinedButton(
                                enabled = posizione != null,
                                onClick = { posizione?.let { vista.vaiA(it) } },
                            ) { Text("📍 Dov'è ora") }
                        } else {
                            Button(enabled = !attivo && partenza != null, onClick = avvia) { Text("▶ Avvia") }
                        }
                        OutlinedButton(onClick = chiudi) { Text("Chiudi") }
                    }
                }
            }
        }
    }
}

/** La mappa di osmdroid con quel che ci si disegna sopra. */
private class VistaMappa(ctx: Context, centro: Punto?, tocco: (Punto) -> Unit) {

    val mappa: MapView
    private val strada: Polyline
    private val segnoPartenza: Marker
    private val segnoOra: Marker

    init {
        // ⚠️ Prima di creare la MapView: i server di OpenStreetMap rifiutano chi non
        // dice chi è, e la mappa resterebbe grigia senza nessun errore.
        Configuration.getInstance().apply {
            userAgentValue = ctx.packageName
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
        }
        mappa = MapView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.ALWAYS)
            // I nomi delle vie seguono la densità dello schermo, o sono illeggibili.
            isTilesScaledToDpi = true
            minZoomLevel = 4.0
            // Senza niente da cui partire si mostra l'Italia.
            controller.setZoom(if (centro == null) 6.0 else 17.0)
            controller.setCenter(centro?.geo() ?: GeoPoint(42.5, 12.5))
        }
        strada = Polyline(mappa).apply {
            outlinePaint.color = 0xFF0081C8.toInt()
            outlinePaint.strokeWidth = 5 * ctx.resources.displayMetrics.density
            infoWindow = null
        }
        segnoPartenza = segno(org.osmdroid.library.R.drawable.marker_default, Marker.ANCHOR_BOTTOM)
        segnoOra = segno(org.osmdroid.library.R.drawable.person, Marker.ANCHOR_BOTTOM)
        mappa.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                tocco(Punto(p.latitude, p.longitude))
                return true
            }
            override fun longPressHelper(p: GeoPoint) = false
        }))
        // La licenza di OpenStreetMap chiede che la fonte si legga sulla mappa.
        mappa.overlays.add(CopyrightOverlay(ctx))
        mappa.onResume()
    }

    private fun segno(icona: Int, ancora: Float) = Marker(mappa).apply {
        icon = androidx.core.content.ContextCompat.getDrawable(mappa.context, icona)
        setAnchor(Marker.ANCHOR_CENTER, ancora)
        // Il tocco deve arrivare alla mappa, non aprire un fumetto.
        setInfoWindow(null)
        setOnMarkerClickListener { _, _ -> false }
    }

    fun disegna(partenza: Punto?, ora: Punto?, traccia: List<Punto>) {
        mappa.overlays.removeAll(listOf(strada, segnoPartenza, segnoOra))
        if (traccia.size > 1) {
            strada.setPoints(traccia.map { it.geo() })
            mappa.overlays.add(strada)
        }
        if (partenza != null) { segnoPartenza.position = partenza.geo(); mappa.overlays.add(segnoPartenza) }
        if (ora != null) { segnoOra.position = ora.geo(); mappa.overlays.add(segnoOra) }
        mappa.invalidate()
    }

    fun vaiA(p: Punto) = mappa.controller.animateTo(p.geo())

    fun chiudi() { mappa.onPause(); mappa.onDetach() }

    private fun Punto.geo() = GeoPoint(lat, lon)
}
