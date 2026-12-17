# ClipSticker

App Android per registrare solo un'area dello schermo ed esportarla come video MP4 o come sticker animato WhatsApp.

## Download

[**Scarica l'ultima versione (APK)**](https://github.com/BedinManfredi/ClipSticker/releases/latest/download/ClipSticker.apk)

Al primo avvio Android chiede di consentire l'installazione da browser/app di origine sconosciuta.

## Uso

1. Concedi il permesso "Mostra sopra altre app" e aggiungi il riquadro **ClipSticker** alla tendina.
2. Dalla tendina tocca **ClipSticker**, accetta la registrazione e posiziona il riquadro sull'elemento.
3. Premi ● per registrare, ■ per fermare (anche dalla notifica o dal riquadro nella tendina).
4. Nell'anteprima: **Salva video** (Movies/ClipSticker) oppure **Crea sticker** scegliendo un tratto di massimo 10 s.
5. Da 3 sticker in su il pacchetto si aggiunge a WhatsApp.

Requisiti: Android 10 o superiore.

## Build

Ogni push su `main` compila l'APK con GitHub Actions e pubblica una Release.
In locale: apri la cartella con Android Studio oppure `./gradlew assembleDebug`.
