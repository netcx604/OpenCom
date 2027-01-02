# OpenCom

OpenCom (Android-Paket `de.opencom.app`) ist ein schlanker, auf den Alltag zugeschnittener Fork des Jami-Android-Clients. Die App ist als sehr einfache Telefon-Oberfläche für ältere Menschen gebaut – entstanden aus dem konkreten Bedarf, im umgebauten VW Caddy (Rollstuhl-Einstieg über den Kofferraum) eine einfache Sprachverbindung zwischen Oma und Opa zu ermöglichen, ohne dass der Anrufton über Android Auto läuft.

Im Mittelpunkt stehen große Kontakt-Kacheln, direkte Anrufe mit Bestätigung, einfache Kontaktanfragen und eine Notfall-Hilfe-Funktion – ohne allgemeine Jami-Einstellungen oder Chat-Überladung.

## Aktueller Stand (Version 530 / 20270102-01)

- **Startbildschirm:** Große grüne Kontakt-Kacheln (Name + Telefon-Symbol + „Anrufen“) für direkte Anrufe mit Bestätigungsdialog. Kopfzeile mit „OpenCom“ und orangem **„Hilfe“**-Button oben rechts. Status **„Anrufe möglich“** (grün) bzw. Verbindungsaufbau (orange).
- **Fußbereich:** „Kontakt hinzufügen“ ist nur bei leerer Kontaktliste der große blaue Hauptbutton. Bei vorhandenen Kontakten stehen die Kontakt-Kacheln im Vordergrund; unten befinden sich nur „Kontakte bearbeiten“ und die Zeile „Letzte Anrufe | Meine Nummer“. Der Dialog „Kontakte bearbeiten“ enthält oben „Kontakt hinzufügen“ und darunter die vorhandenen Kontakte (umbenennen/entfernen).
- **Farben:** Blau = normale Aktion, Grün = Anruf/positiv, Rot = auflegen/ablehnen/löschen, Orange `#9A4D00` = Einrichtung/Aufmerksamkeit (kontrastreich), Grau = zurück/abbrechen. „Hilfe“ ist orange umrandet in der Kopfzeile; „Hilfe holen“ im Hilfe-Bildschirm bleibt orange und fest unten.
- **Hilfe:** Der Hilfe-Bildschirm (`SeniorHelpActivity`) erklärt Anrufe, Kontaktanfragen und Einrichtung in großen Karten. **„Ihr Hilfe-Kontakt“ steht als erste Karte oben**. „Hilfe holen“ sendet eine verschlüsselte Jami-Nachricht an den Hilfe-Kontakt und löst dort eine hochpriorisierte Benachrichtigung (`help_requests`) aus.
- **Dialoge/Begriffe:** „Meine Nummer“ (Kurz-Nummer, QR-Code, Kopieren/Teilen, Name ändern), **„Helfer-Einstellungen“** für Sprache, Akku & Hintergrund sowie Gerät wechseln. Keine technischen „ID“-Bezeichnungen mehr in der Oberfläche (Deutsch + Englisch angepasst).
- **Große Systemschrift:** Die Senior-Activities begrenzen die effektive System-Schriftgröße auf max. 1,3× (die App bringt bereits sehr große Basisschrift mit). Alle Buttons und Karten in Home, Hilfe, Anruf, NFC/QR und Dialogen nutzen `wrap_content`/`minHeight` statt fester Höhen; Labels dürfen umbrechen. Mit Systemschrift 2,0× getestet: alles lesbar, nichts abgeschnitten. Die grüne Kontakt-Kachel bleibt dabei kompakt (64 dp, wächst nur bei Bedarf).
- **Hintergrund/Push:** **FCM ist im Release-Build (ab 527) aktiv** (Jami-kompatible Firebase-Konfiguration, Projekt `gnu-ring`; lokale `google-services.json`, nicht im Git). Geräte mit Google Play Services erhalten ein echtes FCM-Token; Push-Wakeups wecken die App aus dem Hintergrund und nach Prozess-Kill. Geräte ohne Google Play Services (z. B. Huawei ohne GMS) und Builds ohne `google-services.json` nutzen den dauerhaften Foreground-Service-/Keepalive-Fallback. Die OEM-Erkennung (Xiaomi/Huawei) dient nur den Akku-/Autostart-Hinweisen, nicht der Push-Entscheidung.
- **Offline/LAN:** In einem WLAN/LAN ohne Internet schaltet OpenCom automatisch auf lokalen DHT-Betrieb mit Multicast-Erkennung um (ohne TURN-/Bootstrap-DNS-Blockaden). „Anrufe möglich“ erscheint auf Emulatoren nach ca. 1–4 s statt bis zu ~2 min; Details in [docs/OPENCOM.md](docs/OPENCOM.md).
- **Sprachen:** Deutsch und Englisch.

## Push / FCM

- **Release-Builds ab 527 (aktuell 530) sind FCM-fähig gebaut:** Die zum öffentlichen Jami-DHT-Proxy (`dhtproxy.jami.net`) passende Firebase-Konfiguration (Jami-Projekt `gnu-ring`) wurde lokal als `jami-android/app/google-services.json` hinterlegt und vom `google-services`-Gradle-Plugin verarbeitet. Sie ist per `.gitignore` **nicht im Repository**, steckt aber in den Release-APKs.
- Eine Vorlage für eine eigene Datei liegt unter `jami-android/app/google-services.json.example` (Pakete `de.opencom.app` und `de.opencom.app.debug`).
- Das Plugin wird nur angewendet, wenn `jami-android/app/google-services.json` existiert. Ohne Datei baut die App normal und verwendet den stabilen Foreground-Service-Fallback.
- Für echte FCM-Zustellung muss das Firebase-Projekt in `google-services.json` zu dem Push-Gateway passen, das der verwendete Jami-DHT-Proxy nutzt (bei `dhtproxy.jami.net` also das Jami-Projekt `gnu-ring`).
- Getestet auf Pixel_10-Emulator (GMS): echtes FCM-Token, Push-Empfang vom Jami-Proxy, Hintergrund-Wakeup und Prozess-Kill-Wakeup mit eingehendem Anruf; auf Gerät ohne GMS weiterhin FGS-Fallback.
- Implementierung: `JamiFirebaseMessagingService`, `PushForegroundService`, `JamiApplicationNoPush`, `PushSettings`; Details in [docs/OPENCOM.md](docs/OPENCOM.md) und [docs/TESTBERICHT-2027-01-01.txt](docs/TESTBERICHT-2027-01-01.txt).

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

## APKs (Version 530 / 20270102-01)

- `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-530.apk`
  - SHA-256: `528c2b308f20d97d537f8771c78ca731ff9afbfe72fd4e4de9f7a262c0f5e767`
- x86_64-Test-APK: `/tmp/opencode/OpenCom-530-x86_64-release.apk`
  - SHA-256: `c0067c869944738668439161c3a14f05742faae4a8f647666a600cadbcd93b3d`

## Dokumentation

- [docs/OPENCOM.md](docs/OPENCOM.md) – ausführlicher Arbeitsstand, Entwicklungsgeschichte und Versionsübersicht (530, 529, 528, 527, 526, 525, 524, 523 …)
- [docs/TESTBERICHT-2027-01-01.txt](docs/TESTBERICHT-2027-01-01.txt) – Stabilitäts-/Hintergrundtests (Versionen 523–529)
- [docs/TESTBERICHT-2026-12-28.txt](docs/TESTBERICHT-2026-12-28.txt) – früherer Testbericht
- [docs/JAMI-UPSTREAM-README.md](docs/JAMI-UPSTREAM-README.md) – ursprüngliche Jami-Android-Buildanleitung

## Lizenz

OpenCom basiert auf Jami (Savoir-faire Linux) und steht wie der Upstream-Client unter der GNU General Public License v3 oder später. Siehe `COPYING`.
