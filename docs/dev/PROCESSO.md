# Processo di lavoro

## Flusso

1. **Fase 1 — piano.** Per ogni lavoro non banale: cosa si fa, come, domande aperte. Si aspetta la conferma.
2. **Fase 2 — esecuzione.** Un pezzo alla volta, con un punto di verifica dopo ciascuno.
3. **Chiusura.** Vedi la checklist qui sotto.

Per l'interfaccia: prima il mockup, poi il codice. Nell'implementazione ci si attiene al mockup approvato; dove il mockup non copre un caso, lo si segnala.

## Git

- Solo `main`. Nessun branch.
- Commit in italiano, frase breve che dice cosa cambia.
- Commit a lavoro finito, non a ogni passo.
- Ogni push su `main` che tocca codice viene compilato dalla Action. La Release si pubblica solo avviando la Action a mano, a lavoro provato.

## Controlli automatici (CI)

- Build di release a ogni push (solo controllo, nessuna pubblicazione).
- **ktlint 1.5.0** (regole in `.editorconfig`: stile Android Studio, righe da 120): se lo stile non è rispettato, la build fallisce. In locale: `ktlint -F "app/src/**/*.kt"` corregge da solo quasi tutto.
- detekt: non per ora; si valuta più avanti.

## Debug

Nessuna modifica al codice finché la causa non è isolata. Prima si analizza il comportamento sul telefono e il codice coinvolto, poi si corregge. Niente fix a tentativi.

## Checklist di fine lavoro

- [ ] Il codice rispetta token, componenti e convenzioni.
- [ ] Nessun testo scritto nel codice; stringhe aggiunte in italiano e in inglese.
- [ ] File temporanei rimossi (piani, script e test creati solo per verificare).
- [ ] `docs/STATO.md` aggiornato: cosa è cambiato, cosa va verificato sul telefono.
- [ ] Documenti in `docs/dev/` e `docs/design/` aggiornati se è cambiata una regola o un flusso.
- [ ] Build verde sulla Action.
