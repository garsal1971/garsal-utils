# CLAUDE.md — garsal-utils

Contesto per gli assistenti IA che lavorano in questo repository.

---

## Cos'è, e cosa NON è

⚠️ **Due nomi, ed è voluto**: il repository e il sito si chiamano **Garsal Utils** —
è il contenitore — mentre l'APK dentro si chiama **StepInj** (`com.garsal.stepinj`),
perché è lei che si cerca nel cassetto delle app, e «Garsal Utils» lì non direbbe cosa
fa. Il giorno che le utility saranno due, la seconda avrà il suo nome allo stesso modo.

**garsal-utils** è il contenitore delle utility di Salvatore: pagine web servite da
Netlify, eventuali Edge Function Supabase, e un'APK Android — **StepInj**, che fa
tre cose: 👟 correggere i passi della giornata in Health Connect, 📍 fingere la
posizione GPS e 🚀 aprire un'app scelta — più la scheda ⚡, che le fa **tutt'e tre in
fila con un tocco** ed è quella su cui l'app si apre. La lingua dell'interfaccia
è l'italiano, come in garsal-apps.

⚠️ **Non è garsal-apps e non è la suite AppSphere.** Non ha una riga in `cm_apps`,
quindi nessuna bolla in home — né web né nativa — nessun punteggio, e non legge le
tabelle di quel progetto. Da lì eredita **le convenzioni**, non i dati.

Ogni pagina è **un file `.html` che sta in piedi da solo**: HTML, `<style>` e
`<script>` nello stesso file, nessun build step, nessun package manager.

---

## Struttura

```
garsal-utils/
├── index.html                  # la pagina di ingresso, servita su "/"
├── netlify.toml                # pubblicazione statica + intestazioni
├── server.sh                   # server locale (python3 -m http.server)
├── scripts/apk-su-r2.sh        # carica l'APK su R2 (apk.garsal.men)
├── releases/                   # gli APK pubblicati + la loro scheda .json
├── supabase/
│   ├── functions/              # Edge Function (vuota per ora)
│   └── migrations/             # migration SQL (VUOTA di proposito, vedi sotto)
├── comandi.html                # la guida: download dell'APK, i secret, Netlify
├── privacy.html                # informativa — Health Connect pretende che esista
├── android-app/stepinj/        # l'APK StepInj: progetto Gradle standalone, Compose
│                               #   ⚡ Vai · 👟 Passi · 📍 MockGps · 🚀 Apri
└── .github/workflows/
    ├── deploy.yml              # claude/** → main (+ Supabase, se configurato)
    ├── deploy-dev.yml          # dev/** → preview Netlify
    └── build-stepinj.yml       # APK → releases/StepInj-latest.apk
```

---

## ⚠️ Supabase serve SOLO per il login, e le migration non ci sono

`index.html` fa il login Google col progetto Supabase di garsal-apps
(`jajlmmdsjlvzgcxiiypk`), ma **questo repository non ha tabelle proprie e non applica
nessuna migration**: `supabase/migrations/` è vuota e `SUPABASE_PROJECT_REF` in
`deploy.yml` è la stringa vuota.

⚠️ **Non scrivere lì il ref di garsal-apps.** `supabase db push` confronta la cartella
`supabase/migrations` di *questo* repo con lo storico delle migration applicate al
progetto: due repository che spingono sullo stesso progetto si creano placeholder a
vicenda, e la prima cosa che si rompe è il deploy dell'altro. Il giorno che serve un
database si crea un **progetto Supabase dedicato** e si scrive qui il suo ref.

Finché quel campo è vuoto, il passo *Verifica che ci sia un progetto Supabase* ferma il
deploy con una frase invece di lasciar morire la CLI dieci righe più in basso con un
errore che parla d'altro.

⚠️ **Il sito Netlify di questo repo va messo fra i Redirect URLs di Supabase Auth**
(Authentication → URL Configuration), o il login torna indietro con un errore.

---

## ⚠️ Il marchio è un DADO ESAGONALE, non i cinque cerchi di AppSphere

Il marchio a cinque cerchi vive in **cinque file** dentro garsal-apps e va cambiato in
tutti e cinque insieme — ed è già successo che divergessero. Una sesta copia, per
giunta in un altro repository, sarebbe esattamente quella che nessuno si ricorderebbe
di aggiornare.

Vale qui la regola già scritta là: le barre che dicono *Garsal Apps* e rimandano a `/`
portano il logo; le pagine con un'identità propria no. È la stessa ragione per cui
l'APK «Spese in giro» porta una bicicletta.

Il dado sta in due posti e vanno cambiati insieme:

| Dove | File |
|---|---|
| Barra delle pagine | l'SVG in linea dentro `#garsal-top-bar` in `index.html` |
| Icona di lancio dell'APK | `android-app/stepinj/app/src/main/res/drawable/ic_launcher_foreground.xml` |

⚠️ **Il raggio dell'icona non è scelto a occhio**: la tela adattiva è 108 dp ma il
launcher garantisce solo il **cerchio centrale da 36 dp di raggio**. Col raggio a 28 dp
e la giunzione tonda, l'angolo più esterno cade a 34,5 dp dal centro — dentro quel
cerchio. Allargandolo per riempire la maschera quadrata, quella **tonda** taglierebbe
le punte, e non si vedrebbe finché non lo si prova su un launcher che la usa.

---

## ⚠️ Sul telefono i caratteri di sistema sono molto grandi

Non è un caso limite da verificare alla fine: **è la condizione normale in cui queste
app vengono usate.** Vale identico a quanto scritto in garsal-apps:

- **niente altezze fisse attorno al testo**: `heightIn(min = …)` in Compose e
  `min-height` in CSS, mai `height`;
- **una riga sola è un'ipotesi, non un dato**: titoli ed etichette vanno a capo;
- **le icone in `dp` non crescono col testo**: accanto a una scritta ingrandita vanno
  scalate con `fontScale`, con un tetto;
- **le righe di pulsanti non vanno a capo**: scorrono col dito, con le larghezze
  misurate e non costanti in `dp`;
- **`overflow-wrap: anywhere` su `body`**: a quella dimensione una parola sola può
  essere più larga del riquadro, e spezzarla è meglio che tagliarla.

---

## Sviluppo

```bash
bash server.sh          # http://localhost:8080
bash server.sh 3000
```

Da `localhost` (e dai preview `dev--*.netlify.app`) le pagine rilevano `_IS_DEV = true`
e passano al progetto Supabase dev. La scelta si fa **dall'hostname**, così non esiste
nessun interruttore da ricordarsi di spostare prima di pubblicare.

### Branch

| Branch | Cosa succede |
|---|---|
| `claude/<descrizione>` | `deploy.yml` lo merge su `main`, Netlify pubblica |
| `dev/<descrizione>` | preview `dev--<branch>--<sito>.netlify.app`, **mai** su main |
| `main` | produzione |

⚠️ **Il push su main si riprova fino a cinque volte, e non è prudenza generica**: la
build dell'APK parte dallo stesso push e committa il pacchetto su main, quindi il
merge può trovare un main più avanti — `! [rejected] (fetch first)`. Un **conflitto
vero invece non si riprova**: lo risolve una persona, non un ciclo.

### Prefissi dei commit
`feat:` · `fix:` · `ui:` · `refactor:` · `chore:`

---

## Versioning — regola obbligatoria

**Ad ogni modifica**, nello stesso commit:

- **file HTML**: `APP_VERSION` (patch +1), `BUILD_TIME` col timestamp UTC, e la versione
  nel `<title>`, nel `console.log` e nel badge in barra;
- **APK**: `versionName` e `versionCode` in `android-app/stepinj/app/build.gradle`.
  La versione a schermo si legge dal **pacchetto installato**
  (`Rilascio.installata`), non riscritta a mano: scritta due volte, prima o poi una
  delle due resta indietro — e quella che si legge è proprio la sbagliata.

---

## L'APK

Progetto Gradle **standalone** in `android-app/stepinj/` (Kotlin + Compose),
`applicationId` `com.garsal.stepinj`, pubblicato in `releases/StepInj-latest.apk`.

⚠️ **L'`applicationId` non si cambia più dopo la prima installazione**: cambiarlo ne
farebbe *un'app diversa*, che si installerebbe accanto alla vecchia invece di
aggiornarla, lasciando indietro dati e permessi. Per la stessa ragione il nome del file
in `releases/` resta quello: gli APK già installati interrogano **quel** percorso per
sapere se c'è un aggiornamento, e rinominarlo li lascerebbe su un 404 per sempre.

⚠️ **StepInj ha una chiave di firma PROPRIA**, non quella di garsal-apps: quel
keystore era andato perso e un secret di GitHub non si rilegge — si scrive e basta,
nemmeno il proprietario lo rivede. Non è un ripiego: la stessa chiave serve solo per
**aggiornare un'app già installata**, e StepInj è nata dopo, quindi non c'era niente
sopra cui installarsi. Generata il 9 settembre 2026, RSA 2048, valida 10.000 giorni,
alias `stepinj`, impronta SHA-1 `93:80:0E:4F:B2:1C:8F:67:04:99:7B:62:15:40:84:99:C8:66:83:15`.

⚠️ **Quel keystore è ora insostituibile.** Perso lui, StepInj non si aggiorna più: il
telefono rifiuta un pacchetto firmato con un'altra chiave, e l'unica via sarebbe
disinstallare e reinstallare. Va tenuto dove si tengono le cose che non si possono
riavere — cioè nel Forziere, non nella cartella dei download. ⚠️ **Rigenerarne uno per
comodità è la cosa da non fare**: costa una disinstallazione a chiunque l'abbia già
installata.

### ⚠️ Il pacchetto si scarica da R2, la scheda resta su Netlify (v1.5.0)

Come in garsal-apps-public: l'APK sta sul bucket R2 **`apk.garsal.men/StepInj-latest.apk`**,
caricato da `scripts/apk-su-r2.sh` (copia di quello di là: cambiandolo là, va cambiato qui),
mentre la scheda `StepInj-latest.json` resta su `garsal-utils.netlify.app/releases/`. In
`Aggiornamento.kt` sono due costanti accanto, `SITO` e `APK`; le due pagine linkano R2.

- ⚠️ **Prima R2, poi il commit**: il commit pubblica la scheda che annuncia la versione, e
  annunciarla prima che il pacchetto sia scaricabile è un aggiornamento che dà 404.
- ⚠️ **L'APK si committa ANCORA in `releases/`**: le StepInj fino alla v1.4.0 la cercano su
  Netlify, e togliendola non potrebbero più aggiornarsi a quella che conosce R2. Si toglie
  quando nessun telefono ha più una versione precedente alla 1.5.0.
- ⚠️ `--remote` e `--cache-control no-cache` nello script **non sono facoltativi**: il
  perché è scritto nello script e nel CLAUDE.md di garsal-apps-public.

### La scheda della build

Il workflow scrive accanto all'APK una `releases/StepInj-latest.json` con **sette
chiavi** (`app`, `version`, `versionCode`, `builtAt`, `commit`, `bytes`, `sha256`), che
`Aggiornamento.kt` legge da **⚙️ → 📱 Versione app**. Serve perché il nome dell'APK è
fisso: da fuori una build vale l'altra, e scaricare quella di ieri è indistinguibile da
un aggiornamento riuscito.

⚠️ **La scheda si aggiorna solo insieme all'APK**: `builtAt` cambia a ogni run, e
commetterla da sola annuncerebbe una build nuova per un pacchetto identico. E
`netlify.toml` la tiene fuori dalla cache, o la pagina annuncerebbe una versione e ne
farebbe scaricare un'altra.

⚠️ **`Aggiornamento.kt` è il gemello** di quelli di garsal-apps (AppSphere nativa, APK
WebView, Smart Blocker, SOS, Spese in giro). Cambiando la forma della scheda in un
workflow, va cambiata **in tutti** — ora anche di là.

⚠️ **`Rilascio.SITO` è `https://garsal-utils.netlify.app`**, il sito di *questo*
repository, e ci deve restare: puntando a quello di garsal-apps
`StepInj-latest.apk` lì non esiste, e il download finirebbe su un 404 che dal
telefono si legge come «la connessione non funziona». Lo stesso indirizzo sta in
`health_privacy_policy_url` nel manifest, e vanno cambiati insieme.

⚠️ **Non aggiungere `material-icons-extended`**: migliaia di icone compilate come
codice Kotlin che senza minificazione finiscono tutte nel DEX — in garsal-apps da sola
aveva portato un APK da 10 a 51 MB, e un pacchetto così si installa male. Il workflow
avvisa oltre i 25 MB, così non può succedere in silenzio.

---

## ⚡ Vai — le tre cose in fila, con un tocco

La **prima scheda**, e quella su cui l'app si apre sempre. Un pulsantone solo, che fa
nell'ordine: **1** accende la posizione finta, **2** aggiunge i passi, **3** apre l'app
scelta. Vive in `RapidoScreen.kt`.

⚠️ **Due cose si scelgono anche qui, ma non sono copie** (v1.6.0): la casella dei
**passi** e la combo della **lista posizioni**. Leggono e scrivono **le stesse
preferenze** delle schede 👟 e 📍 (`ultimi_passi`, `mock_lista_attiva`): cambiate qui si
ritrovano là e viceversa, quindi la verità sullo stesso numero resta una. La casella parte
dall'ultimo numero scritto davvero e **non si salva mentre la si digita** — la salva
`aggiungi()` a inserimento riuscito, come in 👟. La combo è bloccata a mock acceso, come
in 📍. Tutto il resto — secondi, minuti, spunte, app — resta **l'ultima cosa scelta
nelle altre schede**: niente seconde caselle per quelli.

⚠️ **Un passo fallito non ferma gli altri.** Le tre cose sono indipendenti — il mock non
autorizzato non è una ragione per non scrivere i passi — e soprattutto fermarsi al primo
intoppo vorrebbe dire ripremere il pulsante e rifare da capo anche quel che era già
riuscito, cioè **scrivere i passi due volte**. Alla fine la schermata elenca com'è andato
ciascuno, ✅ o ⚠️.

⚠️ **Si aspetta che il mock sia davvero partito prima di aprire l'app**
(`ATTESA_MOCK_MS`, 3 s). `startForegroundService` torna **subito**, mentre i provider
finti li registra il servizio un istante dopo: l'app aperta in quell'istante legge la
posizione **vera** — cioè il mock sembrerebbe non aver funzionato proprio nel giro in cui
serviva, e senza niente che lo spieghi. Se allo scadere non è partito, l'esito riporta il
motivo che il **servizio** ha scritto in `MockStato.messaggio`, non una frase nostra.

⚠️ **L'app si apre per ultima**, e non è un ordine qualunque: aprirla manda StepInj in
secondo piano, e quel che venisse dopo lo farebbe un'app che non è più a schermo.

⚠️ **Un mock già in corso si lascia com'è**: fermarlo e rifarlo partire azzererebbe il
countdown di un giro che sta lavorando, senza che nessuno l'abbia chiesto.

### 👣 La camminata — passi dal percorso ad anello (v1.8.0)

Un interruttore in ⚡ (preferenza `passi_da_percorso`): acceso, la casella non conta e i
passi li scrive la **camminata** (`CamminataService.kt`), un servizio in primo piano
**suo, separato dal mock**. Percorre l'anello della lista attiva a **1,3 m/s** (~4,7 km/h,
~104 passi/min) per i **minuti suoi** (`camminata_minuti`, 10 di partenza) e **ogni 5 s**
scrive i passi interi maturati, con la loro distanza, in una riga che va dalla scrittura
precedente ad adesso. Notifica in corso col totale e il ⏹ Ferma, riepilogo alla fine.

- ⚠️ **È la ragione per cui esiste**: la riga della casella dura al più un minuto
  (`aggiungi()` parte da 60 s prima), e migliaia di passi in un minuto Google Fit li
  scarta come cadenza impossibile — in Health Connect c'erano, in Fit no. ⚠️ La casella
  manuale ha **ancora** la finestra di un minuto.
- ⚠️ **Separata dal mock, di proposito**: il mock dice dove il telefono è, la camminata
  quanti passi si sono fatti. ⚡ Vai le accende insieme, ▶ Cammina la accende da sola, e
  fermarne una non ferma l'altra. Una camminata già in corso si lascia com'è.
- ⚠️ **Velocità fissa e non i «secondi per punto» del mock**: con quelli due punti a
  500 m varrebbero 670 passi in 5 secondi. L'anello serve a dire quanti giri sono, e a
  rifiutare una lista con meno di due coordinate.
- ⚠️ **Una scrittura fallita non perde niente**: i metri restano da scrivere e si sommano
  alla successiva, con la finestra dall'ultima scrittura riuscita; il resto sotto il
  passo intero si porta avanti. I metri seguono l'orologio vero, non i 5 s nominali.
- ⚠️ **I passi della camminata non toccano `ultimi_passi`** (`aggiungi(…, ricorda = false)`).
- ⚠️ **Tipo `specialUse`** (`FOREGROUND_SERVICE_SPECIAL_USE` + la proprietà del sottotipo
  nel manifest), non `health`: quello pretende i permessi dei sensori del corpo.
- ⚠️ **Non verificato**: che Health Connect accetti le scritture con StepInj fuori dallo
  schermo. Se le rifiuta, il messaggio della camminata lo dice.
- 🔋 **A display spento** (v1.10.0, `Sveglia.kt`): camminata e mock tengono un **wake
  lock parziale** per la loro durata più dieci minuti di tetto, e lo lasciano in
  `onDestroy`. ⚠️ Il servizio in primo piano da solo non basta: Android non lo chiude,
  ma il processore dorme e i `delay` scattano al risveglio — passi a blocchi e
  posizione finta che invecchia. In ⚡ il riquadro «A DISPLAY SPENTO» chiede di togliere
  l'ottimizzazione batteria (riletto al ritorno, sparisce quando è fatto) e, su
  Xiaomi/Redmi/POCO, ricorda Avvio automatico, «Nessuna restrizione» e il 🔒 nei recenti.
- La 1.7.0 scriveva i passi a fine giro **dentro il servizio del mock**: tolto dalla
  1.8.0, `MockGpsService` è tornato quello della 1.6.0.

### ⚠️ I permessi si chiedono TUTTI prima, e ogni risposta riprende dal passo dopo

Il giro ha bisogno di tre permessi che possono mancare: posizione (serve al servizio in
primo piano, vedi 📍 MockGps), notifiche, e quelli di Health Connect. Si chiedono **in
fila davanti alla sequenza** e mai a metà: una finestra di sistema aperta durante il giro
può ricreare l'Activity, e la sequenza si fermerebbe lì — **mock acceso e passi mai
scritti**, senza niente a schermo che lo dica.

⚠️ Ogni risposta riprende dal passo **successivo** e mai da capo: ripartendo da `vai()`,
un permesso concesso rilancerebbe una sequenza già eseguita — cioè i passi scritti due
volte. Per la stessa ragione i tre gradini sono `vai()` → `passoPassi()` → `sequenza()`
senza nessuna ricorsione, e i launcher si dichiarano in ordine **inverso** rispetto a
come si usano: in Kotlin una funzione locale si chiama solo dopo essere stata scritta.

---

## 👟 Passi

Correggere i passi della giornata **aggiungendone**, scritti in **Health Connect**.
Vive in `Passi.kt` (il ponte con Health Connect) e `MainActivity.kt` (i tre riquadri:
leggi, aggiungi, disfa).

⚠️ **La casella parte dall'ultimo numero scritto davvero** (preferenza `ultimi_passi`,
`PassiRepository.ultimoNumero`), non vuota: è quasi sempre lo stesso numero, e
riscriverlo ogni volta era il gesto più ripetuto dell'app. Lo scrive `aggiungi()` **dopo
che l'inserimento è riuscito** e non la casella mentre la si digita — il valore di
partenza dev'essere l'ultimo numero *usato*, non l'ultimo abbozzato e poi cancellato. Per
la stessa ragione la casella **non si svuota** dopo l'aggiunta: azzerarla direbbe il
contrario proprio nel punto in cui quel numero si è appena confermato; per ricominciare
da capo c'è il ↺.

⚠️ **La preferenza è una sola per tutta l'app**: la leggono la casella della scheda 👟 e
quella della scheda ⚡. Due preferenze sarebbero due default diversi per la stessa domanda, col pulsantone che
scrive un numero che nella casella non si legge da nessuna parte.

### ⚠️ Health Connect e NON Google Fit, ed è tutto il punto

La vecchia **FitStepsInjector** passava dalle API Android di Google Fit, che vogliono
un login Google, un progetto Cloud, uno scope OAuth e l'impronta SHA-1 della chiave di
firma registrata là. Il **9 settembre 2026** ha smesso di funzionare da un giorno
all'altro con `ApiException: 12500` (`SIGN_IN_FAILED`) **senza che l'APK fosse
cambiata**: il guasto stava tutto dalla parte di Google — consenso, client OAuth o
progetto. Quelle API sono per giunta supportate **solo fino a fine 2026** e le
iscrizioni di nuovi sviluppatori sono chiuse da maggio 2024.

Health Connect non ha niente di tutto questo: è un **permesso di sistema** sul
telefono. Sparisce l'intera famiglia di guasti di cui il 12500 fa parte — e sullo
stesso telefono Health Connect è già in uso, è da lì che «Ti pisasti?» legge le pesate
della Renpho.

⚠️ **Che i passi si vedano dentro l'app Google Fit dipende da lei**, non da noi: Fit
deve avere la sincronizzazione con Health Connect accesa. È l'unica incognita del
passaggio, e non è una cosa che il codice possa garantire.

### Le tre regole che sono la funzionalità

- ⚠️ **Le finestre non si sovrappongono mai.** Ogni aggiunta scrive un `StepsRecord` in
  una finestra che finisce *adesso* e che **non parte mai prima della fine di quella
  scritta l'ultima volta** (preferenza `ultimo_fine_passi`). Due righe sovrapposte non
  sono come due affiancate: chi le legge deve decidere se sommarle o sceglierne una, e
  le due risposte differiscono proprio del numero che si sta cercando di correggere.
- ⚠️ **Il `clientRecordId` è ricavato dalla finestra.** Se la scrittura riesce ma la
  risposta si perde per strada e si ripreme, Health Connect **sostituisce** la riga
  invece di aggiungerne una seconda. Senza, un tocco ripetuto per incertezza
  raddoppierebbe i passi in silenzio.
- ⚠️ **Si può disfare solo quel che si è scritto.** Health Connect non lascia cancellare
  i dati di un'altra app. Quindi da qui i passi si **aggiungono** e si **disfa la
  propria aggiunta** — non si tolgono i passi contati dal telefono o dall'orologio. La
  schermata lo dice **prima** di premere, non dopo aver visto il totale fermo.

### La distanza (v1.6.0)

Ogni aggiunta scrive, **nella stessa `insertRecords`** e nella stessa finestra dei passi,
anche un `DistanceRecord` di passi × `METRI_PER_PASSO` (0,75 m, fisso di proposito: è una
stima, e una casella in più sarebbe un'altra cosa da sbagliare).

- ⚠️ **Una chiamata sola**: `insertRecords` è tutta o niente, quindi non può restare
  scritto uno dei due senza l'altro.
- ⚠️ Il suo `clientRecordId` (`stepinj-dist-<finestra>`) viene dalla **stessa finestra**
  di quello dei passi: ripremendo si sostituisce, non si somma.
- ⚠️ **Il disfa toglie anche la distanza**: una distanza senza i suoi passi sarebbe un
  tragitto fatto senza camminare.
- Il permesso è **solo di scrittura** (`WRITE_DISTANCE`): la distanza non si legge da
  nessuna parte, e cancellare le proprie righe chiede lo stesso permesso di scriverle.
  Sta in `PERMESSI_PASSI`, quindi chi aggiorna se lo vede chiedere al primo uso.

### Altre due cose che non sono dettagli

- 📱 **Dispositivo e modo di registrazione** (v1.11.0): ogni riga (passi e distanza,
  casella e camminata) porta `Metadata.autoRecorded(Device(TYPE_PHONE, "Xiaomi", "13T"))`
  invece di `manualEntry`. ⚠️ L'app di origine resta StepInj, la decide Android. Che Fit
  tratti meglio i passi «automatici» è un'ipotesi da verificare, non un dato.
- ⚠️ **Si legge con `aggregate` e non con `readRecords`**: sommando le righe a mano si
  conterebbero due volte i tratti che due sorgenti hanno registrato insieme (il telefono
  e l'orologio), mentre l'aggregazione applica le priorità fra sorgenti che Health
  Connect già conosce.
- ⚠️ **`Metadata.autoRecorded()`/`manualEntry()` e non il costruttore `Metadata`**: dalla versione 1.1.0
  della libreria quel costruttore **non esiste più**. La dipendenza è fissata a
  `1.1.0-rc01`, la stessa di garsal-apps: cambiarla senza guardare `Passi.kt` rompe la
  scrittura.
- ⚠️ **Il `<queries>` nel manifest non è burocrazia**: senza, da Android 11 l'app non
  vede il pacchetto di Health Connect e `getSdkStatus` risponde «non disponibile» anche
  dove è installato.
- ⚠️ **`health_privacy_policy_url` punta a `privacy.html` di questo repo**, che deve
  esistere davvero: Health Connect quell'indirizzo lo pretende.

---

## 📍 MockGps — la posizione finta

Un elenco di coordinate, quanti secondi stare su ciascuna e per quanti minuti in tutto:
il telefono dice di essere lì, ciclando sull'elenco finché i minuti non finiscono. Vive
in `MockGps.kt` (il motore), `MockGpsService.kt` (il giro) e `MockGpsScreen.kt` (la
schermata).

⚠️ **Sta nella stessa APK dei passi**, come seconda scheda, ed è una scelta dichiarata:
un'APK sola da installare e aggiornare, al prezzo che StepInj chiede anche i permessi
di posizione e che il nome nel cassetto parla di una delle due cose soltanto.

### ⚠️ Il permesso vero non è nel manifest

`ACCESS_MOCK_LOCATION` è una **dichiarazione**, non un'autorizzazione: Android accetta
posizioni finte solo dall'app che l'utente ha scelto in *Opzioni sviluppatore → App per
posizioni fittizie*, e a chiunque altro `addTestProvider` risponde con una
`SecurityException`. Per questo `MockGps.perche()` **prova** ad accendere e spegnere
prima di partire, e quel caso lo riconosce per nome: senza, il mock fallirebbe con un
errore generico e l'app sembrerebbe rotta invece che non autorizzata. La schermata porta
il pulsante che apre quella pagina di impostazioni.

### Le cose che sono la funzionalità

- ⚠️ **Non basta mockare il GPS.** Le app moderne non leggono `GPS_PROVIDER`: chiedono
  la posizione al *fused provider*, che mescola GPS, rete e sensori. Col solo GPS il
  telefono resterebbe dov'è davvero, e sembrerebbe che il mock non funzioni mentre sta
  funzionando su un provider che nessuno guarda. Si fingono tutt'e tre —
  `gps`, `network`, `fused` — **uno per volta e in `runCatching`**, perché su alcuni
  telefoni `fused` non si lascia mockare e fermarsi al primo rifiuto vorrebbe dire
  niente mock nemmeno dove il GPS ci stava.
- ⚠️ **E non basta nemmeno il `fused` di Android** (v1.5.1): Google Maps chiede la
  posizione al fused provider di **Play Services**, che è un altro, e col Wi‑Fi acceso la
  ricalcolava dalle reti vicine — il telefono **ogni tanto tornava alla posizione vera**,
  a schermo acceso e mock in corso. Ora il servizio accende anche la sua modalità mock
  (`setMockMode(true)`, libreria `play-services-location`) e ci scrive la posizione ogni
  secondo; allo stop la **spegne**, o Maps resterebbe fermo sull'ultima posizione finta.
- ⚠️ **La posizione si riscrive ogni secondo, non ogni `secondiPerCoord`.** Una
  posizione finta invecchia: le app la scartano dopo qualche secondo e il sistema
  rimette in giro quella vera, quindi il mock «terrebbe» a scatti. Il passo in secondi
  decide **quando si cambia punto**, non ogni quanto lo si dice.
- ⚠️ **`elapsedRealtimeNanos` non è facoltativo**: dall'API 17 `setTestProviderLocation`
  rifiuta una posizione che non ce l'ha, con una `IllegalArgumentException` che non
  nomina il campo mancante. È il primo posto da guardare se il mock smette di funzionare.
- ⚠️ **Il giro vive in un servizio in primo piano**, non nella schermata: un mock serve
  mentre si usa **un'altra app**, quindi la schermata è per definizione in secondo piano
  — e da lì Android ferma le coroutine quando gli pare. È la stessa ragione per cui in
  SOS il countdown sta nel servizio.
- ⚠️ **Il provider finto va TOLTO e non solo spento** (`removeTestProvider`), e si toglie
  anche in `onDestroy`: lasciandolo registrato il telefono continua a rispondere con
  l'ultima posizione falsa anche ad app aperte dopo — un mock che non si vede più da
  nessuna parte e che nessuno sa come fermare.
- ⚠️ **Il permesso di posizione serve anche a chi non legge la posizione.** Da
  Android 14 un servizio in primo piano di tipo `location` pretende che l'app abbia
  `ACCESS_FINE_LOCATION` **concesso in quel momento**, e `startForeground` risponde
  altrimenti con una `SecurityException`. Nella v1.1.0 il permesso si chiedeva solo per
  «Leggi posizione GPS», mai prima di Avvia: l'app **si chiudeva di colpo** premendo
  Avvia, e dal sintomo non si capiva che il guasto era un permesso — il mock non legge
  niente, quindi nessuno lo cercherebbe lì. Ora la schermata lo chiede prima (e riprende
  da sé l'azione dopo la concessione), e il servizio **intercetta comunque il rifiuto**:
  un permesso si può revocare mentre l'app è aperta, e un'eccezione fuori da
  `onStartCommand` è un crash da cui non si capisce niente.
- ⚠️ **Il tasto Ferma sta anche sulla notifica**: un mock che si spegne solo riaprendo
  l'app è un mock che resta acceso quando ci si dimentica di lui.

### 🚶 A spasso — camminare lungo le strade (v1.12.0)

Si tocca sulla mappa **solo la partenza** e il telefono cammina per le strade vere,
scegliendo **a caso** a ogni incrocio fra le strade nuove. Vive in `Strade.kt` (rete e cammino, Kotlin puro),
`SpassoScreen.kt` (riquadro e mappa) e in `MockGpsService.avviaPasseggiata()`. Sta solo
nella scheda 📍: ⚡ Vai continua a usare l'elenco.

- **Le strade arrivano da Overpass** (OpenStreetMap), entro `RAGGIO_METRI` (1500 m), una
  volta sola alla partenza: poi la rete non serve più. Tre server, a giro per un minuto
  (v1.13.1): sono pubblici, e carichi rispondono 429 o 504.
  ⚠️ `timeout` e `maxsize` nella domanda servono a **farsi accettare**: è da quelli che un
  server carico decide, e senza valgono 180 s e 512 MB.
- **Le zone scaricate restano sul telefono** (`filesDir/strade`, le ultime 20): ripartendo
  entro 500 m si riusano per 30 giorni, e anche scadute se non risponde nessun server.
  ⚠️ Un errore di Overpass può arrivare **con un 200** e la spiegazione in `remark`.
- ⚠️ **Il mock si accende dopo aver scaricato le strade**: prima, senza rete, resterebbe
  una posizione finta che nessuno muove.
- ⚠️ **Torna indietro solo nei vicoli ciechi**, e il bordo della zona è un vicolo cieco.
- **Non ripassa dove è già stato, finché può** (v1.12.1): a ogni incrocio il caso sceglie
  fra le sole strade nuove; finite quelle attorno, va alla nuova più vicina per la via più
  breve (`viaVerso`), senza dietrofront. I vicoli ciechi (`uscita`) vengono per ultimi. La
  memoria vale per una passeggiata. ⚠️ Un marciapiede disegnato a parte in OpenStreetMap
  per la rete è un'altra strada, e si può fare la stessa via due volte.
- ⚠️ **Si parte solo da pezzi di rete lunghi almeno 300 m**: un vialetto staccato da
  tutto vorrebbe dire andare avanti e indietro su venti metri.
- ⚠️ **La velocità è quella della camminata 👣** (`camminata_kmh`), riletta ogni secondo:
  un cursore suo darebbe passi e strada che non tornano. La durata invece è sua
  (`spasso_minuti`). A spasso la 👣 parte **anche senza elenco**.
- **🧭 Il pannello sopra le altre app** (v1.13.0, `Pannello.kt`): N/S/E/O, ↩, ⏸, ■, da
  trascinare e da ridurre a una bolla. Interruttore `spasso_pannello`, permesso
  `SYSTEM_ALERT_WINDOW` concesso a mano. Scrive solo in `MockStato` (`guida`,
  `dietrofront`, `pausa`) e il giro del servizio legge al secondo dopo.
  ⚠️ L'ordine N/S/E/O vale al **prossimo incrocio** — una curva non lo consuma — e vince
  sulle strade già fatte; la strada da cui si arriva non si propone, per quella c'è ↩.
  ⚠️ **⏸ e ■ del pannello comandano anche la 👣**, unica eccezione alla regola che
  fermarne una non ferma l'altra: in pausa i passi continuerebbero da fermi. Per la
  stessa ragione *Ferma* **in pausa** ferma tutt'e due da qualunque parte arrivi.
- **La mappa è osmdroid**, in una finestra sua: dentro la scheda, che scorre, il dito
  sposterebbe la pagina. ⚠️ `userAgentValue` va impostato **prima** di creare la
  `MapView`, o i server delle mattonelle rifiutano e la mappa resta grigia.
- I test stanno in `StradeTest.kt` e girano nella build, prima della firma.

### Le scelte dell'interfaccia

- ⚠️ **Non c'è il pulsante «Usa»** che c'era in SilentMockGPS: le coordinate spuntate
  *sono* quelle che si useranno, e un pulsante che lo confermasse sarebbe una seconda
  verità sulla stessa cosa — il giorno che divergono non si saprebbe quale ha usato il
  giro. **Nessuna spunta = si usano tutte**, che è il caso più frequente e non merita
  una spunta per riga.
- ⚠️ **«Leggi posizione GPS» si rifiuta a mock acceso**: il telefono risponderebbe con
  la posizione **finta**, e salvarla come «dove sono» riempirebbe l'elenco di coordinate
  inventate.
- ⚠️ **Una riga illeggibile torna `null`, non un punto a (0,0)**: lo zero è un posto vero
  — nel golfo di Guinea — e un errore di battitura non deve diventare una coordinata
  plausibile. Si accetta anche la **virgola decimale** (`44,5072 11,3621`), riconosciuta
  dal contarne due senza nessun punto: rifiutarla vorrebbe dire un elenco che non si
  riesce a incollare proprio dal telefono su cui gira l'app.
- **L'elenco sta nelle preferenze del telefono**, non su Supabase: l'app si deve aprire e
  funzionare senza rete, che è il caso in cui un mock serve davvero.
- ⚠️ **Anche i due tempi e le coordinate spuntate stanno lì** (`mock_secondi`,
  `mock_minuti`, `mock_scelti`), dalla v1.3.0. Fino alla v1.2.0 vivevano in un `remember`
  della schermata: si perdevano chiudendo l'app e ogni giro ripartiva da 5 e 5 senza che
  niente lo dicesse. È il pulsantone ⚡ a renderlo un difetto vero — lui la schermata non
  la apre affatto, quindi senza quelle preferenze userebbe tempi che nessuno ha scelto.
  Le chiavi spuntate si rileggono **filtrate su quelle che esistono ancora**: una
  coordinata cancellata lascerebbe una spunta invisibile che restringe il giro.
- ⚠️ **La regola «nessuna spunta = tutte» vive in `MockGps.daUsare()`, un posto solo**, e
  la chiamano tutt'e due i pulsanti: scritta anche nella schermata sarebbero due giri
  diversi il giorno che una delle due cambia, col pulsantone ⚡ che usa coordinate diverse
  da quelle che la scheda 📍 dichiara.

### Liste, modalità modifica e frecce (v1.4.0)

- **Più liste con un nome**, una attiva alla volta (`mock_liste`, `mock_lista_attiva`;
  coordinate e spunte in `mock_punti_<id>` e `mock_scelti_<id>`). La attiva è quella che
  usano sia la scheda 📍 sia il pulsantone ⚡. Si creano vuote o **clonando** le coordinate
  della attiva (non le spunte). ⚠️ La prima lettura **travasa** le vecchie `mock_punti` e
  `mock_scelti` in una lista «Principale»: senza, chi aggiorna perderebbe l'elenco.
- ⚠️ **A mock acceso la lista non si cambia** (né si crea, clona o elimina): il giro usa
  la attiva, e le frecce sposterebbero punti di una lista mentre il telefono gira su
  un'altra. L'ultima lista non si elimina.
- **Modalità modifica** (`mock_modifica`): spenta, niente spunte a schermo e il giro passa
  su **tutte**; accesa, compaiono spunte, Mappa/Cancella/Duplica/Riordina e frecce, e il giro passa sulle
  **spuntate** (nessuna = tutte, **una sola = fermi lì**). ⚠️ Spegnendola le spunte
  **restano scritte**: tornano buone riaccendendola. Anche questa regola sta in `daUsare()`.
- **Le frecce ⬆️⬇️⬅️➡️** spostano le spuntate di `mock_metri` metri (10 di partenza) e le
  **sostituiscono**; le spunte seguono il punto spostato. Uno spostamento che finirebbe su
  una coordinata già in elenco si rifiuta: le spunte vanno per chiave, e due righe uguali
  si muoverebbero sempre insieme.
- **Le frecce stanno a bussola** (v1.5.2): N in alto, O ed E sotto affiancate, S in fondo.
- **📑 Duplica** (v1.5.2) copia ogni spuntata subito sotto di sé, **spostata di 1 m**
  (`MockGps.METRI_DUPLICA`; a nord, o est/sud/ovest se lì c'è già un punto). ⚠️ Non
  identica, per la stessa ragione delle frecce: due righe uguali avrebbero la stessa
  chiave e le spunte non le distinguerebbero. Le spunte restano sugli originali.
- **🔀 Riordina** (v1.5.5) rimette **tutta** la lista nell'ordine del percorso **aperto**
  più corto (non torna al primo), con partenza e arrivo liberi — `MockGps.riordina()`.
  ⚠️ Fino a `MAX_ESATTO` (12) punti è il più corto davvero (Held-Karp); oltre il conto
  esatto raddoppia a ogni punto, e si usa vicino più prossimo + 2-opt, che la schermata
  dichiara «approssimato». Non restituisce mai un ordine più lungo di quello di partenza.
  Le spunte vanno per chiave e restano sui loro punti; a mock acceso vale subito.
- ⚠️ **Cancella e Duplica funzionano anche a mock acceso** (v1.5.3), e **ogni modifica
  della tabella vale subito per il giro in corso** (v1.5.4): aggiungere, spuntare,
  Tutti/Nessuno, frecce, la modalità modifica. Lo fa `aggiornaGiro()`, chiamata da
  `salva()` e `salvaScelte()`, che rimette `MockGps.daUsare()` in `MockStato.punti` senza
  riavviare (che azzererebbe il countdown). Fino alla v1.5.3 l'Avvia fotografava
  l'elenco e un punto aggiunto dopo restava fuori dal giro senza dirlo. Cancellate
  tutte, il servizio si ferma da sé.
- ⚠️ **Lo spostamento vale subito anche a mock acceso**: il servizio rilegge le coordinate
  da `MockStato.punti` **a ogni secondo**, e la schermata le sostituisce lì. Riavviare il
  giro per applicarle azzererebbe il countdown.

---

## 🚀 Apri — la scorciatoia a un'app installata

Si sceglie un'app fra quelle che hanno un'icona nel cassetto, la scelta resta, e il
pulsante la apre. Vive in `Scorciatoia.kt` e `ScorciatoiaScreen.kt`.

⚠️ **Apre e basta, e non è una limitazione da togliere.** Non fa partire niente prima
né dopo — non i passi, non la posizione finta: è un collegamento, non una sequenza.
Attaccarci davanti altre azioni la trasformerebbe in un'altra cosa, e la schermata lo
scrive in fondo perché sia chiaro anche a chi la apre fra un anno.

⚠️ **La sequenza esiste, ma è la scheda ⚡** (v1.3.0), che riusa `Scorciatoia.apri()`
come terzo passo. Sono due gesti diversi e restano due pulsanti diversi: chi vuole solo
aprire l'app non deve trovarsi i passi scritti e il mock acceso, e chi vuole il giro
intero non deve fare tre tocchi in tre schede.

- ⚠️ **Il `<queries>` nel manifest è la ragione per cui l'elenco non è vuoto.** Da
  Android 11 un'app non vede i pacchetti installati se non dichiara cosa cerca, e senza
  quel blocco l'elenco torna praticamente vuoto — **non con un errore**, con un elenco
  corto che sembra un telefono senza app. Si dichiara l'`<intent>` MAIN/LAUNCHER e non
  `QUERY_ALL_PACKAGES`, che chiederebbe di vedere *tutto* per una cosa che ha bisogno
  di vedere solo ciò che si può aprire.
- ⚠️ **L'elenco è troncato a 40 righe e NON è una `LazyColumn`**: la schermata scorre
  già tutta, e una lista pigra dentro un contenitore che scorre riceve un'altezza
  infinita — Compose non la disegna, si chiude con un'eccezione. Duecento righe
  disegnate insieme costerebbero, quindi si tagliano e **lo si dice**: chi cerca un'app
  in fondo all'alfabeto la trova col filtro.
- ⚠️ **Un'app disinstallata non cancella la scelta**: resta scritta e la schermata dice
  che non risulta più installata. Toglierla da sé butterebbe via in silenzio una scelta
  fatta apposta, che torna buona il giorno che l'app viene reinstallata.
- ⚠️ **«Non installata» e «non si apre» sono due messaggi diversi**: un pacchetto può
  esserci e non avere nessuna schermata da aprire (servizi, app di sistema senza icona),
  e un solo «non ha funzionato» manderebbe a cercare il guasto dalla parte sbagliata.
- **L'elenco si legge una volta sola**, all'apertura: leggere l'etichetta di duecento
  app costa, e rifarlo a ogni carattere digitato renderebbe la ricerca a scatti.

---

## I secret da configurare (Settings → Secrets and variables → Actions)

⚠️ **I loro VALORI non stanno in nessun file di questo repository**, e non è una
dimenticanza: `comandi.html` è pubblicata su `garsal-utils.netlify.app` senza login e
il repository è pubblico, quindi una password scritta lì la legge chiunque — e
cancellarla dopo non basterebbe, perché resterebbe nella cronologia di git finché
qualcuno non riscrive la storia del repo. La Guida dice **quali** sono e dove si
mettono; i valori stanno nel Forziere, col file `stepinj.keystore`.


| Secret | Serve a | Senza |
|---|---|---|
| `KEYSTORE_BASE64` | Firmare l'APK | La build **si ferma e lo dice** |
| `KEYSTORE_PASSWORD` | idem | idem |
| `KEY_ALIAS` | idem | idem |
| `KEY_PASSWORD` | idem | idem |
| `CLOUDFLARE_API_TOKEN` | Caricare l'APK su R2 (*Workers R2 Storage: Edit*) | Il passo su R2 fallisce, run rosso, niente pubblicato |
| `CLOUDFLARE_ACCOUNT_ID` | idem | idem |
| `SUPABASE_ACCESS_TOKEN` | Migration ed Edge Function | Servono solo quando ci saranno |
| `SUPABASE_DEV_PROJECT_REF` | Il progetto dev per i branch `dev/**` | `deploy-dev.yml` lo dice e si ferma |

⚠️ **I quattro della firma NON sono quelli di garsal-apps**: StepInj ha un keystore
suo (vedi sopra). E **non si rileggono da GitHub** — un secret si scrive e basta —
quindi l'unica copia dei loro valori è quella che sta fuori di qui: il file
`stepinj.keystore` e la sua password. Perduta quella, si perde la possibilità di
aggiornare l'app.

---

## Regola obbligatoria — Modifiche a tabelle o campi JSON

**Prima** di modificare la struttura di una tabella Supabase o di un campo JSON/JSONB
esistente, avvisare esplicitamente l'utente e attendere conferma. Se il codice ha
bisogno di un campo che non esiste, **proporre la migration e non inventare campi**.
