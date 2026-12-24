# SkySurf (Fork: Gemini statt Claude)

Sprachgesteuerter Android-Agent: Du sprichst, die App liest den Bildschirm und drückt die Buttons. Dieser Fork nutzt die **offizielle Gemini API** mit einem eigenen API-Key statt eines Claude-API-Keys.

Upstream: [ivtrade777/skysurf](https://github.com/ivtrade777/skysurf). MIT-Lizenz, siehe [LICENSE](LICENSE).

> Experiment, kein fertiges Produkt. Getestet wurde die Basis auf einem Samsung Galaxy A55. Die App hat volle Bildschirmkontrolle und kann Fehler machen. Keine APK beilegen – selbst bauen und nach Möglichkeit auf einem Ersatzgerät testen.

## Wichtige Einordnung

Der Key kommt aus **Google AI Studio**, nicht aus deinem Google AI Pro-/Ultra-Abo. Die Nutzung läuft über ein eigenes API-Projekt mit eigenen Kontingenten; im Free Tier entstehen keine Kosten, aber es gilt:

- strengere Rate-Limits pro Modell und Projekt,
- Inhalte können zur Verbesserung der Produkte verwendet werden,
- kein Zugriff auf alle Modelle (Pro-Modelle sind im Free Tier nicht verfügbar).

Eine Version mit direkter Nutzung des Abo-OAuth-Tokens wurde bewusst verworfen: Die [Antigravity-Nutzungsbedingungen](https://antigravity.google/terms/) verbieten die Verwendung der Zugangsdaten außerhalb der offiziellen Runtime.

## Free-Key in 3 Schritten

1. Mit dem Google-Konto auf https://aistudio.google.com/apikey anmelden.
2. **Create API key** wählen, ggf. ein Projekt erstellen. Kein Billing einrichten, damit es beim Free Tier bleibt.
3. Key kopieren und in der App unter **Gemini API key** einfügen. Die aktuellen Limits stehen unter https://aistudio.google.com/ratelimit.

Neue Keys sind seit Mai 2026 Auth-Keys und können bis zu einer Minute brauchen, bis sie aktiv sind. Bei `401` kurz warten und erneut versuchen.

## Was sich gegenüber dem Original ändert

| Original | Dieser Fork |
|---|---|
| Claude Messages API, `x-api-key` | Gemini `v1beta:streamGenerateContent?alt=sse`, `x-goog-api-key` |
| Anthropic-Konto | Google AI Studio API-Projekt |
| `claude-*-5-5` | `gemini-3.5-flash-lite` (Standard), `gemini-3.8-flash`, `gemini-3.1-flash-lite` |

Der Standard ist absichtlich Flash-Lite: Im Free Tier sind dort meist 500 Requests/Tag drin, bei `gemini-3.8-flash` oft nur 20. Deine tatsächlichen Werte stehen in AI Studio.

**Free-tier mode** ist standardmäßig an: Er schaltet die spekulative Anfrage beim Sprechen ab, begrenzt einen Task auf 12 statt 30 Schritte, kürzt den Verlauf nach 16 Nachrichten/90 Sekunden und greift seltener zum Screenshot. Das senkt den Verbrauch deutlich, macht aber manche mehrstufige Aufgaben unvollständig. Mit Pay-As-You-Go in AI Studio kannst du den Schalter ausmachen.

**Delta-Tree und ID-Revalidierung:** Der erste Screen enthält die vollständige Accessibility-Liste; weitere Schritte senden nur neue oder geänderte Elemente (`CHANGED`). Element-IDs bleiben über Reads stabil, entfernte Elemente werden als `gone` gemeldet. Vor jedem Tap, Feld-Tap und Enter wird die ID gegen den Live-Node geprüft (Sichtbarkeit, Klickbarkeit, Passwortschutz, Bounds). Hat sich das Element zu stark bewegt oder ist es verschwunden, wird die Aktion abgelehnt und der Screen neu gelesen. Bei zu vielen Änderungen oder App-Wechsel kommt automatisch wieder der volle Baum.

**Quota und Kosten:** Bei `429`/`503` wartet der Client kurz (Retry-After/Backoff) und fällt bei `429` automatisch auf `gemini-3.5-flash-lite` zurück. Die App zählt die Requests des Tages lokal und zeigt sie im Setup. Alte Assistant-Antworten werden gekürzt; Screenshots bleiben nie in der History.

**Sicherheit:** Riskante Labels werden zusätzlich im App-Kontext geprüft (Banking-/Payment-Apps, Messenger). Felder für Passwort, PIN, OTP, Karten- oder Kontodaten fragen vor dem Tippen nach. **Read-only mode** blockiert Tippen, Enter, Mail-Verfassen und riskante Buttons.

**Build/CI:** GitHub Actions baut bei jedem Push `app-demo.apk` und führt die Unit-Tests aus (`.github/workflows/android.yml`). Version `0.2`.

## Was während eines Befehls zu Google geht

- deine gesprochenen Wörter,
- die Liste der Bildschirmelemente (Labels, Texte, auch Nachrichten, Namen, Zahlen),
- ein Screenshot, wenn der Bildschirm zu wenige Beschriftungen hat,
- passend erscheinende Notizen.

Passwortfelder werden aus der Liste ausgelassen. Ein Screenshot zeigt natürlich alles, was gerade sichtbar ist. Spracherkennung macht Android selbst; ohne On-Device-Erkennung kann Android Audio an den Erkennungsdienst schicken. Es gibt keine Analytics in der App.

## Sicherheitsgrenzen

- Vor „senden“, „bezahlen“, „kaufen“, „löschen“, „anrufen“, „teilen“, „installieren“ und ähnlichen Buttons fragt die App auf dem Gerät nach einer Bestätigung.
- Es wird nie in ein Passwortfeld getippt.
- Nur `http`- und `https`-Adressen werden geöffnet.
- „stop“ oder eine Berührung bricht sofort ab.
- Auf gesperrtem Gerät sind nur harmlose Aktionen erlaubt.
- Ein Task endet nach 12 Schritten im Free-Tier-Modus, sonst nach 30.

Die Prüfung riskanter Buttons läuft über englische Labels. Ein Icon-Button oder eine andere Sprache wird nicht erkannt. Webseiten und Nachrichten können Text enthalten, der eine KI in die Irre führen soll; die Prompt-Regeln sind keine Garantie. Die App reagiert auf jede Stimme, die das Mikrofon aufnimmt.

## Build & Install

Android Studio oder JDK 17+ mit Android SDK (API 35), Android 11+ und USB-Debugging, plus der API-Key.

```
./gradlew assembleDemo
adb install app/build/outputs/apk/demo/app-demo.apk
```

`demo` ist der Build mit Test-Hook. `debug` ist langsamer, `release` braucht einen eigenen Signing-Key.

### Vom Mac aufs Handy

Auf dem Mac brauchst du:

1. JDK 17 oder neuer (z. B. Android Studio oder `brew install --cask temurin@17`).
2. Das Android SDK (z. B. über Android Studio unter `~/Library/Android/sdk`).
3. `adb` (z. B. `brew install --cask android-platform-tools`).
4. USB-Debugging auf dem Handy.

Dann im Projektordner:

```
./deploy-mac.sh
```

Das Skript prüft Java, SDK und Handy, baut `app-demo.apk` und installiert sie per USB. Wenn Android Studio das SDK woanders installiert hat, setze vorher `export ANDROID_HOME=<Pfad zum SDK>`.

Einrichtung auf dem Handy:

1. Mikrofon erlauben.
2. Bildschirmsteuerung aktivieren (Einstellungen → Bedienungshilfen → Installierte Apps → Skysurf).
3. Optional Benachrichtigungszugriff aktivieren.
4. API-Key einfügen und speichern.
5. „ok pixel“ sagen, wenn das Wake-Word im Setup an ist. Optional den Skysurf-Punkt im Setup einschalten und antippen; sonst startet Skysurf über Seitentaste oder Schnellzugriff.

## Bedienung

- Kurze Befehle laufen direkt auf dem Gerät: Lautstärke, Helligkeit, Taschenlampe, Screenshot, Timer, Alarm, Sperren, App öffnen, Scrollen, Zurück, Home.
- Längere Aufgaben gehen an Gemini.
- Neue Benachrichtigungen werden vorgelesen; Antworten erst nach „ja“ gesendet.
- Game Mode: vier Richtungen aus der eigenen Stimme lernen.
- Erfolgreiche Abläufe können als Notiz gespeichert und wiederverwendet werden.
- Befehlssprache ist Deutsch. Für die Spracherkennung muss eine deutsche Erkennung auf dem Handy installiert sein.
- Sprachausgabe: Standard ist die eingebaute deutsche Offline-Stimme tiny-voca-de (weiblich oder männlich wählbar). Alternativ spricht die Android-Stimme (TalkBack/TTS).
- Wake-Word „ok pixel“: Das Mikrofon bleibt an, solange der Bildschirm an ist (oder zusätzlich bei „Listen while the screen is off“).
- Trigger-Punkt: standardmäßig aus. Im Setup einschaltbar; dann startet und stoppt ein Tipp auf den Punkt das Zuhören.

## Eingebaute Stimme tiny-voca-de

Die App enthält die kleine deutsche Stimme [tiny-voca-de](https://github.com/marselnenaj/tiny-voca-de) (Apache-2.0, zwei Stimmen, ca. 20 MB) und die dafür nötigen Daten von [eSpeak NG](https://github.com/espeak-ng/espeak-ng) (GPL-3.0). Die Sprachsynthese läuft über [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache-2.0, Version 1.13.8, weil 2.x kein eSpeak NG mehr enthält). Alles läuft auf dem Handy, ohne Netz.

- Die Stimme wird beim ersten Start einmal aus den App-Dateien kopiert.
- Die App wird dadurch etwa 50 MB größer und enthält nur `arm64-v8a`-Bibliotheken. Auf anderen Geräten oder wenn das Modell nicht startet, fällt Skysurf automatisch auf die Android-Stimme zurück.
- Auswahl in den Einstellungen unter **How it works**: standardmäßig tiny-voca-de weiblich (`DE-F`); optional männlich (`DE-M`) oder Android-Stimme.

## Technik

| Datei | Aufgabe |
|---|---|
| `Config.kt` | Verschlüsselter API-Key, Modellwahl, Einstellungen |
| `Brain.kt` | Gemini-Streaming, Nachrichtenformat, Token-Zählung |
| `Voice.kt`, `TinyVoice.kt`, `Mic.kt` | Mikrofon, Spracherkennung, Antwort (Android-Stimme und tiny-voca-de) |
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
