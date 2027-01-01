# OpenCom

OpenCom (Android-Paket `de.opencom.app`) ist ein schlanker, auf den Alltag zugeschnittener Fork des Jami-Android-Clients. Die App ist als sehr einfache Telefon-Oberfläche für ältere Menschen gebaut – entstanden aus dem konkreten Bedarf, im umgebauten VW Caddy (Rollstuhl-Einstieg über den Kofferraum) eine einfache Sprachverbindung zwischen Oma und Opa zu ermöglichen, ohne dass der Anrufton über Android Auto läuft.

Im Mittelpunkt stehen große Kontakt-Kacheln, direkte Anrufe mit Bestätigung, einfache Kontaktanfragen und eine Notfall-Hilfe-Funktion – ohne allgemeine Jami-Einstellungen oder Chat-Überladung.

## Aktueller Stand (Version 526 / 20270101-04)

- **Startbildschirm:** Große grüne Kontakt-Kacheln (Name + Telefon-Symbol + „Anrufen“) für direkte Anrufe mit Bestätigungsdialog. Kopfzeile mit „OpenCom“ und orangem **„Hilfe“**-Button oben rechts. Status **„Anrufe möglich“** (grün) bzw. Verbindungsaufbau (orange).
- **Fußbereich:** „Kontakt hinzufügen“ ist nur bei leerer Kontaktliste der große blaue Hauptbutton. Bei vorhandenen Kontakten stehen die Kontakt-Kacheln im Vordergrund; unten befinden sich nur „Kontakte bearbeiten“ und die Zeile „Letzte Anrufe | Meine Nummer“. Der Dialog „Kontakte bearbeiten“ enthält oben „Kontakt hinzufügen“ und darunter die vorhandenen Kontakte (umbenennen/entfernen).
- **Farben:** Blau = normale Aktion, Grün = Anruf/positiv, Rot = auflegen/ablehnen/löschen, Orange `#9A4D00` = Einrichtung/Aufmerksamkeit (kontrastreich), Grau = zurück/abbrechen. „Hilfe“ ist orange umrandet in der Kopfzeile; „Hilfe holen“ im Hilfe-Bildschirm bleibt orange und fest unten.
- **Hilfe:** Der Hilfe-Bildschirm (`SeniorHelpActivity`) erklärt Anrufe, Kontaktanfragen und Einrichtung in großen Karten. **„Ihr Hilfe-Kontakt“ steht als erste Karte oben**. „Hilfe holen“ sendet eine verschlüsselte Jami-Nachricht an den Hilfe-Kontakt und löst dort eine hochpriorisierte Benachrichtigung (`help_requests`) aus.
- **Dialoge/Begriffe:** „Meine Nummer“ (Kurz-Nummer, QR-Code, Kopieren/Teilen, Name ändern), **„Helfer-Einstellungen“** für Sprache, Akku & Hintergrund sowie Gerät wechseln. Keine technischen „ID“-Bezeichnungen mehr in der Oberfläche (Deutsch + Englisch angepasst).
- **Hintergrund/Push:** Optionales FCM nur auf Geräten mit Google Play Services **und** vorhandener `google-services.json`; sonst dauerhafter Foreground-Service-/Keepalive-Fallback. Ohne `google-services.json` läuft die App auf allen Geräten im FGS-Fallback. Die OEM-Erkennung (Xiaomi/Huawei) dient nur den Akku-/Autostart-Hinweisen, nicht der Push-Entscheidung.
- **Sprachen:** Deutsch und Englisch.

## Push / FCM (optional)

`google-services.json` ist per `.gitignore` ausgeschlossen und nicht im Repository. Eine Vorlage liegt unter `jami-android/app/google-services.json.example` (Pakete `de.opencom.app` und `de.opencom.app.debug`).

- Das `google-services`-Gradle-Plugin wird nur angewendet, wenn `jami-android/app/google-services.json` existiert.
- Ohne Datei baut die App normal und verwendet den stabilen Foreground-Service-Fallback.
- Für echte FCM-Zustellung muss das Firebase-Projekt in `google-services.json` zu dem Push-Gateway passen, das der verwendete Jami-DHT-Proxy nutzt (bei `dhtproxy.jami.net` also dessen Firebase-Projekt).
- Implementierung: `JamiFirebaseMessagingService`, `PushForegroundService`, `JamiApplicationNoPush`, `PushSettings`; Details in [docs/OPENCOM.md](docs/OPENCOM.md).

## Build

Voraussetzungen: Android SDK 37, NDK 30.0.16248370, CMake 4.1.2, JDK 17+ (Android Studio JBR 21/25). Die vollständige Upstream-Buildanleitung für den Jami-Client und Daemon liegt in [docs/JAMI-UPSTREAM-README.md](docs/JAMI-UPSTREAM-README.md).

Beispiel (aus `jami-android/`):

```bash
./gradlew :app:assembleNoPushRelease -Parchs=arm64-v8a -PopencomSkipCollabEditor=true
```

- `-PopencomSkipCollabEditor=true` überspringt den npm-Build des kollaborativen Editors.
- `-PopencomNoSigning=true` erzeugt ein unsigniertes Release-APK (z. B. für F-Droid).
- Die Versionsnummer steht in `jami-android/app/build.gradle.kts` (`versionCode` / `versionName` bzw. `-PopencomVersionCode` / `-PopencomVersionName`).
- Für lokale Tests: `./gradlew :app:testNoPushDebugUnitTest -Parchs=x86_64 -PopencomSkipCollabEditor=true` (199 Tests; 3 bekannte Umgebungsfehler: 2× `ContactListShareActivityTest`, 1× `PortableSettingsBackupTest` Java-21/AGP).

## APKs (Version 526 / 20270101-04)

- `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-526.apk`
  - SHA-256: `cba2e63f5f3f3b8e01bef4a576b7977bf7a78812190e5964de0a3916d47e2d30`
- x86_64-Test-APK: `/tmp/opencode/OpenCom-526-x86_64-release.apk`
  - SHA-256: `f6781dbe9aaf29184441711e58d9b3017d9bed1de8bde2315828fd4022df9644`

## Dokumentation

- [docs/OPENCOM.md](docs/OPENCOM.md) – ausführlicher Arbeitsstand, Entwicklungsgeschichte und Versionsübersicht (526, 525, 524, 523 …)
- [docs/TESTBERICHT-2027-01-01.txt](docs/TESTBERICHT-2027-01-01.txt) – Stabilitäts-/Hintergrundtests (Versionen 523–526)
- [docs/TESTBERICHT-2026-12-28.txt](docs/TESTBERICHT-2026-12-28.txt) – früherer Testbericht
- [docs/JAMI-UPSTREAM-README.md](docs/JAMI-UPSTREAM-README.md) – ursprüngliche Jami-Android-Buildanleitung

## Lizenz

OpenCom basiert auf Jami (Savoir-faire Linux) und steht wie der Upstream-Client unter der GNU General Public License v3 oder später. Siehe `COPYING`.
