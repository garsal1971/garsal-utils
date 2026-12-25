package com.garsal.stepinj

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.GridLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * 🧭 Il pannellino che galleggia sopra le altre app durante 🚶 A spasso (v1.13.0).
 *
 * È una finestra di sistema (`TYPE_APPLICATION_OVERLAY`) del servizio, non
 * un'Activity: serve proprio mentre si guarda un'altra app. ⚠️ View classiche e non
 * Compose, che fuori da un'Activity pretende un ciclo di vita costruito a mano.
 *
 * I comandi non toccano la passeggiata: scrivono in [MockStato], e il giro del
 * servizio li legge al secondo dopo. Si usa solo dal thread principale.
 */
class Pannello(private val ctx: Context, private val ferma: () -> Unit) {

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val densita = ctx.resources.displayMetrics.density
    // ⚠️ Segue l'ingrandimento dei caratteri ma con un tetto: sul telefono è molto
    // alto, e tre caselle per lato coprirebbero la mappa che si sta guardando.
    private val scala = ctx.resources.configuration.fontScale.coerceIn(1f, 1.25f)
    private val lato = (48 * scala * densita).toInt()

    private val direzioni = HashMap<Direzione, TextView>()
    private val pausa = casella("⏸", "Pausa") { MockStato.pausa.value = !MockStato.pausa.value }
    private var ridotto = false

    internal val griglia = GridLayout(ctx).apply {
        columnCount = 3
        val bordo = (6 * densita).toInt()
        setPadding(bordo, bordo, bordo, bordo)
        background = GradientDrawable().apply {
            cornerRadius = 20 * densita
            setColor(0xE6FFFFFF.toInt())
            setStroke((1.5f * densita).toInt(), 0xFF0081C8.toInt())
        }
        addView(casella("–", "Riduci") { riduci(true) })
        addView(direzione(Direzione.NORD, "N", "Nord"))
        addView(pausa)
        addView(direzione(Direzione.OVEST, "O", "Ovest"))
        addView(casella("↩", "Torna indietro") { MockStato.dietrofront.value = true })
        addView(direzione(Direzione.EST, "E", "Est"))
        addView(View(ctx).apply { layoutParams = misura() })
        addView(direzione(Direzione.SUD, "S", "Sud"))
        addView(casella("■", "Ferma", rosso = true) { ferma() })
    }

    /** Ridotto, resta solo questa. */
    internal val bolla = casella("🚶", "Apri i comandi") { riduci(false) }

    private val posto = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        // Non prende il fuoco: la tastiera e i tocchi fuori restano all'app sotto.
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        val (px, py) = MockGps.leggiPostoPannello(ctx)
        x = px
        y = py
    }

    private var mostrata: View? = null

    fun mostra() {
        if (mostrata != null) return
        val v = if (ridotto) bolla else griglia
        // Il permesso si può revocare in qualunque momento: senza, niente pannello,
        // ma la passeggiata va avanti.
        if (runCatching { wm.addView(v, posto) }.isSuccess) mostrata = v
        aggiorna()
    }

    fun nascondi() {
        mostrata?.let { v -> runCatching { wm.removeView(v) } }
        mostrata = null
    }

    /** Accende le caselle secondo [MockStato]. */
    fun aggiorna() {
        for ((d, v) in direzioni) colora(v, MockStato.guida.value == d)
        val fermo = MockStato.pausa.value
        pausa.text = if (fermo) "▶" else "⏸"
        pausa.contentDescription = if (fermo) "Riprendi" else "Pausa"
        colora(pausa, fermo)
    }

    private fun riduci(si: Boolean) {
        nascondi()
        ridotto = si
        mostra()
    }

    private fun direzione(d: Direzione, sigla: String, nome: String): TextView =
        casella(sigla, nome) {
            // Ripremuta, si annulla.
            MockStato.guida.value = if (MockStato.guida.value == d) null else d
        }.also { direzioni[d] = it }

    private fun misura() = GridLayout.LayoutParams().apply {
        width = lato
        height = lato
        // Senza, la griglia allinea le scritte invece delle caselle.
        setGravity(Gravity.TOP or Gravity.START)
        val m = (3 * densita).toInt()
        setMargins(m, m, m, m)
    }

    private fun casella(testo: String, descrizione: String, rosso: Boolean = false, azione: () -> Unit) =
        TextView(ctx).apply {
            text = testo
            contentDescription = descrizione
            gravity = Gravity.CENTER
            // In pixel e non in sp: l'ingrandimento è già in [scala], col suo tetto.
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 22 * scala * densita)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            includeFontPadding = false
            layoutParams = misura()
            minimumWidth = lato
            minimumHeight = lato
            colora(this, false)
            if (rosso) setTextColor(0xFFC62828.toInt())
            setOnClickListener { azione() }
            trascinabile(this)
        }

    private fun colora(v: TextView, acceso: Boolean) {
        v.background = GradientDrawable().apply {
            cornerRadius = 14 * densita
            setColor(if (acceso) 0xFF0081C8.toInt() else 0xFFE8EEF3.toInt())
        }
        v.setTextColor(if (acceso) Color.WHITE else 0xFF1F2937.toInt())
    }

    /** Si trascina da qualunque casella: un tocco fermo la preme, uno che si sposta la muove. */
    @SuppressLint("ClickableViewAccessibility")
    private fun trascinabile(v: View) {
        val soglia = ViewConfiguration.get(ctx).scaledTouchSlop
        var x0 = 0f
        var y0 = 0f
        var px = 0
        var py = 0
        var mosso = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = e.rawX; y0 = e.rawY; px = posto.x; py = posto.y; mosso = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - x0) > soglia || abs(e.rawY - y0) > soglia) mosso = true
                    val intera = mostrata
                    if (mosso && intera != null) {
                        val schermo = ctx.resources.displayMetrics
                        posto.x = (px + (e.rawX - x0).toInt())
                            .coerceIn(0, (schermo.widthPixels - intera.width).coerceAtLeast(0))
                        posto.y = (py + (e.rawY - y0).toInt())
                            .coerceIn(0, (schermo.heightPixels - intera.height).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(intera, posto) }
                    }
                }
                MotionEvent.ACTION_UP ->
                    if (mosso) MockGps.salvaPostoPannello(ctx, posto.x, posto.y) else v.performClick()
            }
            true
        }
    }

    companion object {
        fun permesso(ctx: Context) = Settings.canDrawOverlays(ctx)

        fun chiediPermesso(ctx: Context): Boolean = runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    }
}
