# Architettura

## Flusso principale

```
Riquadro tendina (ClipTileService) ─┐
Pulsante in MainActivity ───────────┴─> ProjectionRequestActivity (trasparente)
                                          │ consenso MediaProjection (Android 14+: schermo intero forzato)
                                          v
                                    RecorderService (foreground, type mediaProjection)
                                          │ mostra OverlayController (selezione area)
                                          │ ● → ScreenCropRecorder (crop live → MP4)
                                          │ ■ → chiude, apre PreviewActivity
                                          v
                                    PreviewActivity: Salva video | Crea sticker (StickerMaker)
                                          v
                                    StickerStore (file) ← StickerContentProvider (letto da WhatsApp)
```

## File

| File | Ruolo |
|---|---|
| `MainActivity.kt` | Home: permessi (overlay, notifiche), avvio, aggiunta riquadro tendina (API 33+), pacchetti sticker, elenco registrazioni |
| `ClipTileService.kt` | Riquadro Impostazioni rapide: avvia, oppure Stop/Annulla se una sessione è attiva |
| `ProjectionRequestActivity.kt` | Chiede il consenso alla cattura e avvia `RecorderService`. Senza permesso overlay rimanda alla home |
| `RecorderService.kt` | Macchina a stati `IDLE → SELECTING → RECORDING → FINISHING → IDLE`; notifica fissa; apre l'anteprima a fine registrazione |
| `OverlayController.kt` | Tre finestre overlay: cornice (non toccabile, alpha 0.8), barra comandi ✥ ●/■ ✕, maniglia ⤡ |
| `ScreenCropRecorder.kt` | VirtualDisplay → SurfaceTexture (OES) → shader che ritaglia → superficie dell'encoder H.264 → MediaMuxer |
| `PreviewActivity.kt` | Riproduzione, salvataggio in galleria, scelta della finestra sticker (max 10 s), generazione |
| `StickerMaker.kt` | Estrae fotogrammi, adatta a 512×512, prova combinazioni fps/qualità fino a stare sotto 500 KB |
| `AnimatedWebp.kt` | Assembla il WebP animato (VP8X + ANIM + ANMF) dai WebP statici dell'encoder di sistema |
| `StickerStore.kt` | Pacchetti su disco: `filesDir/stickers/packN/sNNN.webp` + `tray.png` |
| `StickerContentProvider.kt` | Contratto WhatsApp per leggere pacchetti e file |
| `WhatsApp.kt` | Intent `ENABLE_STICKER_PACK` e lettura dell'esito |
| `Recordings.kt` | MP4 in `filesDir/recordings`, durata, copia in `Movies/ClipSticker` via MediaStore |
| `Theme.kt` | Tema Material 3 (colori dinamici da Android 12) |

## Punti delicati

- **Coordinate.** Overlay e cattura usano entrambi coordinate schermo reali (`Display.getRealMetrics`). Le finestre overlay hanno `FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS` e cutout `ALWAYS`. Verificato allineato sul telefono di Manfredi (build-1). La rotazione non è gestita: si assume verticale.
- **Crop nello shader.** `uCrop = (left/W, 1 - bottom/H, width/W, height/H)`: le coordinate texture hanno origine in basso a sinistra, poi si applica la matrice della SurfaceTexture.
- **Riquadro durante la registrazione.** Si può spostare (il recorder legge `OverlayController.rect` a ogni fotogramma, oggetto sostituito e mai modificato), non ridimensionare: la dimensione è bloccata a multipli di 16 all'avvio.
- **La cornice è fuori dall'area registrata**, quindi non compare nel video. La barra comandi finisce dentro l'area solo se non c'è spazio né sopra né sotto.
- **Tocchi passanti (Android 12+).** La finestra cornice ha `alpha = 0.8`: sopra quella soglia Android blocca i tocchi verso l'app sottostante.
- **Una sola cattura per consenso.** Da Android 14 un token MediaProjection permette un solo `createVirtualDisplay`: ogni registrazione richiede un nuovo consenso.
- **Avvio dell'anteprima dal servizio.** Consentito perché l'app ha il permesso overlay e una finestra overlay visibile: l'activity va avviata **prima** di rimuovere gli overlay. C'è comunque una notifica di riserva "Registrazione pronta".
- **Fotogrammi.** VirtualDisplay produce fotogrammi solo quando lo schermo cambia; i timestamp sono reali, quindi le pause restano pause.
- **Audio.** Non registrato.

---

# Architettura obiettivo (decisa il 17/12/2026, da applicare)

Quanto sopra descrive il codice **com'è oggi**: un package unico, con la logica dentro le schermate. La struttura decisa è questa; il refactor è in backlog.

## Strati (MVVM)

Non c'è un server: gli strati vivono tutti nel dispositivo.

| Strato | Ruolo | Paragone web |
|---|---|---|
| **Screen** (Compose) | Disegna lo stato e inoltra gli eventi. Nessuna logica | Componenti |
| **ViewModel** | Tiene lo stato della schermata (`UiState`), riceve gli eventi, chiama i repository | Store |
| **Repository** | Legge e scrive i dati sul dispositivo (file, MediaStore, preferenze) | Back-end / API |
| **Service** | Codice che gira senza schermate aperte: la registrazione | — |

Lo stato scende (ViewModel → Screen), gli eventi salgono (Screen → ViewModel). Le schermate non toccano mai file o API di sistema direttamente.

## Package per funzionalità

```
com.bedinmanfredi.clipsticker
├── recording/     service, overlay, recorder (crop live), tile, richiesta consenso
├── sticker/       creazione sticker, WebP animato, pacchetti, provider WhatsApp
├── home/          HomeScreen + HomeViewModel
├── preview/       PreviewScreen + PreviewViewModel
├── onboarding/    primo avvio e tour
├── settings/      tema, rivedi il tour
├── data/          repository condivisi (registrazioni, preferenze)
└── ui/
    ├── theme/     token: colori, tipografia, spaziature, forme
    └── components/ componenti riutilizzabili (vedi docs/design/COMPONENTI.md)
```

## Regole

- Una funzionalità non importa le schermate di un'altra; ciò che è condiviso sta in `data/` o `ui/`.
- L'overlay non è Compose (sono View in finestre di sistema): usa comunque gli stessi token.
- Preferenze (tema, primo avvio completato) in DataStore.
