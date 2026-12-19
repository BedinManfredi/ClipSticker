# Design token

Valori base dell'interfaccia. **Regola:** nelle schermate non si scrivono mai colori, misure o font a mano; si usano solo i token (in codice: `ui/theme/`).

## Colori

| Ruolo | Chiaro | Scuro | Uso |
|---|---|---|---|
| `primary` | `#2347FF` | `#3D5CFF` | Fondo del pulsante principale, elementi pieni, cornice in selezione |
| `accent` | `#2347FF` | `#8FA3FF` | Testi, link, icone e bordi blu (nel tema scuro serve un blu più chiaro per la leggibilità) |
| `onPrimary` | `#FFFFFF` | `#FFFFFF` | Testo sopra `primary` |
| `primaryContainer` | `#EEF1FF` | `#1B2348` | Fondi tenui: miniature, illustrazioni |
| `background` | `#FAFAF7` | `#0F1014` | Fondo delle schermate |
| `surface` | `#FFFFFF` | `#181A20` | Card, righe di lista, schede |
| `outline` | `#E4E4DE` | `#2A2D36` | Bordi sottili e separatori |
| `onBackground` | `#111111` | `#F4F4F1` | Testo principale |
| `onSurfaceVariant` | `#45453F` | `#A9ABB3` | Testo secondario e descrizioni |
| `recording` | `#FF5A5F` | `#FF5A5F` | Solo stato di registrazione (pallino, cornice, contatore) |
| `danger` | `#C62828` | `#FF8A80` | Solo azioni che buttano via qualcosa per sempre ("Scarta") |

- Entrambe le versioni sono approvate nei mockup (17/12/2026).
- Il testo deve avere contrasto almeno 4,5:1 sul suo fondo.

## Tema

- Predefinito: **segue il sistema** (chiaro/scuro).
- Nelle impostazioni: selettore a tre opzioni **Sistema / Chiaro / Scuro**.
- Niente colori dinamici di Android.

## Tipografia

Font unico: **Manrope** (pesi 500, 700, 800), incluso nell'app.

| Stile | Dimensione | Peso | Uso |
|---|---|---|---|
| `display` | 34 sp | 800 | Titolo grande della home |
| `headline` | 28 sp | 800 | Titolo di schermata (primo avvio, anteprima) |
| `title` | 18 sp | 800 | Titolo di sezione o di card |
| `body` | 16 sp | 500 | Testo normale |
| `bodySmall` | 14 sp | 500 | Testo secondario, dettagli |
| `label` | 17 sp | 700 | Testo dei pulsanti |

Titoli con interlinea stretta (≈1,1) e spaziatura lettere leggermente negativa; testo con interlinea 1,5.

## Spaziature

Griglia da **8**: ogni spazio è un multiplo di 8 (4 ammesso solo per micro-distanze).

| Token | Valore | Uso |
|---|---|---|
| `xs` | 4 dp | Tra icona e testo vicini |
| `s` | 8 dp | Tra elementi della stessa riga o lista |
| `m` | 16 dp | Padding interno di card e pulsanti |
| `l` | 24 dp | Margine delle schermate e distanza tra sezioni |
| `xl` | 32 dp | Stacchi grandi |

## Forme

| Elemento | Raggio |
|---|---|
| Card, schede, illustrazioni | 12 dp |
| Pulsanti, miniature piccole, barra dell'overlay | 8 dp |
| Pallini e maniglie | cerchio |

## Elevazione e bordi

- **Niente ombre.** La separazione si fa con bordi da 1 dp (`outline`) e con il contrasto tra `background` e `surface`.

## Icone

- A linea, spessore uniforme (2 dp su griglia 24), angoli arrotondati.
- Dimensione 24 dp; area di tocco minima 48 dp.
- Mai emoji o caratteri speciali al posto delle icone.

## Animazioni

- Brevi e discrete: 150–250 ms, curva standard.
- Niente rimbalzi, niente animazioni decorative.
- Rispettare l'impostazione di sistema "rimuovi animazioni".
