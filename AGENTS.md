# OpenSticker — guida per chi sviluppa (persone e AI)

App Android che registra **solo un'area dello schermo** ed esporta la clip come **video MP4** o come **sticker animato WhatsApp**.
Progetto personale di Manfredi Bedin. Repo: `BedinManfredi/OpenSticker` (pubblico).

Leggere questo file per intero prima di qualsiasi modifica, poi il documento di `docs/` pertinente.

## Documentazione

| File | Quando leggerlo |
|---|---|
| `docs/STATO.md` | Sempre: stato attuale, cosa è verificato sul telefono, backlog |
| `docs/dev/ARCHITETTURA.md` | Qualsiasi modifica al codice: com'è oggi e architettura obiettivo (MVVM, package per funzionalità) |
| `docs/dev/CONVENZIONI.md` | Prima di scrivere codice: lingua, stringhe, stile Kotlin, dipendenze |
| `docs/dev/PROCESSO.md` | Flusso di lavoro, git, CI, checklist di fine lavoro |
| `docs/design/IDENTITA.md` | Carattere dell'app e principi guida |
| `docs/design/DESIGN_TOKENS.md` | Qualsiasi lavoro di interfaccia: colori, font, spaziature, forme |
| `docs/design/COMPONENTI.md` | Prima di creare o stilare un elemento dell'interfaccia |
| `docs/design/UX.md` | Flussi, primo avvio, tour, testi e lessico, errori |
| `docs/dev/STICKER_WHATSAPP.md` | Sticker, WebP, pacchetti, ContentProvider, limiti WhatsApp |
| `docs/dev/RELEASE.md` | Build, CI, firma, versioni, installazione |

## Stack

- Kotlin 2.0, Jetpack Compose (Material 3), AGP 8.7, Gradle 8.11 (wrapper)
- `minSdk 29` (Android 10), `targetSdk/compileSdk 35`
- Nessuna libreria nativa: registrazione con `MediaProjection` + OpenGL ES 2 + `MediaCodec`, WebP animato assemblato in Kotlin
- Package / applicationId: `com.bedinmanfredi.opensticker`

## Struttura

```
app/src/main/java/com/bedinmanfredi/opensticker/   codice, un package per funzionalità (vedi ARCHITETTURA.md)
app/src/main/res/                                  icone vettoriali, stringhe
.github/workflows/build.yml                        controllo a ogni push su main; Release con avvio manuale
docs/                                              documentazione (vedi sopra)
firma/                                             chiave di firma locale — gitignorata, MAI committare
```

## Regole di lavoro

- **Lingua:** codice e commenti in inglese; testi dell'interfaccia nelle risorse, in italiano e inglese; documenti di sviluppo e commit in italiano; `README.md` in inglese con `README.it.md`. Dettagli in `docs/dev/CONVENZIONI.md`.
- **Interfaccia:** solo token e componenti del design system (`docs/design/`). Prima il mockup, poi il codice.
- **Branch:** si lavora direttamente su `main`. Non creare branch.
- **Piano prima di eseguire:** per lavori non banali Fase 1 (piano, domande) → conferma → Fase 2 (esecuzione).
- **Debugging:** niente fix speculativi. Prima si isola la causa insieme (log, codice, comportamento sul telefono), poi si corregge.
- **Commit e test manuali** a lavoro finito, non tra uno step e l'altro.
- **File temporanei** (piani .md in root, script di prova, test creati solo per verificare): vanno rimossi a fine lavoro.
- **Build:** la verifica di compilazione è la GitHub Action, che gira a ogni push su `main` che tocca codice. La Release installabile si pubblica solo avviando la Action a mano (vedi `docs/dev/RELEASE.md`).
- **Avviso di versione nuova:** esiste solo finché l'app si distribuisce da GitHub. Quando va su uno store pubblico si rimuove, insieme al permesso `INTERNET` (vedi `docs/dev/RELEASE.md`).
- **Aggiornare `docs/STATO.md`** a fine di ogni lavoro (cosa è cambiato, cosa resta da verificare sul telefono).
- **Aggiornare i doc `docs/dev/`** quando cambia un flusso, un limite o una convenzione descritta lì.

## Comandi

```
./gradlew assembleDebug        build locale (serve Android SDK / Android Studio)
./gradlew assembleRelease      release: firmata con firma/ se le variabili OPENSTICKER_* sono impostate, altrimenti con la chiave debug
```
