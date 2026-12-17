# OpenSticker

[English](README.md) · **Italiano**

App Android per registrare solo un'area dello schermo ed esportarla come video MP4 o come sticker animato WhatsApp.

## Download

[**Scarica l'ultima versione (APK)**](https://github.com/BedinManfredi/OpenSticker/releases/latest/download/OpenSticker.apk)

Android chiede di consentire l'installazione dal browser. Il permesso "Mostra sopra altre app" è bloccato per le app installate fuori dal Play Store: vai in Impostazioni → App → OpenSticker → menu in alto a destra → **Consenti impostazioni con limitazioni**, poi attivalo.

## Uso

1. Concedi il permesso "Mostra sopra altre app" e aggiungi il riquadro **OpenSticker** alla tendina.
2. Dalla tendina tocca **OpenSticker**, accetta la registrazione e porta la cornice sull'elemento.
3. Tocca il pallino per registrare e il quadrato per fermare (anche dalla notifica o dalla tendina).
4. Nell'anteprima: **Salva video** (Movies/OpenSticker) oppure **Crea sticker**, scegliendo un tratto di massimo 10 s.
5. Da 3 sticker in su il pacchetto si aggiunge a WhatsApp.

Requisiti: Android 10 o superiore.

## Sviluppo

Ogni push su `main` viene compilato da GitHub Actions; la Release si pubblica avviando la Action a mano.
In locale: apri la cartella con Android Studio oppure `./gradlew assembleDebug`.

Regole del progetto e documentazione: [`AGENTS.md`](AGENTS.md) e [`docs/`](docs/).
