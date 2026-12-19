# Build, release e installazione

## CI

`.github/workflows/build.yml`:

- **A ogni push su `main`** che non tocchi solo `.md` o `docs/`: compila (`./gradlew assembleRelease`) come controllo. Non pubblica niente.
- **Avvio manuale** (GitHub → Actions → Build APK → Run workflow): compila e pubblica una Release `build-<numero run>` con `OpenSticker.apk`, marcata come latest.

Link fisso all'ultima versione:
`https://github.com/BedinManfredi/OpenSticker/releases/latest/download/OpenSticker.apk`

## Versioni

`versionCode` = numero della run GitHub (`GITHUB_RUN_NUMBER`), `versionName` = `0.1.<run>`. In locale vale 1.

## Firma

- Chiave: `firma/clipsticker-release.jks`, alias `clipsticker` (nome di prima della rinomina dell'app: file e alias non si cambiano), password in `firma/keystore.properties`. La cartella è gitignorata e non va mai committata.
- Secret del repo: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Gli aggiornamenti si installano sopra la versione esistente solo se firmati con la stessa chiave: perderla significa far disinstallare l'app a tutti.
- Senza variabili `OPENSTICKER_*` la release viene firmata con la chiave debug (utile solo in locale).

## Installazione sul telefono

1. Scaricare l'APK dal link sopra e consentire l'installazione dall'app di origine (browser, file manager).
2. Il permesso **Mostra sopra altre app** è bloccato per le app installate fuori dal Play Store: Impostazioni → App → OpenSticker → menu ⋮ → **Consenti impostazioni con limitazioni**, poi attivare il permesso.
3. Riquadro tendina: pulsante nell'app (Android 13+) oppure matita delle Impostazioni rapide → trascinare OpenSticker tra i riquadri attivi.

## Avviso di versione nuova (provvisorio)

Finché l'app si distribuisce da GitHub non c'è aggiornamento automatico. All'avvio, e ogni volta che si torna sull'app (al massimo una volta ogni 2 minuti, per stare lontani dal limite di circa 60 richieste all'ora di GitHub), la home chiede a GitHub l'ultima Release (`data/UpdateRepository.kt`): se il numero del tag `build-<N>` è maggiore del `versionCode` installato, mostra un pop-up "C'è una versione nuova" con **Scarica** (apre il link dell'APK nel browser) e **Più tardi** (nasconde quella versione fino al prossimo avvio; una versione ancora più nuova ricompare subito). Così una Release pubblicata con l'app già aperta si vede senza chiuderla. L'installazione resta manuale. Il controllo fallisce in silenzio se non c'è rete.

Vincoli da non rompere: il tag della Release deve restare `build-<N>` con N = `versionCode` (entrambi il numero della run), e il file deve chiamarsi `OpenSticker.apk`.

**Regola:** questa logica esiste solo finché l'app non è su uno store pubblico. Il giorno della pubblicazione sullo store si rimuovono `UpdateRepository`, il pop-up nella home, le stringhe `update_*` e il permesso `INTERNET` (agli aggiornamenti pensa lo store).

## Distribuzione futura

Per ora solo GitHub Releases, a scopo di test. Alternative valutate: pagina di download propria (immediata) o Play Store (25 $ una tantum; per account nuovi serve un test chiuso con almeno 12 tester per 14 giorni).

## Segnalazioni degli errori (Sentry)

Dopo un arresto, al riavvio l'app offre "Invia segnalazione": con un tocco manda a Sentry il punto dell'errore, la versione dell'app, la versione di Android e il modello del telefono. Niente contenuti dello schermo, niente dati personali, niente invii automatici.

- Progetto Sentry: organizzazione `manfredibedin`, progetto `open-sticker` (regione UE). L'indirizzo del progetto (DSN) sta in `app/build.gradle.kts` e finisce in `BuildConfig.SENTRY_DSN`: non è un segreto, permette solo di inviare segnalazioni ed è fatto per stare dentro le app. Si può sostituire con la variabile `OPENSTICKER_SENTRY_DSN`. Con un DSN vuoto il pulsante di invio non compare e resta solo "Copia dettagli".
- Non si usa la libreria di Sentry: `CrashRepository.send()` fa una richiesta all'indirizzo `/api/<progetto>/envelope/`. Così l'APK non cresce e non c'è raccolta automatica.
- Piano gratuito di Sentry: basta e avanza, perché parte una segnalazione solo quando qualcuno tocca il pulsante.
- Se l'app va su uno store, i crash li raccoglie la console dello store: si può valutare di togliere questo pezzo insieme all'avviso di versione nuova.
