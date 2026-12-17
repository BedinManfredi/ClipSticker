# Stato del progetto

_Ultimo aggiornamento: 17/12/2026 — refactor (passo 1) in attesa di build e prova_

## Fatto e verificato sul telefono

- Installazione da GitHub Release (con sblocco "impostazioni con limitazioni" per il permesso overlay).
- Riquadro nella tendina aggiunto dalla matita delle Impostazioni rapide.
- Registrazione dell'area selezionata: il video corrisponde esattamente al riquadro.
- Creazione sticker: clip da 8,5 s → 421 KB, 10 fps, salvato nel pacchetto "ClipSticker".
- Aggiunta del pacchetto a WhatsApp: gli sticker compaiono, animazione e qualità buone, area rispettata.

## Deciso, non ancora applicato al codice

Il 17/12/2026 sono state fissate tutte le regole del progetto (vedi `docs/design/` e `docs/dev/`): identità minimal con blu cobalto, Manrope, griglia da 8, componenti, primo avvio a passi, tour interno, lessico, architettura MVVM per funzionalità, codice in inglese, interfaccia in italiano e inglese, ktlint. Approvati anche tema scuro, anteprima, impostazioni e schermata dimostrativa del tour. Applicato finora: passo 1 (package per funzionalità, MVVM, codice in inglese, testi nelle risorse in italiano e inglese) e passo 2 (token: palette fissa chiara/scura, Manrope, spaziature, forme). Componenti, nuove schermate, selettore del tema, overlay, primo avvio e ktlint sono ancora da fare.

## Da verificare

Dopo il refactor (l'app deve comportarsi come prima):

- [ ] La build passa (il refactor non è stato compilato in locale).
- [ ] Giro completo: tendina → cornice → registra → ferma → anteprima → Salva video e Crea sticker → WhatsApp.
- [ ] Gli sticker e le registrazioni creati con la build-1 ci sono ancora.
- [ ] Con il telefono in inglese i testi escono in inglese.
- [ ] Colori blu cobalto e font Manrope visibili, in chiaro e in scuro (seguendo il tema del telefono).

Già aperti:

- [ ] Aggiornamento automatico del pacchetto in WhatsApp dopo nuovi sticker.
- [ ] Spostamento del riquadro durante la registrazione.
- [ ] Salva video in galleria.
- [ ] Pulsante "Aggiungi il riquadro alla tendina" (non ha funzionato al primo tentativo: verificare se compare il popup).
- [ ] Tempo di generazione dello sticker su clip lunghe.

## Note

- **Riquadro nella tendina senza testo (Pixel 8):** non è un difetto dell'app. Nella schermata "Modifica riquadri" il riquadro ClipSticker è in formato piccolo (solo icona), gli altri in formato largo (icona e testo). Si allarga da lì. Da capire se un'app può chiedere il formato largo: per ora lo spieghiamo nel primo avvio.

## Backlog

| Priorità | Voce |
|---|---|
| Alta | Applicare le regole al codice, in ordine: ~~1) refactor~~ fatto, ~~2) tema e token~~ fatto, 3) componenti e nuove schermate (home, anteprima, impostazioni), 4) nuovo overlay, 5) primo avvio e tour, 6) ktlint nella CI |
| Media | Sticker con audio: WhatsApp li supporta, ma da capire se un'app esterna può fornirli; oggi non registriamo audio |
| Media | Ridurre l'APK (~18 MB): minify/R8 e shrink delle risorse |
| Media | Distribuzione semplice per tutti (pagina di download o Play Store) |
| Media | Rilevamento automatico durante la registrazione: trovare video/GIF sullo schermo (zone in movimento) e proporre i riquadri già pronti |
| Media | Taglio automatico del loop: capire dove la GIF ricomincia e tenere un solo giro, senza doppioni nello sticker |
| Bassa | Eliminare singoli sticker da un pacchetto |
| Bassa | Tracking automatico dell'elemento durante lo scroll |
| Bassa | Scontorno del soggetto negli sticker |
| Bassa | Gestione della rotazione orizzontale |
