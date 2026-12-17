# Sticker WhatsApp

## Limiti WhatsApp (sticker animati)

| Vincolo | Valore |
|---|---|
| Formato | WebP animato, 512×512 |
| Peso | ≤ 500 KB |
| Durata | ≤ 10 s, ogni fotogramma ≥ 8 ms |
| Icona pacchetto | PNG 96×96, ≤ 50 KB |
| Sticker per pacchetto | da 3 a 30; un pacchetto animato contiene solo sticker animati |

Al 31° sticker `StickerPackRepository` apre `pack2` ("OpenSticker 2"), e così via.

## Generazione (`StickerMaker`)

1. Fotogrammi estratti a 12 fps con `MediaMetadataRetriever.getScaledFrameAtTime(OPTION_CLOSEST)`, ridotti dentro 512×512 e tenuti in RGB_565 per risparmiare memoria (`largeHeap` attivo).
2. Ogni fotogramma viene centrato su tela 512×512 trasparente e compresso con l'encoder WebP di sistema.
3. Tentativi `(fps, qualità)`: 12/75, 12/55, 10/45, 10/35, 8/30, 6/25, 5/15. Il primo sotto 500 KB vince.
4. La durata di ogni fotogramma è `durata / numero fotogrammi` arrotondata per difetto, così il totale non supera mai la finestra scelta.

Dato reale (build-1): clip di 8,5 s → 421 KB a 10 fps.

`OPTION_CLOSEST` decodifica dall'ultimo keyframe a ogni richiesta: l'encoder registra con un keyframe al secondo. Se la generazione risultasse lenta, è il primo punto da ottimizzare (decodifica sequenziale con `MediaCodec`).

## Sticker fermi (da foto)

Il pulsante foto dell'overlay salva un PNG dell'area; "Crea sticker" lo adatta e lo centra su una tela trasparente 512×512 e lo salva in WebP sotto i 100 KB (limite WhatsApp per gli sticker fermi), provando qualità da 90 a 20.

WhatsApp non accetta pacchetti misti: tutti animati o tutti fermi. Il tipo del pacchetto (`animated` in `pack.json`) lo decide il primo sticker aggiunto; un pacchetto vuoto accetta entrambi, e torna vuoto (senza tipo, senza icona) se gli si tolgono tutti gli sticker. "In quale pacchetto?" mostra solo i pacchetti compatibili. Al contratto arriva come `animated_sticker_pack` 1 o 0. I pacchetti creati prima di questa distinzione sono animati.

## Un giro solo (`LoopDetector`)

Una GIF registrata per più di un giro darebbe uno sticker "doppio". All'apertura dell'anteprima la registrazione (primi 20 s) viene decodificata e ogni fotogramma ridotto a una griglia 16×16 di luminosità, ricampionata ogni 40 ms. Si confronta la registrazione con sé stessa spostata nel tempo: il periodo è il primo spostamento (da 0,4 s) a cui la differenza scende sotto il 35% di quella tipica, dopo essere davvero salita. I multipli del periodo servono ad affinarlo. Niente giro se il video è fermo, non si ripete, o se la parte che si sovrappone è meno del 40%.

Se un giro c'è, l'anteprima passa a "Un giro" (tratto lungo esattamente un periodo, spostabile); "Tratto libero" torna al comportamento normale. La logica è stata provata solo in simulazione, non ancora su registrazioni vere.

## WebP animato (`AnimatedWebp`)

Android non ha un encoder WebP animato. Si comprime ogni fotogramma come WebP statico, si estraggono i chunk `ALPH` + `VP8 `/`VP8L` e si incapsulano in chunk `ANMF` (posizione 0,0, nessun blending), preceduti da `VP8X` (flag animazione + alpha) e `ANIM` (sfondo trasparente, loop infinito).

## Contratto con WhatsApp

Authority: `com.bedinmanfredi.opensticker.stickers`, provider esportato con `readPermission="com.whatsapp.sticker.READ"`.

| URI | Contenuto |
|---|---|
| `metadata` | tutti i pacchetti |
| `metadata/<id>` | un pacchetto |
| `stickers/<id>` | file dello sticker + emoji (`🎬,😂`) |
| `stickers_asset/<id>/<file>` | il file (`.webp` o `tray.png`) |

- `image_data_version` = versione del pacchetto in `pack.json`: aumenta a ogni sticker aggiunto o tolto e a ogni rinomina, così WhatsApp ricarica il pacchetto. (Con il solo numero di sticker, togliere e aggiungere avrebbe ridato lo stesso valore.)
- Pacchetti: ognuno ha un nome scelto dall'utente (max 40 caratteri). L'id (`packN`) non cambia mai, nemmeno rinominando. Un pacchetto eliminato qui resta in WhatsApp finché non lo si toglie da lì: il pop-up di conferma lo dice. Da verificare se WhatsApp aggiorna da solo il nome dopo una rinomina.
- `animated_sticker_pack = 1`, `whatsapp_will_not_cache_stickers = 0`.
- Aggiunta: intent `com.whatsapp.intent.action.ENABLE_STICKER_PACK` con `sticker_pack_id`, `sticker_pack_authority`, `sticker_pack_name`. Se è installato un solo WhatsApp (normale o Business) l'intent punta a quello.
- Se WhatsApp rifiuta il pacchetto restituisce `validation_error` nel risultato: viene mostrato all'utente.
