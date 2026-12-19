# UX: flussi, testi, errori

## Schermate

| Schermata | Azione principale |
|---|---|
| Primo avvio (3 passi + fine) | Concedere il permesso del passo |
| Registra (sezione iniziale) | Registra un'area |
| Sticker | Aprire un pacchetto; "Nuovo pacchetto" |
| Pacchetto | Aggiungi a WhatsApp; rinomina, elimina sticker (pressione lunga), elimina pacchetto |
| Registrazioni | Aprire una registrazione; eliminarla |
| Overlay di selezione (sopra le altre app) | Registra / ferma |
| Anteprima | Crea sticker (primario); Salva video (secondario) |
| Impostazioni | — (tema, stato della configurazione con i passi rimandati, rivedi il tour, lingua) |

## Anteprima

Video in alto; sotto, "Tratto per lo sticker": una striscia con i fotogrammi della registrazione e un tratto bordato di blu (massimo 10 s, minimo mezzo secondo). Il tratto si trascina per spostarlo e si allunga o accorcia tirando le due maniglie blu ai lati; quello che resta fuori è velato. Un cursore blu con bordo chiaro, più sottile delle maniglie, scorre sulla striscia e mostra a che punto è la riproduzione. Allungare o accorciare un giro passa a "Tratto libero". (Aggiunto il 17/12/2026 senza mockup: prima non si capiva che il tratto si potesse muovere, e non si poteva allargare.) Il video salvato resta sempre intero.

Se il video si ripete compare il selettore "Un giro / Tratto libero", già su "Un giro": lo sticker usa un giro esatto, così non esce doppio.

**Suono** (mockup "C · Traccia audio", scelto il 17/12/2026): se la registrazione ha audio, sotto la striscia dei fotogrammi c'è la traccia audio: a sinistra il pulsante altoparlante (blu = acceso, è lo stato di partenza), a destra l'onda, blu dentro il tratto scelto e grigia fuori; da spento è tutta grigia e l'anteprima si riproduce muta. Sotto, una riga dice cosa succede ("Suono acceso: lo sticker suona quando lo tocchi in chat"). Se la registrazione non ha audio la traccia non compare. Fuori dal mockup: nel pacchetto, gli sticker con suono hanno un piccolo altoparlante in basso a sinistra.

**Cambia suono** (mockup "Suono dello sticker", 17/12/2026): sopra l'onda, a sinistra che suono c'è ("Suono della registrazione" o il nome del file) e a destra "Cambia suono", che apre un pannello con due sole scelte, "Da un file" e "Registra con il microfono". Niente "Nessun suono" (c'è l'altoparlante) e niente "Dalla registrazione" tra le scelte (è il punto di partenza); dopo un cambio, in fondo al pannello compare "Torna al suono della registrazione". Un suono portato dall'utente è mostrato **ingrandito**: pochi secondi alla volta, la finestra blu resta ferma e l'audio scorre sotto col dito; ai lati i tempi, sotto una barretta con la posizione nel file. Con il video la finestra è lunga quanto il tratto e non ha maniglie; con la foto le ha e decide la durata. Senza suono (foto, registrazione muta) al posto della traccia c'è "Aggiungi un suono". Se il suono è **più corto del tratto** del video non serve ingrandirlo: la riga grigia è il tratto, il blocco blu è il suono, che si trascina dove deve partire e si accorcia con le sue due maniglie.

**Inquadratura** (mockup del 18/12/2026): il video o la foto stanno in un riquadro quadrato, che è lo sticker così come esce. Due dita ingrandiscono, un dito sposta (solo da ingrandito: prima il dito scorre la pagina). Nessuna etichetta sul riquadro e nessun testo fisso; solo dopo una modifica compaiono "Quello che esce dal riquadro viene tagliato." e "Ripristina". Vale per lo sticker: "Salva video" salva sempre il video intero.

**Più aree insieme** (mockup "Più aree, rivisto" del 18/12/2026): c'è sempre una sola cornice con la sua barra, più le aree già prese. In Auto ogni area trovata ha al centro una scritta numerata ("1 · Tocca per usarla"); la prima toccata riceve la cornice, le successive ("Tocca per aggiungerla") fanno restare presa quella di prima ("✓ 1 · Presa", si toglie toccandola) e spostano la cornice. A mano, il "+" nella barra fa lo stesso. La barra dice quante aree sono ("2 aree"); non esiste una seconda barra con le azioni: quella nera in basso dice solo cosa ha trovato Auto e sparisce al primo tocco. Una registrazione vale per tutte (stessa durata); l'anteprima poi le passa una alla volta, con miniature (toccandole si salta da una all'altra senza perdere le modifiche) e "1 di 3" (mockup "Più catture: si sistemano tutte, poi si creano insieme", A + B, 19/12/2026). Ogni cattura ha la riga del pacchetto con "Cambia"; "Avanti" passa alla successiva e dopo l'ultima apre "Pronti da creare", con ogni sticker e il suo pacchetto, e "Crea N sticker" che li crea tutti. "Scarta" (rosso, con conferma) cancella la cattura e la toglie dalla fila. La freccia indietro torna alla home (dalla pagina finale torna all'ultima cattura); le catture non create restano in Registrazioni. Con una cattura sola c'è "Crea sticker" al posto di "Avanti", senza pagina finale.

**Più aree, versione 2** (mockup del 19/12/2026): la barra con le azioni è staccata dalla cornice, ferma in basso al centro (sale se coprirebbe un'area); la cornice ha solo la maniglia per spostarla e il pallino per ridimensionarla. Le aree confermate hanno una ✕ in alto a destra per toglierle; toccarle rimette la cornice su di loro. Lo schermo fuori dalle aree è sfocato e un po' scurito (proposta B del mockup "Fuori dalle aree: sfocato al posto dello scuro", 19/12/2026; dove Android non sfoca, cioè prima di Android 12, col risparmio energetico o su alcuni telefoni, resta solo scurito come prima) appena si sceglie un'area (toccando un'area trovata da Auto o con «+») e mentre si registra; con la sola cornice, senza aver scelto niente, non c'è. Da quel momento la pagina sotto non si può più toccare né scorrere, nemmeno dentro le aree (19/12/2026, Manfredi: scorrendo, le aree scelte restavano dov'erano mentre il contenuto si spostava); «Auto» riparte da capo, la ✕ della barra chiude. Mentre si trascina la cornice lo scurito sparisce e torna al rilascio (con decine di finestre da spostare a ogni passo del dito si spezzava a pezzi e rallentava la cornice).

**Annullare la cornice** (mockup "Più aree: annullare la cornice aggiunta con «+»", 19/12/2026): quando c'è almeno un'area confermata anche la cornice ha la sua ✕ blu in alto a destra. Toccandola la cornice sparisce e si registra solo quello che è confermato; «+» la fa ricomparire accanto all'ultima area. Se si toglie anche l'ultima area confermata la cornice torna su di lei.

**Cattura nera** (mockup del 18/12/2026): se l'app sotto blocca la cattura il risultato è nero. L'anteprima lo dice al posto dei comandi ("È uscita tutta nera", "Riprova", "Usala lo stesso"); Auto lo dice nella sua barra ("Qui vedo tutto nero") quando non trova niente su uno schermo nero.

**Crea da galleria** (mockup del 17/12/2026): in Registra, sotto "Registra un'area", il pulsante secondario "Crea da galleria" apre "Nuovo sticker": l'anteprima ancora vuota, con un riquadro "Scegli un video o una foto" (un solo selettore per entrambi, niente passo intermedio) e il riquadro del suono spento finché non c'è il video o la foto. Dopo la scelta è l'anteprima di sempre.

Appena lo sticker è creato l'anteprima si chiude e si apre il pacchetto che lo contiene, con il messaggio breve "Sticker aggiunto a <nome>": da lì si aggiunge a WhatsApp. (Prima si restava nell'anteprima con "Crea sticker" ancora toccabile.)

"Crea sticker" apre dal basso "In quale pacchetto?": elenco dei pacchetti (preselezionato l'ultimo usato, quelli pieni non selezionabili), "Nuovo pacchetto" e la conferma.

## Foto

Nella barra dell'overlay, accanto al rosso, c'è la macchina fotografica: prende l'area così com'è (senza cornice) e apre l'anteprima, dove al posto del video c'è l'immagine e non c'è il tratto da scegliere. Da lì "Crea sticker" fa uno sticker fermo. Le foto stanno nell'elenco Registrazioni insieme ai video, con scritto "Foto".

## Navigazione

Barra in basso con tre sezioni: Registra, Sticker, Registrazioni. La sezione Registra resta leggera: titolo, pulsante, suggerimento sulla tendina, ultima registrazione. Impostazioni dall'icona in alto a destra.

## Eliminare

Sempre con un pop-up di conferma che dice cosa si perde. Sticker (dentro un pacchetto) e registrazioni si possono eliminare in blocco: una pressione lunga seleziona il primo, poi un tocco aggiunge o toglie gli altri; in alto compaiono quanti sono selezionati e il cestino; "indietro" annulla la selezione. Registrazione: se ne esiste una copia in galleria, il pop-up offre anche "Elimina anche dalla galleria". Pacchetto: il pop-up ricorda di toglierlo anche da WhatsApp.

## Aree trovate da sole

Due modalità, mai sullo schermo insieme (deciso il 17/12/2026: mostrate insieme, aree e cornice si confondevano; il mockup "7 · Aree trovate da sole" è superato dalla riga "Aree trovate: come distinguerle dalla cornice", variante B).

- **A mano** (predefinita): la cornice di sempre. Nella barra c'è il pulsante "Auto", sempre disponibile.
- **Auto**: toccando "Auto" la cornice sparisce e compaiono le aree trovate — video, GIF e anche immagini ferme — riempite di blu con la scritta "N · Tocca per usarla", più una barra "Trovate N aree — Tocca quella da registrare" con "A mano". Toccando l'etichetta di un'area la cornice ci si posiziona sopra e si torna a mano. Il resto dell'area lascia passare il dito: ci si può scorrere sopra per muovere la pagina sotto (nella 0.1.25 uno scorrimento su un'area grande la selezionava); "A mano" torna alla cornice dov'era. Se non c'è niente: "Niente trovato". Se in Auto si scorre la pagina sotto, le aree spariscono e ricompaiono al posto giusto appena la pagina si ferma.

L'app non mostra mai le aree da sola: le chiama l'utente. Rispetto al mockup B il pulsante non ha più il pallino col numero: le immagini ferme si possono cercare solo a overlay nascosto, quindi il numero non si sa prima del tocco.

## Primo avvio (setup)

Si fa una volta sola, un passo per schermata, con barra "Passo N di 3":

1. **Sopra le altre app** — obbligatorio, nessun "Più tardi". Include il riquadro d'aiuto "Se Android blocca l'interruttore" con i passaggi per *Consenti impostazioni con limitazioni* (necessario per le app installate fuori dal Play Store) e il collegamento "Apri la pagina di OpenSticker", che porta direttamente alla pagina dell'app nelle impostazioni di sistema. L'ultimo tocco (tre puntini → consenti) resta all'utente: Android non permette di saltarlo. Deciso il 17/12/2026 di tenerlo così, semplice: il pulsante principale apre l'elenco di sistema, il collegamento porta alla pagina dell'app se l'interruttore è bloccato. Provata e scartata la variante con il pulsante principale sulla pagina dell'app: quando l'app sarà su uno store il blocco non ci sarà più.
2. **Notifiche** — spiegare che servono solo per il pulsante Stop. Rimandabile.
3. **Riquadro nella tendina** — rimandabile.
4. **Tutto pronto** — primario "Registra un'area", secondario "Vai alla home".

I passi rimandati restano segnalati nella home finché non vengono completati.

## Tour guidato

- **Solo dentro l'app.** Niente tour disegnato sopra le altre app.
- Sei passi (rivisti il 18/12/2026, mockup "Tour rifatto per chi non sa niente dell'app"; tutti saltabili):
  1. **Parti da qui**: evidenzia "Registra un'area".
  2. **Oppure da un file**: evidenzia "Crea da galleria".
  3. **La cornice**: schermata dimostrativa con due aree (una sotto la cornice, una già presa) e la barra vera (sposta, trova da solo, +, foto, registra, chiudi), con la spiegazione di ciascuno.
  4. **Poi lo sistemi**: schermata dimostrativa dell'anteprima (aree in fila, quadrato dello sticker, striscia, suono, "Cambia suono", "Crea sticker"); spiega inquadratura, momento, un giro solo, suono, più sticker in fila, crea/salva.
  5. **I tuoi sticker**: il tour passa alla sezione ed evidenzia la voce della barra.
  6. **Le tue registrazioni**: come sopra. Alla fine si torna su Registra.
- **Come si scrivono i testi del tour (e ogni testo che spiega):** per chi apre l'app per la prima volta e sa solo che serve a fare sticker. Frasi corte, una cosa per frase, con esempi e paragoni ("come un paio di forbici", "come un mirino", "come album di figurine"). Mai le parole nate durante lo sviluppo (tratto, Auto, fissare, batch...): solo quelle che l'utente vede a schermo, e "area" spiegata la prima volta.
- Breve: 6 schede al massimo. Sempre saltabile. **Riapribile dalle impostazioni.**
- Nel canvas dei mockup i passi 2–4 del tour sono disegnati sopra "un'altra app": quella versione è stata scartata, vale la schermata dimostrativa.

## Testi

- Tono diretto, frasi corte, si dà del **tu**.
- **Lessico fisso**, mai sinonimi:

| Si dice | Non si dice |
|---|---|
| sticker | adesivo, figurina |
| registrazione | clip, cattura, video (se non è il file salvato) |
| pacchetto | raccolta, set, pack |
| area / cornice | riquadro di selezione, zona, box |
| riquadro (nella tendina) | tile, widget, tessera |
| tendina | barra delle notifiche, impostazioni rapide |

- Pulsanti: verbo all'imperativo ("Registra un'area", "Crea sticker", "Salva video").
- Solo l'iniziale maiuscola, mai tutto maiuscolo.
- Nessun testo scritto nel codice: tutti nelle risorse, in italiano e in inglese (vedi `docs/dev/CONVENZIONI.md`).

## Errori

Ogni messaggio dice **cosa è successo** e **cosa fare adesso**, in parole normali.

- Sì: "Sticker troppo pesante. Scegli un tratto più corto."
- No: "Errore: WebP size exceeded (512 KB)".

Niente codici, niente nomi tecnici, niente colpa all'utente.

## Attese

Ogni operazione oltre il mezzo secondo mostra una barra di avanzamento. Mai uno schermo fermo.

## Accessibilità

- Contrasto del testo ≥ 4,5:1.
- Aree di tocco ≥ 48 dp.
- Ogni icona senza testo ha una descrizione per i lettori di schermo.
- Il colore non è mai l'unico segnale: la registrazione è indicata da cornice rossa **e** contatore.
