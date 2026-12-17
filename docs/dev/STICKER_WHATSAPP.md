# Sticker WhatsApp

## Limiti WhatsApp (sticker animati)

| Vincolo | Valore |
|---|---|
| Formato | WebP animato, 512×512 |
| Peso | ≤ 500 KB |
| Durata | ≤ 10 s, ogni fotogramma ≥ 8 ms |
| Icona pacchetto | PNG 96×96, ≤ 50 KB |
| Sticker per pacchetto | da 3 a 30; un pacchetto animato contiene solo sticker animati |

Al 31° sticker `StickerPackRepository` apre `pack2` ("ClipSticker 2"), e così via.

## Generazione (`StickerMaker`)

1. Fotogrammi estratti a 12 fps con `MediaMetadataRetriever.getScaledFrameAtTime(OPTION_CLOSEST)`, ridotti dentro 512×512 e tenuti in RGB_565 per risparmiare memoria (`largeHeap` attivo).
2. Ogni fotogramma viene centrato su tela 512×512 trasparente e compresso con l'encoder WebP di sistema.
3. Tentativi `(fps, qualità)`: 12/75, 12/55, 10/45, 10/35, 8/30, 6/25, 5/15. Il primo sotto 500 KB vince.
4. La durata di ogni fotogramma è `durata / numero fotogrammi` arrotondata per difetto, così il totale non supera mai la finestra scelta.

Dato reale (build-1): clip di 8,5 s → 421 KB a 10 fps.

`OPTION_CLOSEST` decodifica dall'ultimo keyframe a ogni richiesta: l'encoder registra con un keyframe al secondo. Se la generazione risultasse lenta, è il primo punto da ottimizzare (decodifica sequenziale con `MediaCodec`).

## WebP animato (`AnimatedWebp`)

Android non ha un encoder WebP animato. Si comprime ogni fotogramma come WebP statico, si estraggono i chunk `ALPH` + `VP8 `/`VP8L` e si incapsulano in chunk `ANMF` (posizione 0,0, nessun blending), preceduti da `VP8X` (flag animazione + alpha) e `ANIM` (sfondo trasparente, loop infinito).

## Contratto con WhatsApp

Authority: `com.bedinmanfredi.clipsticker.stickers`, provider esportato con `readPermission="com.whatsapp.sticker.READ"`.

| URI | Contenuto |
|---|---|
| `metadata` | tutti i pacchetti |
| `metadata/<id>` | un pacchetto |
| `stickers/<id>` | file dello sticker + emoji (`🎬,😂`) |
| `stickers_asset/<id>/<file>` | il file (`.webp` o `tray.png`) |

- `image_data_version` = numero di sticker nel pacchetto: cambia a ogni aggiunta e WhatsApp ricarica il pacchetto.
- `animated_sticker_pack = 1`, `whatsapp_will_not_cache_stickers = 0`.
- Aggiunta: intent `com.whatsapp.intent.action.ENABLE_STICKER_PACK` con `sticker_pack_id`, `sticker_pack_authority`, `sticker_pack_name`. Se è installato un solo WhatsApp (normale o Business) l'intent punta a quello.
- Se WhatsApp rifiuta il pacchetto restituisce `validation_error` nel risultato: viene mostrato all'utente.
