# SkySurf (Fork: Gemini statt Claude)

Sprachgesteuerter Android-Agent: Du sprichst, die App liest den Bildschirm und drückt die Buttons. Dieser Fork nutzt **dein bestehendes Google AI Pro-/Ultra-Abo** über Google OAuth statt eines Claude-API-Keys.

Upstream: [ivtrade777/skysurf](https://github.com/ivtrade777/skysurf). MIT-Lizenz, siehe [LICENSE](LICENSE).

> Experiment, kein fertiges Produkt. Getestet wurde die Basis auf einem Samsung Galaxy A55. Die App hat volle Bildschirmkontrolle und kann Fehler machen. Keine APK beilegen – selbst bauen und nach Möglichkeit auf einem Ersatzgerät testen.

## Was sich gegenüber dem Original ändert

| Original | Dieser Fork |
|---|---|
| Claude Messages API, `x-api-key` | Google Cloud Code Assist (`v1internal:streamGenerateContent`), OAuth-Bearer-Token |
| Anthropic-Konto, separate Abrechnung | Google-Konto mit AI Pro/Ultra, Kontingent deines Abos |
| API-Key-Feld in der App | „Sign in with Google“ mit PKCE, Refresh-Token im Android-Keystore |
| `claude-*-5-5` | `gemini-3-flash-agent` (Standard), `gemini-3.5-flash-low`, `gemini-3.1-pro-low` |

Die OAuth-Client-ID ist die öffentliche ID der Antigravity-Clients. Es gibt **keinen eigenen API-Key und keine zweite Rechnung**. Die Endpunkte sind intern/undokumentiert; Google kann sie ändern oder die Nutzung durch Drittanbieter einschränken. Nutzung auf eigenes Risiko.

## So funktioniert die Anmeldung

1. In der App **Sign in with Google** antippen.
2. Google öffnet sich im Browser; mit dem Google-Konto anmelden, das das Abo hat.
3. Der Browser leitet auf `http://localhost:51121/oauth-callback` zurück. Ein lokaler Server in der App nimmt den Code entgegen.
4. Die App tauscht den Code über PKCE gegen Access-/Refresh-Token, fragt einmal die Projekt-ID ab und speichert alles verschlüsselt im app-privaten Speicher.

Das Access-Token wird automatisch erneuert. **Sign out** löscht die gespeicherten Token. Die E-Mail-Adresse wird nur angezeigt, damit du siehst, welches Konto aktiv ist.

## Was während eines Befehls zu Google geht

- deine gesprochenen Wörter,
- die Liste der Bildschirmelemente (Labels, Texte, auch Nachrichten, Namen, Zahlen),
- ein Screenshot, wenn der Bildschirm zu wenige Beschriftungen hat,
- passend erscheinende Notizen.

Passwortfelder werden aus der Liste ausgelassen. Ein Screenshot zeigt natürlichen alles, was gerade sichtbar ist. Spracherkennung macht Android selbst; ohne On-Device-Erkennung kann Android Audio an den Erkennungsdienst schicken. Es gibt keine Analytics und keine weitere Übertragung.

## Sicherheitsgrenzen

- Vor „senden“, „bezahlen“, „kaufen“, „löschen“, „anrufen“, „teilen“, „installieren“ und ähnlichen Buttons fragt die App auf dem Gerät nach einer Bestätigung.
- Es wird nie in ein Passwortfeld getippt.
- Nur `http`- und `https`-Adressen werden geöffnet.
- „stop“ oder eine Berührung bricht sofort ab.
- Auf gesperrtem Gerät sind nur harmlose Aktionen erlaubt.
- Ein Task endet nach 30 Schritten.

Die Prüfung riskanter Buttons läuft über englische Labels. Ein Icon-Button oder eine andere Sprache wird nicht erkannt. Webseiten und Nachrichten können Text enthalten, der eine KI in die Irre führen soll; die Prompt-Regeln sind keine Garantie. Die App reagiert auf jede Stimme, die das Mikrofon aufnimmt.

## Build & Install

Android Studio oder JDK 17+ mit Android SDK (API 35), Android 11+ und USB-Debugging, plus das Google-Konto mit AI Pro/Ultra.

```
./gradlew assembleDemo
adb install app/build/outputs/apk/demo/app-demo.apk
```

`demo` ist der Build mit Test-Hook. `debug` ist langsamer, `release` braucht einen eigenen Signing-Key.

Einrichtung auf dem Handy:

1. Mikrofon erlauben.
2. Bildschirmsteuerung aktivieren (Einstellungen → Bedienungshilfen → Installierte Apps → Skysurf).
3. Optional Benachrichtigungszugriff aktivieren.
4. **Sign in with Google** und das Abo-Konto wählen.
5. Den Skysurf-Punkt über dem Bildschirm antippen und sprechen.

## Bedienung

- Kurze Befehle laufen direkt auf dem Gerät: Lautstärke, Helligkeit, Taschenlampe, Screenshot, Timer, Alarm, Sperren, App öffnen, Scrollen, Zurück, Home.
- Längere Aufgaben gehen an Gemini.
- Neue Benachrichtigungen werden vorgelesen; Antworten erst nach „ja“ gesendet.
- Game Mode: vier Richtungen aus der eigenen Stimme lernen.
- Erfolgreiche Abläufe können als Notiz gespeichert und wiederverwendet werden.
- Nur Englisch als Befehlssprache.

## Technik

| Datei | Aufgabe |
|---|---|
| `GoogleAuth.kt` | OAuth, PKCE, Token-Refresh, Projekt-Ermittlung |
| `SignInActivity.kt` | Browser-Login und lokaler Callback-Server |
| `Brain.kt` | Gemini-Streaming, Nachrichtenformat, Token-Zählung |
| `Config.kt` | Verschlüsselte Token, Modellwahl, Einstellungen |
| `Voice.kt`, `Mic.kt` | Mikrofon, Spracherkennung, Antwort |
| `core/Ears.kt`, `core/Commands.kt` | Satzende und lokale Kurzbefehle |
| `Eyes.kt`, `core/Screen.kt` | Bildschirm als nummerierte Liste |
| `Prompts.kt` | Prompt und Aktionsprotokoll |
| `Agent.kt` | Schleife: Bildschirm → Gemini → Aktionen |
| `Hands.kt`, `core/Risk.kt` | Gesten und Sicherheitsabfrage |

Tests ohne Handy:

```
./gradlew testDebugUnitTest
```

Test-Builds akzeptieren auch getippte Befehle:

```
adb shell am broadcast -n com.forkedlab.skysurf/.TestReceiver --es say "'open the calculator'"
```

## Danksagung

Ideen von [Freefall](https://github.com/walidboulanouar/freefall) und [Joyride](https://github.com/fundotinc/joyride). OpenAI, Skydive, Google, Gemini, Android, Chrome und Samsung sind Marken der jeweiligen Inhaber. Dieses Projekt ist nicht mit ihnen verbunden.
