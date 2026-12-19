# Architettura

## Flusso principale

```
Riquadro tendina (RecordTileService) ─┐
Pulsante in "Registra" ─────────────┴─> ProjectionRequestActivity (trasparente)
                                          │ consenso MediaProjection (Android 14+: schermo intero forzato)
                                          v
                                    RecorderService (foreground, type mediaProjection)
                                          │ mostra OverlayController (selezione area)
                                          │ AreaDetector guarda lo schermo e propone le aree in movimento
                                          │ ● → ScreenCropRecorder (crop live → MP4), eredita la cattura da AreaDetector
                                          │ ■ → chiude, apre PreviewActivity
                                          v
                                    PreviewActivity: LoopDetector (un giro) | Salva video | Crea sticker (StickerMaker)
                                          v
                                    StickerPackRepository (file) ← StickerContentProvider (letto da WhatsApp)
```

## Strati (MVVM)

Non c'è un server: gli strati vivono tutti nel dispositivo.

| Strato | Ruolo | Paragone web |
|---|---|---|
| **Screen** (Compose) | Disegna lo stato e inoltra gli eventi. Nessuna logica | Componenti |
| **ViewModel** | Tiene lo stato della schermata (`XxxUiState`, `StateFlow`), riceve gli eventi, chiama i repository | Store |
| **Repository** | Legge e scrive i dati sul dispositivo (file, MediaStore) | Back-end / API |
| **Service** | Codice che gira senza schermate aperte: la registrazione | — |

Lo stato scende (ViewModel → Screen), gli eventi salgono (Screen → ViewModel). I messaggi per l'utente viaggiano come `UiText` (id di risorsa + argomenti), mai come testo.

## Package e file

Radice: `com.bedinmanfredi.opensticker`

| Percorso | Ruolo |
|---|---|
| `MainActivity.kt`, `MainScreen.kt` | Radice: barra in basso con le tre sezioni (Registra, Sticker, Registrazioni); sopra tutto apre primo avvio, tour e avviso di versione nuova |
| `home/HomeScreen.kt`, `HomeViewModel.kt`, `RecordingRow.kt` | Sezione Registra: avvio registrazione, permessi mancanti, ultima registrazione. `HomeViewModel` tiene anche lo stato condiviso della radice (primo avvio, tour, aggiornamento) |
| `packs/PacksScreen.kt`, `PacksViewModel.kt` | Sezione Sticker: elenco dei pacchetti, "Nuovo pacchetto", aggiunta a WhatsApp |
| `packs/PackActivity.kt`, `PackScreen.kt`, `PackViewModel.kt` | Un pacchetto: griglia degli sticker, rinomina, elimina sticker (pressione lunga), elimina pacchetto. L'id arriva dal `SavedStateHandle` |
| `recordings/RecordingsScreen.kt`, `RecordingsViewModel.kt` | Sezione Registrazioni: elenco, apri in anteprima, elimina (anche la copia in galleria) |
| `preview/PreviewActivity.kt`, `PreviewScreen.kt`, `PreviewViewModel.kt` | Anteprima di una cattura: striscia con finestra trascinabile per il tratto (max 10 s), "Un giro / Tratto libero" se il video si ripete, pacchetto dello sticker con "Cambia", Scarta (cancella), Salva video. Ogni cattura ha il suo `PreviewViewModel` (chiave = percorso, percorso passato come argomento del `SavedStateHandle`), così le modifiche restano spostandosi tra le catture |
| `preview/PreviewBatchViewModel.kt`, `PreviewBatchScreen.kt` | Le catture prese insieme: quale si vede, "Avanti", la pagina finale "Pronti da creare" con il pacchetto di ognuna, e la creazione di tutti gli sticker uno dopo l'altro (`PreviewViewModel.makeSticker`). Una cattura sola è una serie da uno: "Crea sticker" crea subito |
| `recording/RecordTileService.kt` | Riquadro nella tendina: avvia, oppure Stop/Annulla se una sessione è attiva |
| `recording/ProjectionRequestActivity.kt` | Chiede il consenso alla cattura e avvia `RecorderService` |
| `recording/RecorderService.kt` | Macchina a stati `IDLE → SELECTING → RECORDING → FINISHING → IDLE`; notifica fissa; apre l'anteprima |
| `recording/OverlayController.kt` | Due modalità (a mano / Auto, vedi UX.md). A mano, tre finestre overlay: cornice (non toccabile, alpha 0.8; blu in selezione, rossa in registrazione), barra unica con icone e contatore dei secondi, maniglia. Colori fissi presi dai token chiari |
| `recording/AreaDetector.kt` | Durante la scelta dell'area cattura lo schermo in un `ImageReader` e cerca i rettangoli che continuano a cambiare (video, GIF). Poi cede la cattura al registratore |
| (foto) | `OverlayController` → `RecorderService.onPhotoClicked` → `AreaDetector.capture`: l'overlay si nasconde, si aspetta lo schermo pulito, si ritaglia l'area dall'ultima schermata e la si salva come PNG tra le registrazioni; poi si apre l'anteprima |
| `recording/ScreenCropRecorder.kt` | VirtualDisplay (ereditato da `AreaDetector`, o creato se manca) → SurfaceTexture (OES) → shader che ritaglia → encoder H.264 → MediaMuxer |
| `recording/PlaybackAudioEncoder.kt` | Audio in riproduzione sul telefono (non il microfono) → AAC, scritto nello stesso MP4 dal recorder |
| `preview/SoundControls.kt`, `MicRecorder.kt` | Traccia audio dell'anteprima (suono della registrazione, oppure onda ingrandita di un suono portato dall'utente), pannello "Cambia suono", registrazione col microfono |
| `preview/NewStickerActivity.kt`, `NewStickerScreen.kt` | "Crea da galleria": anteprima ancora vuota; il video o la foto scelti vengono copiati tra le registrazioni (`RecordingRepository.importMedia`) e si apre l'anteprima normale |
| `sticker/Framing.kt` | Inquadratura dello sticker: ingrandimento e spostamento del video o della foto nel quadrato; usata uguale dall'anteprima (texture del video, immagine) e da `StickerMaker` |
| `sticker/RecordingAudio.kt` | Legge la traccia audio di una registrazione: onda per l'anteprima, campioni del tratto per lo sticker |
| `sticker/StickerSound.kt`, `OggOpus.kt` | Suono dello sticker: Opus mono in un file Ogg `.opus` (vedi STICKER_WHATSAPP.md) |
| `sticker/StickerMaker.kt` | Estrae fotogrammi, adatta a 512×512, prova fps/qualità fino a stare sotto 500 KB. Errori come `StickerException(Reason)` |
| `sticker/AnimatedWebp.kt` | Assembla il WebP animato dai WebP statici dell'encoder di sistema |
| `sticker/LoopDetector.kt` | Capisce se la registrazione si ripete e quanto dura un giro (vedi STICKER_WHATSAPP.md) |
| `sticker/StickerPackRepository.kt` | Pacchetti su disco: `filesDir/stickers/packN/sNNN.webp` + `tray.png` + `pack.json` (nome e versione). Crea, rinomina, elimina pacchetti e singoli sticker |
| `sticker/StickerContentProvider.kt` | Contratto WhatsApp per leggere pacchetti e file |
| `sticker/WhatsApp.kt` | Intent `ENABLE_STICKER_PACK` e lettura dell'esito |
| `settings/SettingsActivity.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt` | Impostazioni: tema Sistema/Chiaro/Scuro, stato di permessi e riquadro nella tendina, rivedi il tour, versione |
| `onboarding/OnboardingActivity.kt`, `OnboardingScreen.kt`, `OnboardingViewModel.kt` | Primo avvio: un permesso per passo (sopra le altre app, notifiche, riquadro), saltando quelli già soddisfatti. La home lo apre finché non è completato |
| `onboarding/FrameDemoScreen.kt` | Passo del tour che spiega la cornice su una cattura finta |
| `data/RecordingRepository.kt` | MP4 in `filesDir/recordings`, durata, miniatura, copia in `Movies/OpenSticker`. Accanto al video salvato in galleria resta un file `<nome>.saved` con l'indirizzo della copia, per poterla eliminare |
| `OpenStickerApp.kt`, `data/CrashRepository.kt` | Se l'app si chiude per un errore, i dettagli (versione, telefono, traccia) vengono salvati in `filesDir/last_crash.txt` e, come segnalazione per Sentry, in `last_crash.json`; al riavvio un pop-up offre "Invia segnalazione" e "Copia dettagli". Niente parte da solo. L'invio è una richiesta HTTP diretta all'indirizzo del progetto Sentry (nessuna libreria): vedi RELEASE.md. Vale per tutto il processo, servizio di registrazione compreso |
| `data/UpdateRepository.kt` | Controllo dell'ultima Release su GitHub (provvisorio, vedi RELEASE.md) |
| `data/SettingsRepository.kt` | Preferenze in DataStore: tema, primo avvio completato, tour completato, ultimo pacchetto usato |
| `ui/UiText.kt` | Messaggio per l'utente come risorsa |
| `ui/components/` | Componenti riutilizzabili: `Buttons.kt` (primario, secondario, testo, pallino), `Surfaces.kt` (card, intestazione di sezione, riga), `Controls.kt` (icona-azione, intestazione di schermata, selettore a segmenti, avanzamento), `FileImage.kt` (miniature caricate fuori dal thread principale), `Spotlight.kt` (scheda del tour con elemento illuminato), `Dialog.kt` (pop-up, anche con campo di testo), `BottomBar.kt` (barra delle sezioni) |
| `ui/theme/Color.kt`, `Type.kt`, `Dimens.kt`, `Theme.kt` | Token del design system: palette chiara/scura (`AppTheme.colors`), stili di testo Manrope (`AppType`), `Spacing`, `AppShapes`, `Sizes`. Gli stessi valori alimentano anche il tema Material. `AppTheme.kt`: `AppTheme`, radice di ogni activity, applica il tema scelto nelle impostazioni |

Testi: `res/values/strings.xml` (inglese, riserva) e `res/values-it/strings.xml` (italiano).

## Dipendenze aggiunte

- `lifecycle-viewmodel-compose`: ViewModel nelle schermate Compose.
- `datastore-preferences`: preferenze dell'utente (tema).

## Regole

- Una funzionalità non importa le schermate di un'altra; ciò che è condiviso sta in `data/` o `ui/`.
- Le schermate non toccano mai file o API di sistema per i dati: passano dal ViewModel. Restano nella schermata solo le azioni di interfaccia (aprire un'activity, lanciare una richiesta di permesso).
- L'overlay non è Compose (sono View in finestre di sistema).
- Nessuna iniezione delle dipendenze: i repository si creano con il `Context` dove servono.

## Tour

Parte sulla sezione Registra quando il primo avvio è completato e il tour no (`HomeViewModel.tourStep`): pulsante Registra → schermata dimostrativa della cornice → voce "Sticker" della barra in basso. I bersagli comunicano la propria posizione con `onGloballyPositioned`. "Rivedi il tour" nelle impostazioni azzera il flag.

## Punti delicati

- **Coordinate.** Overlay e cattura usano entrambi coordinate schermo reali (`Display.getRealMetrics`). Le finestre overlay hanno `FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS` e cutout `ALWAYS`. Verificato allineato sul telefono di Manfredi (build-1). La rotazione non è gestita: si assume verticale.
- **Crop nello shader.** `uCrop = (left/W, 1 - bottom/H, width/W, height/H)`: le coordinate texture hanno origine in basso a sinistra, poi si applica la matrice della SurfaceTexture.
- **Riquadro durante la registrazione.** Si può spostare (il recorder legge `OverlayController.rect` a ogni fotogramma, oggetto sostituito e mai modificato), non ridimensionare: la dimensione è bloccata a multipli di 16 all'avvio.
- **La cornice è fuori dall'area registrata**, quindi non compare nel video. La barra comandi finisce dentro l'area solo se non c'è spazio né sopra né sotto.
- **Tocchi passanti (Android 12+).** Vale anche per il velo delle aree trovate, che è una finestra non toccabile con `alpha = 0.8`; l'etichetta al centro è una finestra a parte, toccabile. La finestra cornice ha `alpha = 0.8`: sopra quella soglia Android blocca i tocchi verso l'app sottostante.
- **Una sola cattura per consenso.** Da Android 14 un token MediaProjection permette un solo `createVirtualDisplay`: ogni registrazione richiede un nuovo consenso. Per questo, se la cattura l'ha già avviata `AreaDetector`, il registratore la riusa cambiandole la superficie (`VirtualDisplay.setSurface`); altrimenti la crea da sé.
- **Timer nella barra di stato.** Da Android 15 il sistema mostra accanto all'ora un indicatore di condivisione schermo: solo l'icona dopo il consenso, con il timer che scorre da quando la cattura parte davvero. Non è controllabile dall'app. Per non far scorrere il timer mentre si sta solo posizionando la cornice, `AreaDetector` avvia la cattura al primo tocco su "Auto", non all'apertura della cornice (nella 0.1.12–0.1.18 partiva subito). Conseguenza: le aree in movimento si conoscono solo dopo che la cattura ha guardato lo schermo per un paio di secondi; al primo "Auto" si trovano quindi le immagini (GIF comprese) su sfondo uniforme, i video su sfondi non uniformi dal secondo tocco.
- **Aree trovate (modalità Auto).** `AreaDetector` fa due cose. (1) Per tutta la scelta dell'area conta le celle (12 px) che cambiano: lo schermo fermo viene catturato identico, quindi in finestre da 1,2 s una cella è "in movimento" con almeno 3 cambi; le celle vicine diventano rettangoli; si scartano quelli piccoli, poco pieni o grandi più del 60% dello schermo (scorrimento); valgono quando due finestre di fila concordano. Se l'overlay si muove si riparte da capo. (2) Al tocco di "Auto" (`findNow`) l'overlay si nasconde e, 350 ms dopo, sull'ultima schermata vista — quindi senza overlay — si cercano le immagini ferme: colore di sfondo = il più frequente (almeno il 25% dello schermo), blocchi di celle diverse dallo sfondo che siano rettangoli quasi pieni (80%), con dettaglio dentro (30% delle celle) e lato di almeno 64 dp; così restano fuori testo, avatar, icone e pannelli a tinta unita. Se così non si trova nessuna immagine (sfondo non uniforme: tipico di un'immagine aperta a tutto schermo sopra la pagina sfocata, dove aloni e immagine diventano un blocco unico non rettangolare), si cercano le immagini **dalla cornice** (`findFramedPictures`): due lati verticali e due orizzontali dritti e netti (salto di luminosità di almeno 60 sulla somma RGB, nitido per almeno il 60% del lato, buchi fino a ~100 px tollerati), con dettaglio dentro; i bordi trovati sono già quelli giusti e non passano dall'adattamento. Questa seconda ricerca non parte mai quando la prima trova qualcosa, quindi i casi già coperti non cambiano. Se anche questa non trova niente c'è un terzo passaggio, `findPictures(faint = true)`: la stessa ricerca a blocchi ma con soglie molto più basse (differenza dal fondo 8, dettaglio 8%) e il colore esatto del fondo, per i disegni in riquadri chiarissimi; trova anche schede e pannelli, per questo è l'ultima risorsa. **Più aree insieme**: `ScreenCropRecorder` riceve una lista di `Target` (dimensione, file, ritaglio) e per ogni fotogramma disegna ogni ritaglio nel suo codificatore (stesso contesto EGL, una superficie per codificatore, un muxer per file, stessa traccia audio scritta in tutti); `AreaDetector.capture` ritaglia più aree dallo stesso scatto; i file di un gruppo si chiamano `clip_<data>_<n>` e l'anteprima riceve `EXTRA_BATCH` con tutti i percorsi. Immagini e aree in movimento vengono poi adattate ai bordi veri (si allargano o stringono finché ogni lato tocca sfondo piatto) e unite. Con le aree a schermo (`watchPage`) si controlla se la pagina sotto si muove: lo schermo è diviso in blocchi da 15 celle e uno scorrimento si riconosce perché cambia qualcosa in più del 30% dei blocchi nello stesso momento, fuori dalle aree mostrate (un video cambia solo i suoi blocchi: con la soglia "1,5% dello schermo" della 0.1.22 bastava una GIF non coperta per far lampeggiare le aree); allora le aree si tolgono e si ricercano con `findNow(whenStill = true)`, che rilegge ogni 250 ms finché due letture concordano. Due letture "concordano" entro 4 px. Dopo tre aggiornamenti ravvicinati di fila le aree si mostrano più di rado (attesa di 1,2 s in più), ma la pagina resta sempre sorvegliata: nella 0.1.22 dopo tre si smetteva del tutto, e bastava uno scorrimento lungo per non aggiornare più. Lo stesso segnale azzera le aree in movimento ricordate. Se, con le aree a schermo, viene notato un video che non è tra quelle (serve un paio di secondi di osservazione: tipico degli sticker ritagliati, che non sono rettangoli pieni e quindi non risultano come immagini), le aree si aggiornano una volta. Leggere lo schermo con l'overlay sopra dava bordi sbagliati (0.1.16: la barra copriva il bordo alto della GIF e l'area saliva fino al testo sopra).
- **Avvio dell'anteprima dal servizio.** Consentito perché l'app ha il permesso overlay e una finestra overlay visibile: l'activity va avviata **prima** di rimuovere gli overlay. C'è comunque una notifica di riserva "Registrazione pronta".
- **Fotogrammi.** VirtualDisplay produce fotogrammi solo quando lo schermo cambia; i timestamp sono reali, quindi le pause restano pause.
- **Audio.** Non registrato.

