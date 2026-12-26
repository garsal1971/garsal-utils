package com.garsal.stepinj

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Il giro del mock, in un **servizio in primo piano** e non nella schermata.
 *
 * ⚠️ Non è un dettaglio di comodità: un mock serve mentre si usa **un'altra
 * app**, quindi la schermata è per definizione in secondo piano — e da lì
 * Android ferma le coroutine e uccide il processo quando gli pare. Un
 * countdown di dieci minuti dentro l'Activity si interromperebbe al primo
 * cambio di app, cioè esattamente quando il mock deve lavorare. È la stessa
 * ragione per cui in SOS il countdown vive nel servizio.
 */
class MockGpsService : Service() {

    private var scope: CoroutineScope? = null
    private var fused: FusedLocationProviderClient? = null
    /** 🔋 Tiene sveglio il processore a display spento (v1.10.0): la posizione va riscritta ogni secondo. */
    private var sveglia: android.os.PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == AZIONE_FERMA) {
            if (MockStato.aSpasso.value) {
                MockStato.messaggio.value = "Passeggiata fermata."
                // ⚠️ In pausa si ferma anche la camminata 👣: la pausa finisce con la
                // passeggiata, e i passi ripartirebbero da soli. Dal pannello sempre,
                // perché lì ⏸ e ■ comandano tutt'e due.
                if (CamminataStato.attiva.value &&
                    (MockStato.pausa.value || intent.getBooleanExtra(EXTRA_TUTTO, false))
                ) CamminataService.ferma(this)
            }
            fermaTutto()
            return START_NOT_STICKY
        }

        if (intent?.action == AZIONE_SPASSO) {
            avviaPasseggiata(intent)
            return START_NOT_STICKY
        }

        val righe = intent?.getStringArrayListExtra(EXTRA_PUNTI).orEmpty()
        val punti = righe.mapNotNull { MockGps.puntoDa(it) }
        val secondiPer = (intent?.getIntExtra(EXTRA_SECONDI, 5) ?: 5).coerceAtLeast(1)
        val durataMin = (intent?.getIntExtra(EXTRA_MINUTI, 5) ?: 5).coerceAtLeast(1)

        if (punti.isEmpty()) {
            MockStato.messaggio.value = "Nessuna coordinata da usare."
            stopSelf()
            return START_NOT_STICKY
        }

        // ⚠️ `startForeground` con tipo `location` PUÒ essere rifiutato, e il
        // rifiuto è un'eccezione: da Android 14 pretende che l'app abbia il
        // permesso di posizione concesso in quel momento, anche se il mock non
        // legge niente. Non intercettarlo vuol dire l'app che si chiude di
        // colpo premendo Avvia — che è precisamente quel che faceva la v1.1.0.
        // La schermata il permesso ora lo chiede prima; questo è il secondo
        // muro, perché un permesso può essere revocato mentre l'app è aperta.
        try {
            avviaInPrimoPiano("${punti.size} coordinate · $durataMin minuti")
        } catch (e: Exception) {
            MockStato.messaggio.value =
                "Android non lascia partire il servizio: ${e.message ?: "permesso di posizione mancante"}. " +
                    "Concedi a StepInj il permesso di posizione e riprova."
            MockStato.attivo.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        val lm = accendiMotore() ?: return START_NOT_STICKY
        val f = fused

        Sveglia.lascia(sveglia)
        sveglia = Sveglia.prendi(this, "mock", durataMin * 60_000L + 10 * 60_000L)
        MockStato.punti.value = punti
        MockStato.attivo.value = true
        MockStato.messaggio.value = "In corso su ${punti.size} coordinate."

        val s = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        scope = s
        s.launch {
            val fine = System.currentTimeMillis() + durataMin * 60_000L
            var i = 0
            var sulPuntoDa = 0
            while (System.currentTimeMillis() < fine) {
                // ⚠️ Riletto a ogni giro e non preso una volta all'avvio: le
                // frecce N/S/E/O lo sostituiscono mentre il mock è acceso.
                val elenco = MockStato.punti.value
                if (elenco.isEmpty()) break
                if (i >= elenco.size) i = 0
                MockStato.indice.value = i
                MockStato.restanti.value = (fine - System.currentTimeMillis()) / 1000

                // ⚠️ La posizione si riscrive ogni secondo, non una volta ogni
                // `secondiPer`. Una posizione finta invecchia: le app la
                // scartano se è vecchia di qualche secondo, e il sistema nel
                // frattempo rimette in giro quella vera — il mock «tiene» a
                // scatti e sembra rotto. Il passo di `secondiPer` decide
                // quando si CAMBIA punto, non ogni quanto lo si dice.
                MockGps.scrivi(lm, elenco[i])
                f?.let { MockGps.scriviFused(it, elenco[i]) }
                delay(1000)

                sulPuntoDa++
                if (sulPuntoDa >= secondiPer) {
                    sulPuntoDa = 0
                    // Si ricomincia da capo: l'elenco è un giro, non una fila.
                    i = (i + 1) % elenco.size
                }
            }
            MockStato.messaggio.value = "Finito: erano $durataMin minuti."
            fermaTutto()
        }

        return START_NOT_STICKY
    }

    /**
     * ⚠️ Si spegne il mock **anche qui**, e non solo alla fine del countdown:
     * `onDestroy` arriva pure quando il sistema uccide il servizio o l'utente
     * chiude l'app dai recenti, e senza questo il provider finto resterebbe
     * registrato — il telefono continuerebbe a rispondere con l'ultima
     * posizione falsa, senza più niente a schermo che lo dica.
     */
    override fun onDestroy() {
        Sveglia.lascia(sveglia)
        sveglia = null
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm != null) MockGps.spegni(lm)
        fused?.let { MockGps.spegniFused(it) }
        fused = null
        scope?.cancel()
        scope = null
        MockStato.attivo.value = false
        MockStato.indice.value = -1
        MockStato.restanti.value = 0
        MockStato.punti.value = emptyList()
        MockStato.aSpasso.value = false
        MockStato.posizione.value = null
        MockStato.traccia.value = emptyList()
        MockStato.guida.value = null
        MockStato.dietrofront.value = false
        MockStato.pausa.value = false
        super.onDestroy()
    }

    /**
     * Accende i provider finti e Play Services. Se Android li rifiuta lo scrive in
     * `MockStato`, ferma il servizio e torna `null`.
     */
    private fun accendiMotore(): LocationManager? {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            MockGps.accendi(lm)
        } catch (e: Exception) {
            MockStato.messaggio.value =
                if (e is SecurityException) "Android ha rifiutato le posizioni finte. Apri Opzioni sviluppatore → " +
                    "«App per posizioni fittizie» e scegli StepInj."
                else "Non sono riuscito ad accendere il mock: ${e.message}"
            MockStato.attivo.value = false
            fermaTutto()
            return null
        }
        // Dopo i provider di Android e non prima: se quelli sono stati rifiutati
        // il mock non parte, e accendere Play Services sarebbe una mezza misura.
        fused = runCatching { LocationServices.getFusedLocationProviderClient(this) }.getOrNull()
            ?.also { MockGps.accendiFused(it) }
        return lm
    }

    /**
     * 🚶 A spasso (v1.12.0): scarica le strade attorno alla partenza e ci cammina sopra.
     *
     * ⚠️ **Il mock si accende dopo aver scaricato le strade**, non prima: senza rete il
     * telefono resterebbe con una posizione finta che nessuno sta muovendo. Scaricate
     * quelle, la rete non serve più.
     */
    private fun avviaPasseggiata(intent: Intent) {
        // `startForeground` va chiamato comunque, anche per dire di no: Android chiude
        // l'app se un servizio avviato in primo piano non ci va.
        val minuti = intent.getIntExtra(EXTRA_MINUTI, 30).coerceIn(1, 600)
        val partenza = intent.getStringExtra(EXTRA_PARTENZA)?.let { MockGps.puntoDa(it) }
        val giaInCorso = scope != null
        try {
            if (!giaInCorso) avviaInPrimoPiano("🚶 A spasso · $minuti minuti")
        } catch (e: Exception) {
            MockStato.messaggio.value =
                "Android non lascia partire il servizio: ${e.message ?: "permesso di posizione mancante"}."
            stopSelf()
            return
        }
        if (giaInCorso) return
        if (partenza == null) {
            MockStato.messaggio.value = "Scegli prima da dove partire."
            fermaTutto()
            return
        }

        sveglia = Sveglia.prendi(this, "mock", minuti * 60_000L + 10 * 60_000L)
        MockStato.attivo.value = true
        MockStato.aSpasso.value = true
        MockStato.restanti.value = minuti * 60L
        MockStato.messaggio.value = "Scarico le strade della zona…"

        val s = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        scope = s
        s.launch {
            val passeggiata = try {
                val rete = StradeOsm.scarica(partenza, java.io.File(filesDir, "strade")) {
                    // Fermata nel frattempo: un avviso tardivo coprirebbe «fermata».
                    if (isActive) MockStato.messaggio.value = it
                }
                val inizio = rete.aggancia(partenza)
                check(inizio != null && inizio.distanza <= LONTANO_METRI) {
                    "Vicino a quel punto non ci sono strade da fare a piedi."
                }
                Passeggiata(rete, inizio)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                MockStato.messaggio.value = e.message ?: "Non riesco a preparare le strade."
                fermaTutto()
                return@launch
            }
            ensureActive()
            val lm = accendiMotore() ?: return@launch
            MockStato.messaggio.value = "A spasso."

            launch(kotlinx.coroutines.Dispatchers.Main) { tieniPannello() }

            var fine = System.currentTimeMillis() + minuti * 60_000L
            var prima = System.currentTimeMillis()
            var metri = 0.0
            var rinnovo = prima + RINNOVO_MS
            while (System.currentTimeMillis() < fine) {
                val ora = System.currentTimeMillis()
                // ⚠️ La velocità è quella della camminata 👣, riletta ogni secondo: così
                // passi e strada tornano. I metri seguono l'orologio vero e non il
                // secondo nominale, come là.
                val ms = PassiRepository.kmhCamminata(this@MockGpsService) / 3.6
                val trascorsi = (ora - prima).coerceAtLeast(0)
                prima = ora
                // ⏸ In pausa il tempo che resta si ferma con chi cammina.
                val fermo = MockStato.pausa.value
                if (fermo) fine += trascorsi
                val passo = if (fermo) 0.0 else ms * trascorsi / 1000.0
                // ⚠️ La sveglia del processore ha una scadenza fissata alla partenza, e
                // una pausa lunga la supererebbe: si rinnova strada facendo.
                if (ora >= rinnovo) {
                    val vecchia = sveglia
                    sveglia = Sveglia.prendi(this@MockGpsService, "mock", fine - ora + 10 * 60_000L)
                    Sveglia.lascia(vecchia)
                    rinnovo = ora + RINNOVO_MS
                }
                if (MockStato.dietrofront.compareAndSet(true, false)) passeggiata.girati()
                val guida = MockStato.guida.value
                passeggiata.guida = guida
                metri += passo
                val p = passeggiata.avanza(passo)
                // Eseguita: si spegne, a meno che nel frattempo non ne sia arrivata un'altra.
                if (guida != null && passeggiata.guida == null) MockStato.guida.compareAndSet(guida, null)
                val gradi = passeggiata.direzione()
                val andatura = if (fermo) 0f else ms.toFloat()
                MockGps.scrivi(lm, p, andatura, gradi)
                fused?.let { MockGps.scriviFused(it, p, andatura, gradi) }
                MockStato.posizione.value = p
                if (!fermo) MockStato.traccia.value = (MockStato.traccia.value + p).takeLast(TRACCIA_MAX)
                MockStato.restanti.value = ((fine - ora) / 1000).coerceAtLeast(0)
                delay(1000)
            }
            MockStato.messaggio.value = "Passeggiata finita: ${PassiRepository.km(metri)} in $minuti minuti."
            fermaTutto()
        }
    }

    /** 🧭 Mostra e aggiorna il pannello finché la passeggiata dura. Thread principale. */
    private suspend fun tieniPannello() {
        MockStato.pannello.value = MockGps.leggiPannello(this) && Pannello.permesso(this)
        val p = Pannello(this) { ferma(this, tutto = true) }
        try {
            combine(MockStato.pannello, MockStato.guida, MockStato.pausa) { visto, _, _ -> visto }
                .collect { visto -> if (visto) { p.mostra(); p.aggiorna() } else p.nascondi() }
        } finally {
            p.nascondi()
        }
    }

    private fun fermaTutto() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun avviaInPrimoPiano(testo: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CANALE, "Posizione finta", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val apri = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, MockGpsService::class.java).setAction(AZIONE_FERMA),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = Notification.Builder(this, CANALE)
            .setContentTitle("Posizione finta attiva")
            .setContentText(testo)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setContentIntent(apri)
            // ⚠️ Il tasto Ferma sta sulla notifica e non solo nell'app: un mock
            // che si spegne solo riaprendo la schermata è un mock che resta
            // acceso quando ci si dimentica di lui.
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(
                        this, android.R.drawable.ic_menu_close_clear_cancel
                    ),
                    "Ferma", stop,
                ).build()
            )
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(ID_NOTIFICA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(ID_NOTIFICA, n)
        }
    }

    companion object {
        const val EXTRA_PUNTI = "punti"
        const val EXTRA_SECONDI = "secondi"
        const val EXTRA_MINUTI = "minuti"
        const val AZIONE_FERMA = "com.garsal.stepinj.FERMA_MOCK"
        const val EXTRA_PARTENZA = "partenza"
        const val EXTRA_TUTTO = "tutto"
        private const val RINNOVO_MS = 5 * 60_000L
        const val AZIONE_SPASSO = "com.garsal.stepinj.SPASSO"
        /** Oltre, la partenza è troppo lontana da qualunque strada. */
        private const val LONTANO_METRI = 500.0
        /** La strada che si tiene da disegnare: mezz'ora, un punto al secondo. */
        private const val TRACCIA_MAX = 1800
        private const val CANALE = "mockgps"
        private const val ID_NOTIFICA = 4242

        fun avvia(ctx: Context, punti: List<Punto>, secondi: Int, minuti: Int) {
            val i = Intent(ctx, MockGpsService::class.java)
                .putStringArrayListExtra(EXTRA_PUNTI, ArrayList(punti.map { it.chiave() }))
                .putExtra(EXTRA_SECONDI, secondi)
                .putExtra(EXTRA_MINUTI, minuti)
            ctx.startForegroundService(i)
        }

        fun avviaSpasso(ctx: Context, partenza: Punto, minuti: Int) {
            ctx.startForegroundService(
                Intent(ctx, MockGpsService::class.java)
                    .setAction(AZIONE_SPASSO)
                    .putExtra(EXTRA_PARTENZA, partenza.chiave())
                    .putExtra(EXTRA_MINUTI, minuti)
            )
        }

        /** [tutto]: anche la camminata 👣. */
        fun ferma(ctx: Context, tutto: Boolean = false) {
            ctx.startService(
                Intent(ctx, MockGpsService::class.java).setAction(AZIONE_FERMA).putExtra(EXTRA_TUTTO, tutto)
            )
        }
    }
}
