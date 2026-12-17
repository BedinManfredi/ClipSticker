# ClipSticker — guida per chi sviluppa (persone e AI)

App Android che registra **solo un'area dello schermo** ed esporta la clip come **video MP4** o come **sticker animato WhatsApp**.
Progetto personale di Manfredi Bedin. Repo: `BedinManfredi/ClipSticker` (pubblico).

Leggere questo file per intero prima di qualsiasi modifica, poi il documento di `docs/` pertinente.

## Documentazione

| File | Quando leggerlo |
|---|---|
| `docs/STATO.md` | Sempre: stato attuale, cosa è verificato sul telefono, backlog |
| `docs/dev/ARCHITETTURA.md` | Qualsiasi modifica al codice: componenti, flussi, thread, file |
| `docs/dev/STICKER_WHATSAPP.md` | Sticker, WebP, pacchetti, ContentProvider, limiti WhatsApp |
| `docs/dev/RELEASE.md` | Build, CI, firma, versioni, installazione |

## Stack

- Kotlin 2.0, Jetpack Compose (Material 3), AGP 8.7, Gradle 8.11 (wrapper)
- `minSdk 29` (Android 10), `targetSdk/compileSdk 35`
- Nessuna libreria nativa: registrazione con `MediaProjection` + OpenGL ES 2 + `MediaCodec`, WebP animato assemblato in Kotlin
- Package / applicationId: `com.bedinmanfredi.clipsticker`

## Struttura

```
app/src/main/java/com/bedinmanfredi/clipsticker/   tutto il codice (package unico)
app/src/main/res/                                  icone vettoriali, stringhe
.github/workflows/build.yml                        build + Release a ogni push su main
docs/                                              documentazione (vedi sopra)
firma/                                             chiave di firma locale — gitignorata, MAI committare
```

## Regole di lavoro

- **Lingua:** italiano per testi UI, commenti, commit e documenti.
- **Branch:** si lavora direttamente su `main`. Non creare branch.
- **Piano prima di eseguire:** per lavori non banali Fase 1 (piano, domande) → conferma → Fase 2 (esecuzione).
- **Debugging:** niente fix speculativi. Prima si isola la causa insieme (log, codice, comportamento sul telefono), poi si corregge.
- **Commit e test manuali** a lavoro finito, non tra uno step e l'altro.
- **File temporanei** (piani .md in root, script di prova, test creati solo per verificare): vanno rimossi a fine lavoro.
- **Build:** non esiste build locale obbligatoria; la verifica di compilazione è la GitHub Action. Ogni push su `main` che tocca codice pubblica una Release installabile (i soli `.md` e `docs/` non avviano la build): non pushare codice che non si vuole distribuire.
- **Aggiornare `docs/STATO.md`** a fine di ogni lavoro (cosa è cambiato, cosa resta da verificare sul telefono).
- **Aggiornare i doc `docs/dev/`** quando cambia un flusso, un limite o una convenzione descritta lì.

## Comandi

```
./gradlew assembleDebug        build locale (serve Android SDK / Android Studio)
./gradlew assembleRelease      release: firmata con firma/ se le variabili CLIPSTICKER_* sono impostate, altrimenti con la chiave debug
```
