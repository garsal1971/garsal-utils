package com.garsal.stepinj

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

/**
 * Le strade percorribili a piedi attorno a un punto: un grafo di nodi collegati.
 * Kotlin puro, senza niente di Android: è la parte che si prova con i test.
 */
class RetePedonale(val nodi: List<Punto>, val vicini: List<IntArray>) {

    /** Un punto su un tratto di strada: fra [da] e [a], a [metri] da [da]. */
    data class SulTratto(val da: Int, val a: Int, val metri: Double, val distanza: Double)

    /**
     * Il punto di strada più vicino a [p].
     *
     * ⚠️ Si guardano solo i pezzi di rete lunghi almeno [MINIMO_METRI]: in
     * OpenStreetMap ci sono vialetti staccati da tutto, e partire da uno di quelli
     * vorrebbe dire andare avanti e indietro su venti metri fino alla fine.
     */
    fun aggancia(p: Punto): SulTratto? {
        val pezzo = IntArray(nodi.size) { -1 }
        val metri = mutableListOf<Double>()
        for (s in nodi.indices) {
            if (pezzo[s] >= 0) continue
            val id = metri.size
            var somma = 0.0
            val coda = ArrayDeque<Int>()
            coda.add(s); pezzo[s] = id
            while (coda.isNotEmpty()) {
                val n = coda.removeFirst()
                for (v in vicini[n]) {
                    if (n < v) somma += MockGps.distanza(nodi[n], nodi[v])
                    if (pezzo[v] < 0) { pezzo[v] = id; coda.add(v) }
                }
            }
            metri.add(somma)
        }

        val cos = Math.cos(Math.toRadians(p.lat))
        var migliore: SulTratto? = null
        for (i in nodi.indices) {
            if (metri[pezzo[i]] < MINIMO_METRI) continue
            for (j in vicini[i]) {
                if (j < i) continue
                val a = nodi[i]
                val b = nodi[j]
                // Su poche centinaia di metri il piano basta: si proietta il punto.
                val bx = (b.lon - a.lon) * cos
                val by = b.lat - a.lat
                val px = (p.lon - a.lon) * cos
                val py = p.lat - a.lat
                val q = bx * bx + by * by
                val t = if (q == 0.0) 0.0 else ((px * bx + py * by) / q).coerceIn(0.0, 1.0)
                val d = MockGps.distanza(p, fra(a, b, t))
                if (migliore == null || d < migliore.distanza) {
                    migliore = SulTratto(i, j, t * MockGps.distanza(a, b), d)
                }
            }
        }
        return migliore
    }

    companion object {
        const val MINIMO_METRI = 300.0

        fun fra(a: Punto, b: Punto, t: Double) =
            Punto(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }
}

/**
 * 🚶 Chi cammina: avanza lungo la rete e a ogni incrocio sceglie A CASO.
 *
 * ⚠️ Non torna mai sui suoi passi se c'è un'altra strada: solo in fondo a un vicolo
 * cieco (o al bordo della zona scaricata, che per la rete è la stessa cosa).
 */
class Passeggiata(
    private val rete: RetePedonale,
    partenza: RetePedonale.SulTratto,
    private val caso: Random = Random.Default,
) {
    private var da: Int
    private var a: Int
    private var fatti: Double
    private var lungo: Double

    init {
        val intero = MockGps.distanza(rete.nodi[partenza.da], rete.nodi[partenza.a])
        if (caso.nextBoolean()) {
            da = partenza.da; a = partenza.a; fatti = partenza.metri
        } else {
            da = partenza.a; a = partenza.da; fatti = (intero - partenza.metri).coerceAtLeast(0.0)
        }
        lungo = tratto()
    }

    // Due nodi possono avere le stesse coordinate: un tratto lungo zero non
    // consumerebbe metri, e un giro di quelli non finirebbe mai.
    private fun tratto() = MockGps.distanza(rete.nodi[da], rete.nodi[a]).coerceAtLeast(0.05)

    fun posizione(): Punto =
        RetePedonale.fra(rete.nodi[da], rete.nodi[a], (fatti / lungo).coerceIn(0.0, 1.0))

    /** Dove si sta guardando, in gradi da nord. */
    fun direzione(): Float {
        val p = rete.nodi[da]
        val q = rete.nodi[a]
        val x = (q.lon - p.lon) * Math.cos(Math.toRadians(p.lat))
        return ((Math.toDegrees(Math.atan2(x, q.lat - p.lat)) + 360.0) % 360.0).toFloat()
    }

    fun avanza(metri: Double): Punto {
        var restano = metri
        while (restano >= lungo - fatti) {
            restano -= lungo - fatti
            val scelte = rete.vicini[a].filter { it != da }
            val prossimo = if (scelte.isEmpty()) da else scelte[caso.nextInt(scelte.size)]
            da = a
            a = prossimo
            fatti = 0.0
            lungo = tratto()
        }
        fatti += restano
        return posizione()
    }
}

/** Le strade di OpenStreetMap, chieste ai server Overpass. */
object StradeOsm {

    const val RAGGIO_METRI = 1500

    // Due, perché il primo quando è carico risponde 429 o 504: si passa all'altro.
    private val SERVER = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
    )

    /** ⚠️ Le autostrade e le superstrade (`motorway`, `trunk`) non ci sono, di proposito. */
    private val A_PIEDI = setOf(
        "primary", "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link",
        "unclassified", "residential", "living_street", "service", "pedestrian", "footway",
        "path", "track", "steps", "road",
    )

    fun domanda(p: Punto): String =
        "[out:json][timeout:25];" +
            "way(around:$RAGGIO_METRI,${p.chiave()})[\"highway\"~\"^(${(A_PIEDI + "cycleway").joinToString("|")})$\"];" +
            "out geom qt;"

    /** Scarica la rete attorno a [p]. Solleva un'eccezione con una frase da mostrare. */
    suspend fun scarica(p: Punto): RetePedonale = withContext(Dispatchers.IO) {
        var ultimo = "nessuna risposta"
        for (s in SERVER) {
            currentCoroutineContext().ensureActive()
            val esito = runCatching { leggi(chiedi(s, domanda(p)), p) }
            currentCoroutineContext().ensureActive()
            esito.onSuccess { return@withContext it }
            ultimo = esito.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName } ?: ultimo
        }
        throw IllegalStateException("Non riesco a scaricare le strade: $ultimo")
    }

    private fun chiedi(server: String, domanda: String): String {
        val c = URL(server).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10_000
            c.readTimeout = 40_000
            c.doOutput = true
            // Overpass rifiuta chi non dice chi è.
            c.setRequestProperty("User-Agent", "StepInj")
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(("data=" + URLEncoder.encode(domanda, "UTF-8")).toByteArray()) }
            check(c.responseCode == 200) { "il server ha risposto ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Dalla risposta di Overpass (`out geom`) al grafo. */
    fun leggi(testo: String, centro: Punto): RetePedonale {
        val radice = JSONObject(testo)
        // ⚠️ Un errore di Overpass arriva con un 200 e la spiegazione in `remark`: a
        // non guardarlo si prenderebbe per buona una rete a metà.
        val nota = radice.optString("remark")
        check("error" !in nota) { "il server delle strade non ce l'ha fatta" }

        val indice = HashMap<Long, Int>()
        val nodi = ArrayList<Punto>()
        val vicini = ArrayList<MutableSet<Int>>()
        fun nodo(id: Long, p: Punto): Int = indice.getOrPut(id) {
            nodi.add(p); vicini.add(LinkedHashSet()); nodi.size - 1
        }

        val vie = radice.getJSONArray("elements")
        for (i in 0 until vie.length()) {
            val via = vie.getJSONObject(i)
            if (via.optString("type") != "way") continue
            if (!aPiedi(via.optJSONObject("tags") ?: continue)) continue
            val ids = via.optJSONArray("nodes") ?: continue
            val geo = via.optJSONArray("geometry") ?: continue
            var prima = -1
            var primaVicino = false
            for (k in 0 until minOf(ids.length(), geo.length())) {
                val g = geo.optJSONObject(k)
                if (g == null) { prima = -1; continue }
                val p = Punto(g.getDouble("lat"), g.getDouble("lon"))
                val vicino = MockGps.distanza(centro, p) <= RAGGIO_METRI
                val n = nodo(ids.getLong(k), p)
                // Una via che entra nella zona può proseguire per chilometri: fuori si taglia.
                if (prima >= 0 && prima != n && (vicino || primaVicino)) {
                    vicini[prima].add(n)
                    vicini[n].add(prima)
                }
                prima = n
                primaVicino = vicino
            }
        }
        return RetePedonale(nodi, vicini.map { it.toIntArray() })
    }

    /** Ci si può andare a piedi? Il divieto generale cede a un permesso esplicito per i pedoni. */
    private fun aPiedi(tag: JSONObject): Boolean {
        val piedi = tag.optString("foot")
        if (tag.optString("area") == "yes") return false
        if (piedi in setOf("yes", "designated", "permissive")) return true
        if (piedi in setOf("no", "private", "use_sidepath")) return false
        if (tag.optString("access") in setOf("no", "private")) return false
        return tag.optString("highway") in A_PIEDI
    }
}
