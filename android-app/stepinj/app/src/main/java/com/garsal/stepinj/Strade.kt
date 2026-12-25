package com.garsal.stepinj

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.random.Random

/**
 * Le strade percorribili a piedi attorno a un punto: un grafo di nodi collegati.
 * Kotlin puro, senza niente di Android: è la parte che si prova con i test.
 */
class RetePedonale(val nodi: List<Punto>, val vicini: List<IntArray>) {

    /** Un punto su un tratto di strada: fra [da] e [a], a [metri] da [da]. */
    data class SulTratto(val da: Int, val a: Int, val metri: Double, val distanza: Double)

    /**
     * Quanto un nodo è in fondo a un vicolo cieco: `Int.MAX_VALUE` se non ci sta,
     * altrimenti il turno in cui è caduto togliendo via via i nodi con una strada
     * sola. Più il numero è alto, più è vicino all'uscita.
     */
    val uscita: IntArray = IntArray(nodi.size) { Int.MAX_VALUE }.also { u ->
        val grado = IntArray(nodi.size) { vicini[it].size }
        val coda = ArrayDeque<Int>()
        for (n in nodi.indices) if (grado[n] <= 1) coda.add(n)
        var turno = 0
        while (coda.isNotEmpty()) {
            val n = coda.removeFirst()
            u[n] = turno++
            for (v in vicini[n]) if (u[v] == Int.MAX_VALUE && --grado[v] == 1) coda.add(v)
        }
    }

    /** Il tratto [n]–[v] porta solo a un vicolo cieco? */
    fun cieco(n: Int, v: Int) = uscita[n] != Int.MAX_VALUE || uscita[v] != Int.MAX_VALUE

    /**
     * La via più breve da [inizio] al primo nodo che va bene a [meta], senza
     * cominciare da [mai]. Torna i nodi da attraversare, `null` se non ce n'è.
     */
    fun viaVerso(inizio: Int, mai: Int, meta: (Int) -> Boolean): List<Int>? {
        val costo = HashMap<Int, Double>()
        val prima = HashMap<Int, Int>()
        val coda = java.util.PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        costo[inizio] = 0.0
        coda.add(0.0 to inizio)
        while (coda.isNotEmpty()) {
            val (c, n) = coda.remove()
            if (c > costo.getValue(n)) continue
            if (n != inizio && meta(n)) {
                val via = ArrayList<Int>()
                var k = n
                while (k != inizio) { via.add(k); k = prima.getValue(k) }
                return via.asReversed()
            }
            for (v in vicini[n]) {
                if (n == inizio && v == mai) continue
                val nuovo = c + MockGps.distanza(nodi[n], nodi[v])
                if (nuovo < (costo[v] ?: Double.MAX_VALUE)) {
                    costo[v] = nuovo
                    prima[v] = n
                    coda.add(nuovo to v)
                }
            }
        }
        return null
    }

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
 * 🚶 Chi cammina: a ogni incrocio sceglie A CASO fra le strade **mai fatte**.
 *
 * Finite quelle lì attorno, va alla strada nuova più vicina per la via più breve
 * (v1.12.1). I vicoli ciechi vengono per ultimi: obbligano a rifare la stessa strada.
 * Il bordo della zona scaricata, per la rete, è un vicolo cieco.
 *
 * ⚠️ Non fa mai dietrofront se c'è un'altra strada, nemmeno quando sarebbe la via più
 * breve: si gira solo dove non c'è altro.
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
    /** I tratti già fatti, nei due versi lo stesso. */
    private val fatte = HashSet<Long>()
    /** I nodi da attraversare per arrivare alla prossima strada nuova. */
    private val via = ArrayDeque<Int>()

    /**
     * Dove andare al prossimo incrocio; eseguita, torna `null`.
     * Una curva non è un incrocio: lì non c'è niente da scegliere e l'ordine aspetta.
     */
    var guida: Direzione? = null

    init {
        val intero = MockGps.distanza(rete.nodi[partenza.da], rete.nodi[partenza.a])
        val versoA = rete.uscita[partenza.a].compareTo(rete.uscita[partenza.da])
        // Partendo da un vicolo cieco si va verso l'uscita, altrimenti a caso.
        if (if (versoA == 0) caso.nextBoolean() else versoA > 0) {
            da = partenza.da; a = partenza.a; fatti = partenza.metri
        } else {
            da = partenza.a; a = partenza.da; fatti = (intero - partenza.metri).coerceAtLeast(0.0)
        }
        lungo = tratto()
        fatte.add(chiave(da, a))
    }

    private fun chiave(x: Int, y: Int) = minOf(x, y).toLong() shl 32 or maxOf(x, y).toLong()

    private fun nuova(n: Int, v: Int, ancheCiechi: Boolean) =
        chiave(n, v) !in fatte && (ancheCiechi || !rete.cieco(n, v))

    /** Arrivati in [n] da [dietro], dove si va. */
    private fun scegli(n: Int, dietro: Int): Int {
        val avanti = rete.vicini[n].filter { it != dietro }
        // ⚠️ Prima di tutto il resto: chi guida vince sulle strade già fatte e sulla
        // via che si stava seguendo. La strada da cui si arriva non si propone, per
        // quella c'è il dietrofront.
        val dove = guida
        if (dove != null && avanti.size > 1) {
            guida = null
            via.clear()
            return avanti.minBy { v ->
                abs((versoDi(n, v) - dove.gradi + 540.0) % 360.0 - 180.0)
            }
        }
        via.removeFirstOrNull()?.let { return it }
        // Il dietrofront per ultimo: solo se una strada nuova c'è ma si raggiunge
        // soltanto così. In fondo a un vicolo è l'unica via, e si prova subito.
        for (mai in if (avanti.isEmpty()) listOf(-1) else listOf(dietro, -1)) {
            for (ancheCiechi in listOf(false, true)) {
                val nuove = avanti.filter { nuova(n, it, ancheCiechi) }
                if (nuove.isNotEmpty()) return nuove[caso.nextInt(nuove.size)]
                val strada = rete.viaVerso(n, mai) { x -> rete.vicini[x].any { nuova(x, it, ancheCiechi) } }
                if (strada != null) {
                    via.addAll(strada)
                    return via.removeFirst()
                }
            }
        }
        // Fatte tutte: si ricomincia da capo.
        fatte.clear()
        return if (avanti.isEmpty()) dietro else avanti[caso.nextInt(avanti.size)]
    }

    /**
     * Da che parte porta la strada che da [n] comincia verso [v], in gradi da nord.
     *
     * ⚠️ Si guarda una ventina di metri più in là e non il primo tratto: in
     * OpenStreetMap un incrocio comincia spesso con un pezzetto di due metri storto.
     */
    private fun versoDi(n: Int, v: Int): Double {
        var prima = n
        var ora = v
        var metri = MockGps.distanza(rete.nodi[n], rete.nodi[v])
        while (metri < 20.0 && rete.vicini[ora].size == 2) {
            val poi = rete.vicini[ora].first { it != prima }
            if (poi == n) break
            metri += MockGps.distanza(rete.nodi[ora], rete.nodi[poi])
            prima = ora
            ora = poi
        }
        return verso(rete.nodi[n], rete.nodi[ora])
    }

    private fun verso(p: Punto, q: Punto): Double {
        val x = (q.lon - p.lon) * Math.cos(Math.toRadians(p.lat))
        return (Math.toDegrees(Math.atan2(x, q.lat - p.lat)) + 360.0) % 360.0
    }

    /** Dietrofront, subito e dove si è. */
    fun girati() {
        val x = da
        da = a
        a = x
        fatti = (lungo - fatti).coerceIn(0.0, lungo)
        via.clear()
    }

    // Due nodi possono avere le stesse coordinate: un tratto lungo zero non
    // consumerebbe metri, e un giro di quelli non finirebbe mai.
    private fun tratto() = MockGps.distanza(rete.nodi[da], rete.nodi[a]).coerceAtLeast(0.05)

    fun posizione(): Punto =
        RetePedonale.fra(rete.nodi[da], rete.nodi[a], (fatti / lungo).coerceIn(0.0, 1.0))

    /** Dove si sta guardando, in gradi da nord. */
    fun direzione(): Float = verso(rete.nodi[da], rete.nodi[a]).toFloat()

    fun avanza(metri: Double): Punto {
        var restano = metri
        while (restano >= lungo - fatti) {
            restano -= lungo - fatti
            val prossimo = scegli(a, da)
            da = a
            a = prossimo
            fatti = 0.0
            lungo = tratto()
            fatte.add(chiave(da, a))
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
