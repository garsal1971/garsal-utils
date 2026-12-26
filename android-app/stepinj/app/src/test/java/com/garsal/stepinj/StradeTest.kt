package com.garsal.stepinj

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StradeTest {

    private val centro = Punto(44.4940, 11.3430)
    private fun p(est: Int, nord: Int) =
        Punto(centro.lat + nord / 111_320.0, centro.lon + est / (111_320.0 * Math.cos(Math.toRadians(centro.lat))))

    private fun via(id: Int, tag: String, vararg n: Pair<Long, Punto>) =
        """{"type":"way","id":$id,"nodes":[${n.joinToString(",") { "${it.first}" }}],
           "geometry":[${n.joinToString(",") { """{"lat":${it.second.lat},"lon":${it.second.lon}}""" }}],
           "tags":{$tag}}"""
    private fun risposta(vararg vie: String) = """{"elements":[${vie.joinToString(",")}]}"""

    /** Una griglia 5×5 di isolati da 100 m, più un vicolo cieco. */
    private fun griglia(): RetePedonale {
        fun n(x: Int, y: Int) = (x * 10L + y) to p(x * 100, y * 100)
        val vie = (0..4).flatMap { k ->
            listOf(
                via(k, "\"highway\":\"residential\"", *Array(5) { n(k, it) }),
                via(10 + k, "\"highway\":\"footway\"", *Array(5) { n(it, k) }),
            )
        } + via(99, "\"highway\":\"service\"", n(4, 4), 999L to p(480, 480))
        return StradeOsm.leggi(risposta(*vie.toTypedArray()), centro)
    }

    @Test fun restaSempreSulleStradeEAllaVelocitaGiusta() {
        val rete = griglia()
        val w = Passeggiata(rete, rete.aggancia(p(130, 20))!!, Random(7))
        var prima = w.posizione()
        val visti = HashSet<String>()
        repeat(20_000) {
            val ora = w.avanza(1.3)
            assertTrue("fuori strada", rete.aggancia(ora)!!.distanza < 0.05)
            // In linea d'aria un passo può essere più corto (angolo), mai più lungo.
            assertTrue(MockGps.distanza(prima, ora) <= 1.31)
            visti.add("${(ora.lat * 1000).toInt()},${(ora.lon * 1000).toInt()}")
            prima = ora
        }
        assertTrue("gira sempre negli stessi posti", visti.size > 15)
    }

    @Test fun tornaIndietroSoloNeiVicoliCiechi() {
        val rete = griglia()
        val w = Passeggiata(rete, rete.aggancia(p(130, 0))!!, Random(3))
        var prima = w.direzione()
        var ritorni = 0
        repeat(20_000) {
            val ora = w.posizione()
            w.avanza(1.3)
            val giro = Math.abs(((w.direzione() - prima + 540) % 360) - 180)
            if (giro > 179) {
                ritorni++
                assertTrue("tornato indietro fuori dal vicolo", MockGps.distanza(ora, p(480, 480)) < 2)
            }
            prima = w.direzione()
        }
        assertTrue(ritorni > 0)
    }

    /** I tratti percorsi, uno per isolato: il centro di ogni isolato attraversato. */
    private fun isolati(w: Passeggiata, metri: Int): List<String> {
        val cos = Math.cos(Math.toRadians(centro.lat))
        val fila = ArrayList<String>()
        repeat(metri) {
            val o = w.avanza(1.0)
            val est = (o.lon - centro.lon) * 111_320.0 * cos
            val nord = (o.lat - centro.lat) * 111_320.0
            val x = Math.floor(est / 50 + 0.5).toInt()
            val y = Math.floor(nord / 50 + 0.5).toInt()
            // I centri degli isolati hanno una coordinata a metà e l'altra su una via.
            if ((x + y) % 2 != 0 && fila.lastOrNull() != "$x,$y") fila.add("$x,$y")
        }
        return fila
    }

    @Test fun ripassaIlMenoPossibile() {
        val rete = griglia()
        // La griglia ha 40 isolati (4 km): in 2,5 km se ne fanno 25 circa.
        val quota = (1..100).map { seme ->
            val fila = isolati(Passeggiata(rete, rete.aggancia(p(130, 0))!!, Random(seme)), 2500)
            1 - fila.toSet().size / fila.size.toDouble()
        }.average()
        println("isolati ripetuti: ${"%.1f".format(quota * 100)}%")
        assertTrue("ripassa troppo: $quota", quota < 0.15)
    }

    @Test fun primaOPoiLeFaTutteEIlVicoloPerUltimo() {
        val rete = griglia()
        for (seme in 1..50) {
            val w = Passeggiata(rete, rete.aggancia(p(130, 0))!!, Random(seme))
            val visti = HashSet<String>()
            var metri = 0
            while (MockGps.distanza(w.posizione(), p(480, 480)) > 2) {
                visti.addAll(isolati(w, 1)); metri++
                assertTrue("non ci arriva mai", metri < 10_000)
            }
            assertTrue("vicolo prima del resto: ${visti.size}", visti.size >= 40)
        }
    }

    @Test fun daUnVicoloCiecoParteVersoLUscita() {
        val rete = griglia()
        for (seme in 1..20) {
            val w = Passeggiata(rete, rete.aggancia(p(450, 450))!!, Random(seme))
            assertTrue(MockGps.distanza(w.avanza(60.0), p(400, 400)) < 15)
        }
    }

    @Test fun allIncrocioVaDoveGliSiDice() {
        val rete = griglia()
        // Da (100,150) verso l'incrocio di (100,100) o (100,200): si chiede sempre est.
        for (seme in 1..20) {
            val w = Passeggiata(rete, rete.aggancia(p(100, 150))!!, Random(seme))
            w.guida = Direzione.EST
            w.avanza(40.0)
            assertEquals(Direzione.EST, w.guida)
            w.avanza(30.0)
            assertEquals(null, w.guida)
            assertEquals(90f, w.direzione(), 1f)
            // Anche su una strada già fatta: giro dell'isolato e di nuovo est.
            w.girati()
            assertEquals(270f, w.direzione(), 1f)
        }
    }

    @Test fun ilDietrofrontNonSpostaEUnaCurvaNonConsumaLOrdine() {
        val rete = StradeOsm.leggi(risposta(
            via(1, "\"highway\":\"path\"", 1L to p(0, 0), 2L to p(200, 0), 3L to p(200, 200), 4L to p(400, 200)),
            via(2, "\"highway\":\"path\"", 3L to p(200, 200), 5L to p(200, 400)),
        ), centro)
        val w = Passeggiata(rete, rete.aggancia(p(100, 0))!!, Random(1))
        if (w.direzione() > 180) w.girati()
        val qui = w.posizione()
        w.girati(); w.girati()
        assertEquals(0.0, MockGps.distanza(qui, w.posizione()), 0.01)
        w.guida = Direzione.NORD
        w.avanza(200.0)
        assertEquals("la curva ha consumato l'ordine", Direzione.NORD, w.guida)
        w.avanza(150.0)
        assertEquals(null, w.guida)
        assertEquals(0.0, MockGps.distanza(w.posizione(), p(200, 250)), 1.0)
    }

    /** Un finto Overpass: risponde coi codici dati, uno per richiesta, l'ultimo per sempre. */
    private fun conServer(vararg codici: Int, prova: (String, () -> Int) -> Unit) {
        val corpo = risposta(via(1, "\"highway\":\"residential\"", 1L to p(0, 0), 2L to p(400, 0))).toByteArray()
        var chiamate = 0
        val s = java.net.ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                c.use {
                    val dentro = c.getInputStream().bufferedReader()
                    val testata = generateSequence { dentro.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val lungo = testata.first { it.startsWith("Content-Length", true) }.substringAfter(":").trim().toInt()
                    repeat(lungo) { dentro.read() }
                    val codice = codici[minOf(chiamate++, codici.size - 1)]
                    val dati = if (codice == 200) corpo else ByteArray(0)
                    c.getOutputStream().apply {
                        write("HTTP/1.1 $codice x\r\nContent-Length: ${dati.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(dati)
                        flush()
                    }
                }
            }
        }
        try { prova("http://127.0.0.1:${s.localPort}/") { chiamate } } finally { s.close() }
    }

    private fun cartella() = java.nio.file.Files.createTempDirectory("strade").toFile()

    @Test fun insisteFinoAQuandoIlServerSiLibera() = conServer(504, 429, 504, 200) { url, chiamate ->
        val avvisi = mutableListOf<String>()
        val rete = kotlinx.coroutines.runBlocking {
            StradeOsm.scarica(centro, cartella(), listOf(url, url), 5_000, 10) { avvisi.add(it) }
        }
        assertEquals(2, rete.nodi.size)
        assertEquals(4, chiamate())
        assertEquals(3, avvisi.size)
    }

    @Test fun laZonaGiaScaricataNonSiRichiede() = conServer(200, 504) { url, chiamate ->
        val dove = cartella()
        fun vai(q: Punto) = kotlinx.coroutines.runBlocking { StradeOsm.scarica(q, dove, listOf(url), 50, 10) }
        vai(centro)
        assertEquals(2, vai(p(300, 0)).nodi.size)
        assertEquals(1, chiamate())
        // Scaduta: si chiede di nuovo, e se il server non risponde vale ancora quella.
        dove.listFiles()!!.forEach { it.setLastModified(1_000) }
        assertEquals(2, vai(centro).nodi.size)
        assertTrue(chiamate() > 1)
        // Un'altra zona non si riusa, e l'errore dice chi ha risposto cosa.
        val e = assertThrows(IllegalStateException::class.java) { vai(p(900, 0)) }
        assertTrue(e.message!!, "127.0.0.1: occupato (504)" in e.message!!)
        // Una zona rovinata si butta invece di bloccare.
        dove.listFiles()!!.forEach { it.writeText("rotto"); it.setLastModified(System.currentTimeMillis()) }
        assertThrows(IllegalStateException::class.java) { vai(centro) }
        assertEquals(0, dove.listFiles()!!.size)
    }

    @Test fun laDomandaDichiaraQuantoServe() {
        val d = StradeOsm.domanda(centro)
        assertTrue(d, d.startsWith("[out:json][timeout:20][maxsize:67108864];way(44.480525,11.32"))
        assertTrue(d, d.endsWith("|cycleway)$\"];out geom qt;"))
    }

    @Test fun scartaDivietiEAutostrade() {
        fun rete(tag: String) = StradeOsm.leggi(risposta(via(1, tag, 1L to p(0, 0), 2L to p(400, 0))), centro).aggancia(centro)
        assertNotNull(rete("\"highway\":\"residential\""))
        assertNotNull(rete("\"highway\":\"track\",\"access\":\"private\",\"foot\":\"yes\""))
        assertNotNull(rete("\"highway\":\"cycleway\",\"foot\":\"designated\""))
        assertEquals(null, rete("\"highway\":\"motorway\""))
        assertEquals(null, rete("\"highway\":\"cycleway\""))
        assertEquals(null, rete("\"highway\":\"service\",\"access\":\"private\""))
        assertEquals(null, rete("\"highway\":\"residential\",\"foot\":\"no\""))
    }

    @Test fun nonParteDaUnVialettoIsolato() {
        val rete = StradeOsm.leggi(risposta(
            via(1, "\"highway\":\"footway\"", 1L to p(0, 0), 2L to p(20, 0)),
            via(2, "\"highway\":\"residential\"", 3L to p(0, 60), 4L to p(500, 60)),
        ), centro)
        assertEquals(60.0, rete.aggancia(centro)!!.distanza, 0.5)
    }

    @Test fun reteVuotaONodiSovrapposti() {
        assertEquals(null, StradeOsm.leggi(risposta(), centro).aggancia(centro))
        val rete = StradeOsm.leggi(risposta(
            via(1, "\"highway\":\"path\"", 1L to p(0, 0), 2L to p(400, 0), 3L to p(400, 0)),
        ), centro)
        Passeggiata(rete, rete.aggancia(centro)!!, Random(1)).avanza(5_000.0)
    }

    @Test fun erroreDelServerNonDiventaUnaRete() {
        assertThrows(IllegalStateException::class.java) {
            StradeOsm.leggi("""{"elements":[],"remark":"runtime error: Query timed out"}""", centro)
        }
    }
}
