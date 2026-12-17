# Convenzioni di codice

## Lingua

| Cosa | Lingua |
|---|---|
| Codice: classi, funzioni, variabili, **commenti**, log | Inglese |
| Testi dell'interfaccia | Italiano e inglese, nelle risorse |
| Documenti di sviluppo (`AGENTS.md`, `docs/`) | Italiano |
| `README.md` | Inglese, con link a `README.it.md` |
| Messaggi di commit | Italiano |

## Testi dell'interfaccia

- **Nessuna stringa visibile all'utente scritta nel codice.** Sempre `stringResource(R.string.…)` / `getString(…)`.
- `res/values/strings.xml` = inglese (lingua di riserva per tutte le altre lingue).
- `res/values-it/strings.xml` = italiano.
- L'app segue la lingua del telefono. Ogni chiave nuova va aggiunta in entrambi i file nello stesso commit.
- Nomi delle chiavi: `schermata_elemento` in inglese, es. `home_record_button`, `preview_error_sticker_too_heavy`.
- Vale anche per notifiche, riquadro nella tendina, overlay e descrizioni di accessibilità.

## Kotlin

- Stile ufficiale Kotlin, verificato da **ktlint** nella CI (vedi `PROCESSO.md`).
- Un file per classe principale; nome del file = nome della classe.
- Composable: `PascalCase`, parametro `modifier` come primo opzionale; le schermate si chiamano `XxxScreen`, i ViewModel `XxxViewModel`, lo stato `XxxUiState`.
- Niente numeri magici nell'interfaccia: colori, misure e font arrivano dai token (`ui/theme/`).
- Commenti solo dove spiegano il *perché* (vincoli di Android, di WhatsApp, scelte non ovvie).
- Eccezioni: si catturano dove si può fare qualcosa di utile; verso l'utente arrivano come messaggi nel formato di `docs/design/UX.md`, mai come testo dell'eccezione.

## Dipendenze

Si aggiunge una libreria solo se serve davvero e non c'è un'alternativa ragionevole nel framework. Niente NDK. Ogni nuova dipendenza va motivata in `ARCHITETTURA.md`.

## Nomi

Niente nome dell'app nei nomi di classi, componenti o file: prefisso neutro `App` per ciò che è del design system (`AppTheme`, `AppCard`…), nomi descrittivi per il resto (`RecordTileService`). Il nome dell'app compare solo dove serve davvero: identificativo, testi, documenti.
