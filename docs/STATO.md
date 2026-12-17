# Stato del progetto

_Ultimo aggiornamento: 17/12/2026 — tutti e 6 i passi compilati, da provare sul telefono_

## Fatto e verificato sul telefono

- Installazione da GitHub Release (con sblocco "impostazioni con limitazioni" per il permesso overlay).
- Riquadro nella tendina aggiunto dalla matita delle Impostazioni rapide.
- Registrazione dell'area selezionata: il video corrisponde esattamente al riquadro.
- Creazione sticker: clip da 8,5 s → 421 KB, 10 fps, salvato nel pacchetto "ClipSticker".
- Aggiunta del pacchetto a WhatsApp: gli sticker compaiono, animazione e qualità buone, area rispettata.

## Deciso, non ancora applicato al codice

Il 17/12/2026 sono state fissate tutte le regole del progetto (vedi `docs/design/` e `docs/dev/`): identità minimal con blu cobalto, Manrope, griglia da 8, componenti, primo avvio a passi, tour interno, lessico, architettura MVVM per funzionalità, codice in inglese, interfaccia in italiano e inglese, ktlint. Approvati anche tema scuro, anteprima, impostazioni e schermata dimostrativa del tour. Applicato finora (tutto compilato dalla Action, niente ancora provato sul telefono):

1. Refactor: package per funzionalità, MVVM, codice in inglese, testi nelle risorse in italiano e inglese.
2. Token: palette fissa chiara/scura, Manrope, spaziature, forme.
3. Componenti e nuove schermate: home, anteprima, impostazioni con selettore del tema.
4. Overlay: barra unica con icone, cornice blu/rossa, contatore dei secondi.
5. Primo avvio a passi e tour guidato dentro l'app (con schermata dimostrativa della cornice).
6. ktlint nella CI.
7. Avviso di versione nuova all'avvio (provvisorio, finché non c'è uno store).

Scostamenti dai mockup, da confermare:

- Home: icona impostazioni in alto a destra; card per i permessi mancanti; "Elimina" spostato nell'anteprima (icona cestino).
- Anteprima: la striscia del tratto è a tinta unita, senza fotogrammi; dopo la creazione il messaggio compare in una card con "Aggiungi / aggiorna in WhatsApp".
- Impostazioni: il riquadro nella tendina mostra sempre "Aggiungi" (Android non dice se è già aggiunto).
- Primo avvio: nel passo del riquadro c'è in più il suggerimento per allargarlo se si vede solo l'icona.
- Tour: 3 passi (Registra, cornice, pacchetto); la schermata dimostrativa è un disegno, non è provabile col dito.

## Da verificare

Dopo il refactor (l'app deve comportarsi come prima):

- [ ] Giro completo: tendina → cornice → registra → ferma → anteprima → Salva video e Crea sticker → WhatsApp.
- [ ] Gli sticker e le registrazioni creati con la build-1 ci sono ancora.
- [ ] Con il telefono in inglese i testi escono in inglese.
- [ ] Colori blu cobalto e font Manrope, in chiaro e in scuro; selettore del tema nelle impostazioni.
- [ ] Home: miniature di sticker e registrazioni.
- [ ] Anteprima: finestra blu trascinabile su una registrazione più lunga di 10 s; elimina registrazione.
- [ ] Overlay: barra con icone, cornice blu poi rossa, contatore, maniglia.
- [ ] Primo avvio: compare al primo lancio dopo l'aggiornamento, salta i permessi già concessi, non ricompare dopo "Tutto pronto".
- [ ] Avviso di versione nuova: con una Release più recente pubblicata, all'avvio compare il pop-up e "Scarica" apre il download.
- [ ] Tour: parte dopo il primo avvio, anello sul pulsante giusto, scheda leggibile; "Rivedi il tour" dalle impostazioni.

Già aperti:

- [ ] Aggiornamento automatico del pacchetto in WhatsApp dopo nuovi sticker.
- [ ] Spostamento del riquadro durante la registrazione.
- [ ] Salva video in galleria.
- [ ] Pulsante "Aggiungi il riquadro alla tendina" (non ha funzionato al primo tentativo: verificare se compare il popup).
- [ ] Tempo di generazione dello sticker su clip lunghe.

## Note

- **Privacy:** l'app ora usa internet, ma solo per chiedere a GitHub qual è l'ultima versione. Non invia dati.

- **Riquadro nella tendina senza testo (Pixel 8):** non è un difetto dell'app. In "Modifica riquadri" il riquadro ClipSticker entra in formato piccolo (solo icona); allargandolo da lì compare il testo (verificato). Il primo avvio lo spiega.

## Backlog

| Priorità | Voce |
|---|---|
| Media | Sticker con audio: WhatsApp li supporta, ma da capire se un'app esterna può fornirli; oggi non registriamo audio |
| Media | Ridurre l'APK (~18 MB): minify/R8 e shrink delle risorse |
| Media | Distribuzione semplice per tutti (pagina di download o Play Store) |
| Media | Rilevamento automatico durante la registrazione: trovare video/GIF sullo schermo (zone in movimento) e proporre i riquadri già pronti |
| Media | Taglio automatico del loop: capire dove la GIF ricomincia e tenere un solo giro, senza doppioni nello sticker |
| Bassa | Eliminare singoli sticker da un pacchetto |
| Bassa | Tracking automatico dell'elemento durante lo scroll |
| Bassa | Scontorno del soggetto negli sticker |
| Bassa | Gestione della rotazione orizzontale |
