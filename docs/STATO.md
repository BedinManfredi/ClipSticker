# Stato del progetto

_Ultimo aggiornamento: 17/12/2026 — build-1_

## Fatto e verificato sul telefono

- Installazione da GitHub Release (con sblocco "impostazioni con limitazioni" per il permesso overlay).
- Riquadro nella tendina aggiunto dalla matita delle Impostazioni rapide.
- Registrazione dell'area selezionata: il video corrisponde esattamente al riquadro.
- Creazione sticker: clip da 8,5 s → 421 KB, 10 fps, salvato nel pacchetto "ClipSticker".
- Aggiunta del pacchetto a WhatsApp: gli sticker compaiono, animazione e qualità buone, area rispettata.

## Deciso, non ancora applicato al codice

Il 17/12/2026 sono state fissate tutte le regole del progetto (vedi `docs/design/` e `docs/dev/`): identità minimal con blu cobalto, Manrope, griglia da 8, componenti, primo avvio a passi, tour interno, lessico, architettura MVVM per funzionalità, codice in inglese, interfaccia in italiano e inglese, ktlint. Il codice attuale (build-1) **non le rispetta ancora**.

## Da verificare

- [ ] Aggiornamento automatico del pacchetto in WhatsApp dopo nuovi sticker.
- [ ] Spostamento del riquadro durante la registrazione.
- [ ] Salva video in galleria.
- [ ] Pulsante "Aggiungi il riquadro alla tendina" (non ha funzionato al primo tentativo: verificare se compare il popup).
- [ ] Tempo di generazione dello sticker su clip lunghe.
- [ ] Riquadro nella tendina: su Pixel 8 mostra solo l'icona, senza testo. Causa non ancora isolata (ipotesi: riquadro aggiunto in formato piccolo).

## Backlog

| Priorità | Voce |
|---|---|
| Alta | Applicare le regole al codice, in ordine: 1) refactor in package + MVVM e stringhe nelle risorse (it/en), 2) tema e token, 3) componenti e nuove schermate (home, anteprima, impostazioni), 4) nuovo overlay, 5) primo avvio e tour, 6) ktlint nella CI |
| Alta | Validare la palette scura (oggi solo proposta in `DESIGN_TOKENS.md`) e i mockup di anteprima, impostazioni e schermata dimostrativa del tour |
| Media | Sticker con audio: WhatsApp li supporta, ma da capire se un'app esterna può fornirli; oggi non registriamo audio |
| Media | Ridurre l'APK (~18 MB): minify/R8 e shrink delle risorse |
| Media | Distribuzione semplice per tutti (pagina di download o Play Store) |
| Media | Rilevamento automatico durante la registrazione: trovare video/GIF sullo schermo (zone in movimento) e proporre i riquadri già pronti |
| Media | Taglio automatico del loop: capire dove la GIF ricomincia e tenere un solo giro, senza doppioni nello sticker |
| Bassa | Eliminare singoli sticker da un pacchetto |
| Bassa | Tracking automatico dell'elemento durante lo scroll |
| Bassa | Scontorno del soggetto negli sticker |
| Bassa | Gestione della rotazione orizzontale |
