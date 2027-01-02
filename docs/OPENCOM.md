# Jami-Kommunikationsprojekt – Arbeitsstand

Basis: `/home/noah/Dokumente/App/Plan.txt` (Stand 26.12.2026)

## Aktueller Stand (Version 530 / 20270102-01)

**Zweck:** Einfache Sprachkommunikation zwischen Oma und Opa im umgebauten VW Caddy (Rollstuhl-Einstieg über den Kofferraum), ohne dass der Anrufton über Android Auto läuft. Die App ist bewusst als sehr einfache Telefon-Oberfläche gebaut, nicht als allgemeine Jami-App.

- **Startbildschirm:** Große grüne Kontakt-Kacheln (Name + Telefon-Symbol + „Anrufen“) für direkte Anrufe mit Bestätigungsdialog. Kopfzeile mit „OpenCom“ und orangem **„Hilfe“**-Button oben rechts. Status **„Anrufe möglich“** (grün) bzw. Verbindungsaufbau (orange).
- **Fußbereich:** „Kontakt hinzufügen“ nur als großer blauer Hauptbutton bei leerer Kontaktliste; sobald Kontakte vorhanden sind, stehen die Kontakt-Kacheln im Vordergrund und unten nur „Kontakte bearbeiten“ sowie „Letzte Anrufe | Meine Nummer“. Der Dialog „Kontakte bearbeiten“ enthält oben „Kontakt hinzufügen“ und darunter die Kontakte (umbenennen/entfernen).
- **Farben:** Blau = normale Aktion, Grün = Anruf/positiv, Rot = auflegen/ablehnen/löschen, Orange `#9A4D00` = Einrichtung/Aufmerksamkeit (kontrastreicher), Grau = zurück/abbrechen. „Hilfe“ ist orange umrandet in der Kopfzeile; „Hilfe holen“ im Hilfe-Bildschirm bleibt orange und fest unten.
- **Hilfe:** Hilfe-Bildschirm `SeniorHelpActivity` mit Anleitungskarten; **„Ihr Hilfe-Kontakt“ steht als erste Karte oben**, „Hilfe holen“ sendet eine verschlüsselte Jami-Nachricht an den Hilfe-Kontakt und löst dort eine hochpriorisierte Benachrichtigung (`help_requests`) aus.
- **Dialoge/Begriffe:** „Meine Nummer“ (Kurz-Nummer, QR-Code, Kopieren/Teilen, Name ändern), **„Helfer-Einstellungen“** für Sprache, Akku & Hintergrund, Gerät wechseln. Keine technischen „ID“-Bezeichnungen mehr in der Oberfläche (DE + EN angepasst).
- **Große Systemschrift:** Die Senior-Activities begrenzen die effektive System-Schriftgröße auf max. 1,3× (die App bringt bereits sehr große Basisschrift mit). Alle Home-, Hilfe-, Anruf-, NFC-/QR-Buttons und Dialoge nutzen `wrap_content`/`minHeight` statt fester Höhen; Labels dürfen umbrechen. Auf Emulatoren mit Systemschrift 2,0× bleiben alle Texte lesbar und ungekürzt.
- **Hintergrund/Push:** **FCM ist im Release-Build aktiv.** `jami-android/app/google-services.json` liegt lokal (per `.gitignore` nicht im Git) mit der zum öffentlichen Jami-Proxy passenden Firebase-Konfiguration (offizielles Jami-Projekt `gnu-ring`, Vorlage `google-services.json.example`). Auf Geräten mit Google Play Services wird ein echtes FCM-Token erzeugt und an den DHT-Proxy gemeldet; Push-Wakeups wecken die App aus dem Hintergrund (auch nach Prozess-Kill) und reaktivieren die Konten. Geräte ohne Google Play Services (z. B. Huawei ohne GMS) nutzen weiterhin den Foreground-Service-/Keepalive-Fallback; ebenso ein frischer Clone ohne `google-services.json`. OEM-Erkennung nur für Akku-/Autostart-Hinweise.
- **Aktuelle APKs:** `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-530.apk`, SHA-256 `528c2b308f20d97d537f8771c78ca731ff9afbfe72fd4e4de9f7a262c0f5e767`; x86_64-Test `/tmp/opencode/OpenCom-530-x86_64-release.apk`, SHA-256 `c0067c869944738668439161c3a14f05742faae4a8f647666a600cadbcd93b3d`.
- **App-Commit:** Version 530 (siehe Git-Historie); vorheriger Detailbericht: `TESTBERICHT-2027-01-01.txt`.
- **GitHub:** `https://github.com/netcx604/OpenCom` (Branch `main`); dort liegen jetzt auch das OpenCom-`README.md` und die Doku unter `docs/` (`docs/OPENCOM.md`, Testberichte, Upstream-Jami-README).

> Hinweis: Die folgenden Abschnitte sind chronologische Entwicklungsnotizen. Ältere Bezeichnungen (z. B. „Meine ID zeigen“, „Kontakte verwalten“, „Bereit“) und frühere „kein FCM“-Aussagen beschreiben den Stand ihrer jeweiligen Version; maßgeblich ist der aktuelle Stand oben sowie der jeweils neueste Versionsabschnitt am Ende.

## Entscheidung

- Technische Basis: **Jami** (Android-Client + Daemon), da kein eigener Server betrieben und kein Port geöffnet werden soll.
- Jami nutzt öffentliche Infrastruktur (Bootstrap, DHT-Proxy, TURN, optional Name-Server) und NAT-Traversal; eigene Geräte öffnen keine Ports.
- Offline-/LAN-Betrieb ist über lokale Peer-Discovery ohne Server möglich.
- Offene Architekturentscheidung: reduzierter Jami-Android-Fork vs. schlanker eigener Client auf Basis `libjami`.

## Arbeitsverzeichnis

- Projekt: `/home/noah/Projekte/jami-kommunikation`
- Quellcode: `/home/noah/Projekte/jami-kommunikation/jami-client-android`
  - Klon: GitHub-Mirror, Commit `c308f9807e60b635da540650fc4e94c3cd9f2b20` (21.12.2026)
  - Submodul `daemon`: `9096f4f3fae33c8ad0888db79c3ccad9238310eb`
- Umgebung: `/home/noah/Projekte/jami-kommunikation/env.sh`

## Build-Umgebung

User-Space-Installation (kein sudo):

- Android SDK: `~/Android/Sdk`
  - cmdline-tools: `~/Android/Sdk/cmdline-tools/latest`
  - Build-Tools `37.0.0`
  - CMake `4.1.2`
  - NDK `30.0.16248370`
- JDK: Android Studio JBR 25.0.2 (`/opt/android-studio/jbr`)
- SWIG 4.4.1: `~/.local/bin/swig` (aus Quellen gebaut)
- Yasm 1.3.0: `~/.local/bin/yasm` (aus Quellen gebaut, mit `-std=gnu11`)
- Rust-Android-Targets installiert: `x86_64-linux-android`, `aarch64-linux-android`, `armv7-linux-androideabi`, `i686-linux-android`

Umgebung laden:

```bash
source /home/noah/Projekte/jami-kommunikation/env.sh
```

SWIG-Bindings bereits erzeugt:

```bash
cd daemon/bin/jni
PACKAGEDIR=../../jami-android/libjamiclient/src/main/java ./make-swig.sh
```

## Phase 0 – offizielle Jami-App auf Emulator

- Emulator `Pixel_10a` (Android 17, x86_64) läuft headless, Snapshot `default_boot` funktioniert.
- Offizielle F-Droid-APK `cx.ring_509.apk` (Version 20261218-01) installiert, Konto angelegt, Start ohne UnifiedPush-Distributor bestätigt. Testkonto wurde beim Wechsel auf Debug-Build gelöscht.

## Debug-Build auf Emulatoren

- Debug-APK `app-noPush-debug.apk` auf beiden Emulatoren installiert.
- **Emulator 1:** `Jami_Test_1` (Pixel 5, Android 16/API 36, google_apis, x86_64), ID `ed5300c6e11dbd6d36bdcb37572462011239b27e`
- **Emulator 2:** `Jami_Test_2` (Pixel 5, Android 16/API 36, google_apis, x86_64), ID `278b44e939bc66bd92a2511cd5f88acfebfd3ce1`
- **Wichtig:** Android-17-Emulator-Image hat einen bekannten `mapper.ranchu`/SurfaceFlinger-Crash (`Assertion failed: !rcEnc->featureInfo()->hasReadColorBufferDma`, RegionSamplingThread) bei frischen Boots. Deshalb laufen beide Test-AVDs auf Android 16. Der alte `Pixel_10a`-Snapshot ist nach gewaltsamem Beenden nicht mehr ladbar und wird nicht mehr verwendet.
- **Netzwerk zwischen Emulatoren:** gemeinsames Wi-Fi-Netz über Emulator-Ports:
  - Emulator 1: `emulator -avd Jami_Test_1 -port 5554 -wifi-server-port 9999 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048`
  - Emulator 2: `emulator -avd Jami_Test_2 -port 5556 -wifi-client-port 9999 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048`
  - Danach sind die Gäste direkt erreichbar: `10.0.2.17` (Emulator 1) ↔ `10.0.2.16` (Emulator 2), Ping funktioniert.
- **Kontakt/Trust-Request:** funktioniert; Emulator 2 zeigte „Invitations received“, nach „ACCEPT“ gegenseitig bestätigt.
- **Audioanruf online erfolgreich getestet:**
  - Anruf von Emulator 1 → Emulator 2, auf Emulator 2 über Banner/`CallActivity` angenommen.
  - ICE-Negotiation erfolgreich über UDP `10.0.2.17:54026 [host] ↔ 10.0.2.16:38215 [host]`.
  - RTP-Medien gestartet, CallActivity mit Audioausgabe/Mute/Ende-Anruf auf beiden Seiten.
  - Anrufdauer 1,38 min; Auflegen auf Emulator 1 beendet den Anruf sauber auf beiden Seiten (`HUNGUP`/`OVER`, Code 0).
  - Einschränkung: Emulatoren laufen mit `-no-audio`; tatsächliche Hör-/Sprechqualität muss später auf realen Geräten geprüft werden.

## Offline-/LAN-Test (erfolgreich)

- Vorbereitung auf beiden Testkonten: `proxyEnabled: false`, `Account.peerDiscovery: true`, `Account.accountDiscovery: true`, `Account.accountPublish: true` in `files/<account>/config.yml` (per `run-as`), danach Jami neu gestartet.
- Internetzugang der Emulatoren per iptables/ip6tables blockiert (`OFFLINE_TEST`-Ketten): externe Ziele `REJECT`, lokales `10.0.0.0/8`, `127.0.0.0/8`, Multicast und IPv6-Link-Local erlaubt.
  - Verifiziert: Ping `10.0.2.17 ↔ 10.0.2.16` funktioniert, Ping `1.1.1.1` schlägt fehl.
- Jami-Logs offline: `Account discovered` per lokalem Multicast, direkte DHT-/Device-Verbindungen; Namensserver- und TURN-Verbindungen schlagen fehl (`Connection to ... failed - reset`), wie erwartet.
- Audioanruf offline erfolgreich:
  - ICE-Negotiation per UDP `10.0.2.17:41247 [host] ↔ 10.0.2.16:48701 [host]`.
  - RTP-Medien gestartet, Anrufdauer 34,1 s, Auflegen beendet beide Seiten sauber.
- Nach dem Test wurden die `OFFLINE_TEST`-Firewallregeln entfernt; Internetzugang funktioniert wieder. Die Account-Konfiguration (Proxy aus, Local Discovery an) bleibt für weitere Tests so.
- Hinweis: Beim Offline-Start zeigte Emulator 2 zunächst keine Konversationen in der UI, bis der Anrufversuch eine Synchronisierung auslöste; nach App-Neustart war die Konversation sichtbar. Das ist ein UI-/Sync-Randfall, der beim eigenen Client sauber gelöst werden muss.

## Build

- Erfolgreich abgeschlossen am 26.12.2026: `BUILD SUCCESSFUL in 12m 36s`
- Befehl: `./gradlew :app:assembleNoPushDebug -Parchs=x86_64`
- Log: `/tmp/opencode/jami-gradle-build3.log`
- APK: `/home/noah/Projekte/jami-kommunikation/jami-client-android/jami-android/app/build/outputs/apk/noPush/debug/app-noPush-debug.apk` (ca. 73 MB)
- Baut die nativen Contrib-Abhängigkeiten (GMP, Nettle, GnuTLS, OpenDHT, FFmpeg, PJSIP, …) für x86_64.
- Aufgrund von 6 Kernen/14 GB RAM nicht parallel mit zwei Emulatoren bauen.

### Build-Fix 1: GnuTLS / TPM2

Der erste Build scheiterte im GnuTLS-Contrib-Build, weil der Host ein `tss2-esys.pc` im Standard-PKG_CONFIG_PATH hat und GnuTLS deshalb TPM2 aktivierte, obwohl die Cross-Library fehlt. Fix in `daemon/contrib/src/gnutls/rules.mak`: `--without-tpm2` ergänzt. GnuTLS-Buildverzeichnis wurde geleert und der Build neu gestartet.

### Build-Fix 2: OpenDHT / CMake-Version

Der zweite Versuch scheiterte im OpenDHT-Contrib-Build: Das systemweite CMake 4.5.2 aktivierte beim Cross-Build C++20-Modul-Scanning und versuchte Host-Header (`/usr/include/c++/16/bits/std.cc`) zu scannen. In `env.sh` steht jetzt `$ANDROID_HOME/cmake/4.1.2/bin` (SDK-CMake 4.1.2) vor dem System-CMake im `PATH`. OpenDHT-Buildverzeichnis geleert, Build neu gestartet.

## Vorgaben des Nutzers

- **Kein Push:** keine Push-Benachrichtigungen, keine Firebase-/UnifiedPush-/Huawei-Anbindung. Es wird die `noPush`-Variante gebaut.
- **Kein Git-Push:** nichts an Remote-Repositories senden; alles bleibt lokal.
- **Nur virtuelle Maschinen/Emulatoren:** keine Tests oder Installationen auf physischen Geräten (Pixel 10 Pro / Galaxy S10e) in dieser Phase.

- Offizielle F-Droid-App wurde wegen Signaturkonflikt mit Debug-Key deinstalliert (altes Testkonto verworfen); Debug-Build startet im Account-Wizard ohne UnifiedPush-Hinweis.
- Android-16-Systemimage `system-images;android-36;google_apis;x86_64` und AVDs `Jami_Test_1`/`Jami_Test_2` (Pixel 5, 2 GB RAM, 4 GB Data) angelegt.

## Nächste Schritte

1. ~~Debug-Build fertigstellen und auf Emulator installieren.~~ erledigt.
2. ~~Zweites Testkonto auf zweitem Emulator anlegen, Kontakt-/Konversationstest.~~ erledigt.
3. ~~Anruf-Verbindung zwischen Emulatoren testen.~~ erledigt (Audioanruf 1,38 min online, 34,1 s offline über gemeinsames Wi-Fi-Emulator-Netz).
4. Push-Variante ist festgelegt: `noPush`.
5. Prüfen, wie Hintergrundbetrieb/Call-Erkennung ohne Push auf Emulatoren funktioniert (dauerhaft laufender Dienst / App im Vordergrund).
6. **Videoanruf zurückgestellt** (Vorgabe Nutzer: erstmal kein Videoanruf). Fokus bleibt auf Audio/PTT/Verbindung.
7. ~~Offline-/LAN-Modus zwischen Emulatoren ohne Internet testen (gemeinsames Wi-Fi-Netz).~~ erledigt.
8. **Architekturentscheidung: Option B – reduzierter Jami-Android-Fork** (Nutzerentscheidung).
9. PTT, eigene UI, Audio-/Geräteauswahl und Online-/Offline-Wechsel konzipieren und umsetzen.
10. Hardwaretests (Pixel 10 Pro, Galaxy S10e mit Android Auto) zurückgestellt, bis die Entwicklung auf Emulatoren abgeschlossen ist.

## Architektur-Optionen

### Option A: Eigener schlanker Client auf Jami-Engine (Empfehlung)

- Neue Kotlin/Compose-App (MVVM/Clean Architecture) mit nur dem nötigen Ablauf: Einrichtung/Kopplung, Geräte-/Kontaktstatus, Audioanruf mit PTT, Audio-Einstellungen, Online-/Offline-Status.
- Wiederverwendung: nativer Jami-Daemon (`libjami`), SWIG/JNI-Bindings und ein minimaler Ausschnitt aus `libjamiclient` (z. B. `CallService`, `AccountService`, `JamiService`-Anbindung) bzw. direkte JNI-Nutzung.
- Vorteile: eigene UI/Identität ohne Altlasten; nur benötigte Funktionen und Dependencies; PTT über `muteLocalMedia` / `CallService.setMuted` gut umsetzbar; kleineres APK.
- Nachteile: Daemon-Lebenszyklus, Foreground-Service/Permissions, Telecom/Incoming-Call, Account-Setup und JNI müssen selbst verdrahtet werden; höherer Anfangsaufwand als ein Fork.

### Option B: Reduzierter Jami-Android-Fork

- Bestehenden Client forken, nicht benötigte Screens/Features (Chats, Gruppen, Feeds, Dateien, SIP, TV, Spendendialoge usw.) entfernen und die UI schrittweise ersetzen.
- Vorteile: schnellster Weg zu einer lauffähigen App; Account-Wizard, Call-UI, Notification/Telecom und Build funktionieren bereits.
- Nachteile: 461 Kotlin-Dateien, 110 Dateien in `libjamiclient`, hunderte XML-Layouts/Views; hoher Pflege- und Entfernungsaufwand; Altlasten bleiben sichtbar.

**Empfehlung:** Option A (eigener schlanker Client) mit Wiederverwendung des Jami-Daemons und der vorhandenen JNI-/Service-Schicht. Zuerst als Proof of Concept: neues App-Modul mit Compose-UI, Account-Anlage/Import, Kontakt per ID/QR, Audioanruf, PTT-Taste (Mute/Unmute), Audio-Geräteanzeige; kein Video, kein Chat.

**Entscheidung des Nutzers:** **Option B – reduzierter Jami-Android-Fork.** Umsetzung schrittweise im bestehenden Client: nicht benötigte Funktionen ausblenden/entfernen, PTT ergänzen, eigene UI/Identität später. Kein Video, kein Chat, kein Push, keine physischen Geräte.

## Fork-Umsetzung – erster Schritt: Push-to-Talk

- Geändert in `jami-android`:
  - `app/src/main/res/layout/frag_call.xml`: große Sprechtaste `ptt_button` im Anrufbildschirm.
  - `app/src/main/res/values/strings.xml`: `ptt_button_push`, `ptt_button_talking`.
  - `app/src/main/java/cx/ring/fragments/CallFragment.kt`: Halten = Mikrofon freigeben (`muteLocalMedia`/`muteMicrophoneToggled(false)`), Loslassen = Mikrofon stummschalten; beim Start eines aktiven Anrufs ist das Mikrofon standardmäßig stumm.
- Build erfolgreich: `./gradlew :app:assembleNoPushDebug -Parchs=x86_64`, 1m 30s, Debug-APK neu auf beiden Emulatoren installiert.
- PTT-Test auf Emulator 2 im aktiven Anruf:
  - Button sichtbar: `Push-to-Talk – hold to speak` bei `[102,1729][977,1927]`.
  - Während des Haltens: `Audio Input muted [NO]`, SIP-Mute-Status wird gesendet.
  - Nach dem Loslassen: `Audio Input muted [YES]`, UI zeigt wieder „Unmute microphone“.
  - Anruf danach sauber beendet (30,4 s Dauer, `HUNGUP`/`OVER`).
- Noch offen für den Fork: Home-Filter/Features (Groups, Feeds, Chats, SIP, Gruppenanrufe, Dateien, TV) entfernen bzw. ausblenden; eigene App-Identität/Branding; Audio-/Geräteauswahl und Online-/Offline-Automatik.

## Fork-Umsetzung – zweiter Schritt: Nicht benötigte UI ausblenden

- Home:
  - Filter `Groups`, `Feeds` und `+` Kontaktliste dauerhaft ausgeblendet (`view_conversation_filters.xml`, `HomeFragment.kt`, `ConversationFilterChips.kt`).
  - Buttons `New group` / `New Feed` im Suchbereich ausgeblendet (`frag_home.xml`, `HomeFragment.kt`).
  - Spenden-Menüpunkt ausgeblendet (`smartlist_menu.xml` bleibt, Menüpunkt per Code `isVisible = false`).
- Konversation:
  - Videoanruf-Menüpunkt dauerhaft ausgeblendet (`conversation_actions.xml`, `ConversationFragment.kt`).
  - Chat-Eingabeleiste (`cvMessageInput`) dauerhaft ausgeblendet; Hinweise für unbekannte Kontakte/Trust-Requests bleiben erhalten.
- Anruf:
  - Kamera-, Kamerawechsel-, Bildschirmfreigabe-, Teilnehmer-hinzufügen-, Dialpad-, Raise-Hand- und Extensions-Buttons im Anruf-Layout/Code ausgeblendet.
  - PTT-, Audioausgabe-, Mikrofon- und Auflegen-Funktionen bleiben.
- Build erfolgreich (10 s, inkrementell), Debug-APK auf beiden Emulatoren installiert.
- Geprüft: Home zeigt nur noch `All` und `Contacts`; Konversation zeigt nur `Start audio call`, `Conversation details`, `More options`; Chat-Eingabe und Videoanruf sind weg.

## Fork-Umsetzung – dritter Schritt: Wizard, TV und Reste entfernt

- Account-Wizard: `Connect to management server` und `Add SIP account` ausgeblendet (`frag_acc_home_create.xml`); sichtbar bleiben `Create Jami account`, `Connect from another device`, `Connect from backup`.
- TV-Komponenten: alle `.tv.*`-Activities und der `ChannelActionHandler` im Manifest deaktiviert (`android:enabled="false"`); `LEANBACK_LAUNCHER`-Kategorien entfernt; TV-Weiche in `HomeActivity.kt` entfernt.
- Konversation: `More options`-Overflow entfernt; Suchmenüpunkt (`conv_search`) dauerhaft ausgeblendet. Toolbar zeigt nur noch `Start audio call` und `Conversation details`.
- Manifest-XML validiert; Build erfolgreich (`BUILD SUCCESSFUL in 12s`); Debug-APK auf beiden Emulatoren installiert.
- Geprüft: Wizard zeigt nur noch die drei gewünschten Optionen; Konversation zeigt keine Überlauf-/Such-Menüs mehr.
- Noch offen: Reste in Kontakt-/Einstellungsdialogen, echte Code-Bereinigung (ungenutzte Activities/Klassen entfernen), Audio-/Geräteauswahl und Online-/Offline-Automatik.

## Branding: OpenCom

- App-Name auf **OpenCom** gesetzt (`app_name` in `values/strings.xml`); Manifest-Label nutzt `@string/app_name`.
- Wichtige sichtbare Texte in Englisch und Deutsch auf OpenCom umbenannt (Wizard, About, Benachrichtigungen, Berechtigungen, Kontakt-Texte).
- Eigenes Platzhalter-Logo `ic_opencom_logo.xml` (blaue Sprechblase mit drei Punkten) im Account-Wizard; Wizard-Kopfzeile zeigt Icon + „OpenCom“.
- Launcher-Icon: `ic_launcher_foreground.xml` neu (weiße Sprechblase), Hintergrundfarbe `#0B57D0`.
- Paketname: **`de.opencom.app`** (zuvor `cx.ring`); Kotlin-Namespace/Klassen bleiben `cx.ring` (R-Klasse, Imports), Manifest-Authority auf `de.opencom.app.file_provider` geändert, `JAMI_DATADIR=/data/data/de.opencom.app/files`.
- Alter App-Paketstand `cx.ring` wurde von beiden Emulatoren deinstalliert; neue Testkonten unter `de.opencom.app`:
  - Emulator 1 (`Jami_Test_1`): `7d53695dc9c4ac2de04ef8002abf0e2d36867e9b`
  - Emulator 2 (`Jami_Test_2`): `cbed7049f57129527531309dcf70943f51306f8a`
- Build nach Paketwechsel: `BUILD SUCCESSFUL in 6m 16s` (nativer Daemon neu kompiliert); APK-Paket `de.opencom.app`, Label `OpenCom`.
- End-to-End-Test mit neuem Paket: Installation, Kontoanlage, Kontaktaustausch, Audioanruf (17,5 s), PTT (Halten = `Audio Input muted [NO]`, Loslassen = `muted [YES]`) und Auflegen funktionieren.

## Fork-Umsetzung – vierter Schritt: Einstellungen/Kontaktdetails bereinigt

- `frag_settings.xml` + `SettingsFragment.kt`: ausgeblendet wurden Spenden-Layout/-Button, Extensions, erweiterte Videoeinstellungen, Shared Services, Push-Benachrichtigungen, System-Dialer, Tippen-/Aufzeichnung-/Link-Vorschau-Optionen.
- Sichtbar in App-Einstellungen: Darstellung (Dark Theme), Privatsphäre (Benachrichtigungssichtbarkeit), Konnektivität (Connectivity-Modus), System (Start beim Boot, Hintergrundbetrieb), Diagnose (Logs, Verbindungsmonitor).
- `ConversationDetailsActivity`: Videoanruf-Button und „Mitglied hinzufügen“ dauerhaft ausgeblendet; für 1:1-Kontakte nur noch der Details-Tab (Dateien/Dokumente entfernt).
- Sichtbare Toolbar/Details geprüft: Kontaktdetails zeigen nur Audioanruf-Icon, Details, Identifier, QR/Share, Conversation Details.
- Build erfolgreich in 1m 7s; APK auf beiden Emulatoren installiert.
- Rest-Bezeichnungen mit „Jami“ in sichtbaren Texten (Englisch/Deutsch) auf „OpenCom“ umbenannt, z. B. `Share OpenCom ID`, `Copy OpenCom ID`, Start-/Hintergrundtexte, Berechtigungstexte, Willkommenstexte. Ausgenommen bleiben Lizenz-/Upstream-Hinweise (`sponsor_section`, `description`, `end_note`, `contact@jami.net`).
- Build erfolgreich (5 s, inkrementell); auf beiden Emulatoren installiert; Kontaktdetails geprüft (`Share OpenCom ID` sichtbar).
- Noch offen: ungenutzte Klassen/Ressourcen/Dependencies entfernen; Offline-Listen-Sync-Bug; Audio-/Geräteauswahl; Online-/Offline-Automatik; Hintergrund-/Incoming-Call-Test ohne Push; PTT-Feinschliff (Sprecheranzeige/gleichzeitige Sprechversuche).

## PTT-Feinschliff und Audio-Geräteprüfung

- PTT-Button: Haptik bei Drücken/Loslassen, ContentDescription wird mit Status aktualisiert; beim Verlassen des Call-Fragments (`onStop`) wird ein aktiver PTT-Zustand automatisch beendet und das Mikrofon wieder stummgeschaltet.
- Normaler Mikrofon-Toggle (`microphone_btn_container`) im Anruf-Menü ausgeblendet – Mikrofon wird ausschließlich über PTT gesteuert; sichtbar bleiben Audioausgabe und Auflegen.
- Audioausgabe: Jami unterstützt bereits Auswahl mehrerer Ausgabegeräte über den Audioausgabe-Button (Bottom-Sheet bei externen Geräten) und zeigt das aktuelle Gerät im Button-Label an (z. B. `Audio output: Speaker`); `AudioManager.communicationDevice`/Audio-Routing-Klassen sind vorhanden.
- Audioeingabe: Android koppelt bei Anrufen Mikrofon- und Ausgaberoute an eine gemeinsame Communication-Route; eine unabhängige Mikrofonauswahl ist auf Android nicht regulär möglich. Muss auf echten Geräten geprüft/dokumentiert werden (Plan-Anforderung „Audioeingabe auswählen“ technisch einschränken).
- Build erfolgreich (14 s); APK auf beiden Emulatoren installiert.

## Hintergrund-/Incoming-Call-Test ohne Push

- Emulator 2: App in den Hintergrund geschickt, Bildschirm ausgeschaltet (Power-Taste), App-Prozess blieb aktiv (kein Force-Stop).
- Anruf von Emulator 1 gestartet.
- Ergebnis: Emulator 2 zeigte `CallActivity` mit `Accept call`/`Decline` im Vordergrund, Notification `incoming_call2` (Kategorie `call`, `ONGOING_EVENT|INSISTENT|FOREGROUND_SERVICE|HIGH_PRIORITY`) wurde erstellt; Bildschirm/Fokus wurde auf den Anruf umgelenkt.
- Anruf angenommen: ICE-UDP-Verbindung direkt `10.0.2.16:35991 ↔ 10.0.2.17:34420`, RTP gestartet (`muted [YES]` wegen PTT-Standard), Anrufdauer 13,9 s, Auflegen beidseitig sauber.
- Einschränkung: Getestet ohne System-Doze/App-Standby und ohne echten Bildschirmsperr-PIN; auf echten Geräten mit längerem Hintergrund/Doze erneut prüfen.

## Online-/Offline-Automatik, Offline-Bug und Car-App-Bereinigung

- Account-Erstellung (`AccountCreationModel.kt`, `AccountWizardPresenter.kt`):
  - Neues Standardmodell legt `isPush=false` fest (noPush/OpenCom).
  - Neue Jami-Konten erhalten automatisch `Account.peerDiscovery=true`, `Account.accountDiscovery=true`, `Account.accountPublish=true`.
  - Ohne Push (`!enablePushNotifications`) wird `Account.proxyEnabled=false` gesetzt → lokaler DHT-Knoten + lokale Peer-Erkennung sind standardmäßig aktiv; damit ist der lokale Offline-Fallback dauerhaft vorbereitet.
- Bestehende Testkonten auf beiden Emulatoren entsprechend gepatcht (`proxyEnabled: false`, Discovery/Publish `true`).
- Offline-Test erneut (Internet per iptables blockiert, lokales 10.0.2.0/24 + Multicast erlaubt):
  - Beide Apps neu gestartet: Konversationsliste auf beiden Emulatoren sofort sichtbar (früherer Offline-Listen-Bug nicht mehr reproduzierbar).
  - Lokale Peer-Erkennung: `Account discovered` auf beiden Seiten, `DHT status: IPv4 connected`, direkte DHT-/Swarm-Verbindung; Bootstrap/TURN nicht erreichbar (erwartet).
  - Anruf von Emulator 1 erreichte Emulator 2 offline: `New incoming call`, `requestIncomingCall result true`, `incoming_call2`-Notification mit `category=call` erstellt. Anrufannahme im UI wurde in diesem Lauf nicht abgeschlossen (Notification vorhanden, CallActivity nicht automatisch im Vordergrund); CallActivity-/Notification-Flow bleibt zu prüfen.
- Android-Auto-App-Integration entfernt:
  - `NotificationServiceImpl.kt`: `CarAppExtender`/`CarNotificationManager`-Nutzung und `TVCallActivity`-Referenzen entfernt; Benachrichtigungen nutzen `NotificationManagerCompat`.
  - `androidx.car.app`-Dependency entfernt; Manifest-Meta-Data `com.google.android.gms.car.application` und `automotive_app_desc.xml` entfernt.
  - (Die App nutzt weiterhin reguläre Android-Audio-APIs und soll Android Auto auf dem S9/S10e nicht stören; keine eigene Android-Auto-Oberfläche.)
- Build erfolgreich in 35 s; neues APK auf beiden Emulatoren installiert; eingehender Anruf-Test nach Umbau: `incoming_call2`-Notification weiterhin korrekt erstellt.

## Weitere Umsetzung: TV-Entfernung, PTT-Sprecheranzeige, Tests/Release-Vorbereitung

- TV-Code entfernt: komplettes Paket `app/src/main/java/cx/ring/tv` (67 Dateien) gelöscht; TV-Activities/Receiver aus `AndroidManifest.xml` entfernt; `androidx.tvprovider`-Dependency entfernt; `titleview.xml`/`browseTitleViewLayout` entfernt (Leanback-Styles/-Bibliotheken tw. noch vorhanden, da einige TV-Layouts von gemeinsam genutzten IDs referenziert werden).
- PTT-Sprecheranzeige/Regel:
  - `Conference.ParticipantInfo` parst `voiceActivity` aus Conference-Infos.
  - `CallFragment`: TextView `remote_speaking_txt` zeigt bei Remote-Voice-Activity „<Name> is speaking“; lokale PTT-Taste wird währenddessen deaktiviert (halbduplex Regel gegen gleichzeitiges Sprechen); lokaler PTT-Status weiterhin „Talking…“.
  - Nicht auf Emulator verifizierbar, da `-no-audio` keine echte Voice-Activity erzeugt.
- Tests angepasst: TV-Teil aus `MessageGroupingTest` entfernt; Filter-Chips-Test an dauerhaft ausgeblendete Listen-Aktionen angepasst; `ContactListShareActivityTest` nutzt `BuildConfig.APPLICATION_ID` statt hartem `cx.ring` im Dateipfad.
- Release-Vorbereitung: lokaler Keystore `/home/noah/Projekte/jami-kommunikation/opencom-release.keystore` (Alias `opencom`) und `keystore.properties` erzeugt; in `app/build.gradle.kts` als Release-Signing eingebunden.
- Release-Build erfolgreich: `assembleNoPushRelease -Parchs=x86_64`, `BUILD SUCCESSFUL in 2m 27s`.
  - APK: `/home/noah/Projekte/jami-kommunikation/jami-client-android/jami-android/app/build/outputs/apk/noPush/release/app-noPush-release.apk` (~48 MB, R8/minified).
  - Signatur geprüft: APK Signature Scheme v2 gültig, Paket `de.opencom.app`, Label `OpenCom`.
  - Lint-Fix: `app:layoutManager=".views.RtlGridLayoutManager"` in `item_reaction_visualizer.xml` auf `cx.ring.views.RtlGridLayoutManager` umgestellt (applicationId ≠ namespace hätte sonst zur Laufzeit gecrasht).
  - Release-Smoke-Test: auf Emulator 1 installiert und gestartet; Account-Wizard mit OpenCom-Branding erscheint, kein Absturz. (Emulator 1 hat jetzt Release-Build ohne Testkonto; Emulator 2 behält Debug-Build/Testkonto.)
- **ARM64-Release-Build erfolgreich:** `assembleNoPushRelease -Parchs=arm64-v8a` (mit `--max-workers=4`), `BUILD SUCCESSFUL in 5m 20s`.
  - APK: `/home/noah/Projekte/jami-kommunikation/OpenCom-release-arm64.apk` (~45 MB) sowie Build-Ausgabe unter `app/build/outputs/apk/noPush/release/app-noPush-release.apk`.
  - Enthält `lib/arm64-v8a/libjami-core-jni.so`; Paket `de.opencom.app`, Label `OpenCom`; Signatur v2 verifiziert.
  - Erster ARM64-Versuch schlug fehl, weil der Gradle-Daemon bei laufenden Emulatoren und 12 parallelen Jobs per OOM gekillt wurde; mit beendeten Emulatoren und 4 Workern erfolgreich.

## Gerätetest-Feedback umgesetzt (26.12.2026)

- **Push-to-Talk optional:** Neuer Schalter in App-Einstellungen (`Push-to-Talk`, Default an) mit `PttSettings`. Bei aktiviertem PTT: große Sprechtaste + Standard stumm; bei deaktiviertem PTT: normale Mikrofonsteuerung sichtbar, kein PTT-Zwang.
- **PTT verdeckt Bottom-Sheet:** `BottomSheetBehavior`-Callback in `CallFragment`: beim Hochschieben/Expanden der Anruf-Leiste wird die PTT-Taste ausgeblendet und ein laufendes PTT beendet; beim Einklappen erscheint sie wieder.
- **Internetverbindung / nur gleiches Netzwerk:** Ursache war `proxyEnabled=false` als Standard; ohne DHT-Proxy funktioniert die Erreichbarkeit hinter Mobilfunk-/NAT-Netzen nicht. Neue Konten erhalten wieder `proxyEnabled=true`; `DaemonNetworkMonitor` prüft nun validiertes Internet (`NET_CAPABILITY_VALIDATED`) und schaltet automatisch zwischen DHT-Proxy (Internet) und lokalem DHT-Knoten (LAN ohne Internet) um. `PreferencesService` überschreibt den Proxy-Modus nicht mehr aus der Push-Einstellung. Bestehende Konten werden beim Start automatisch auf den erkannten Modus umgestellt.
- **Benutzername „bereits vergeben“:** Fehlertext wird beim Tippen/Laden geleert; „gefunden“ wird nur noch als vergeben gewertet, wenn eine gültige Adresse zurückkommt (sonst Fehler statt falschem „vergeben“).
- Debug-Build erfolgreich (2m 38s); ARM64-Release neu gebaut (`BUILD SUCCESSFUL in 3m 15s`), `OpenCom-release-arm64.apk` aktualisiert und Signatur/ABI geprüft (v2, `arm64-v8a`).
- Unit-Tests: 228 Tests ausgeführt, 226 bestanden; 2 verbleibende Fehler in `ContactListShareActivityTest.directShareStripsUnauthorizedUrisAndNormalizesSpannedText` (SDK 28/34, Robolectric-URI-Permission-Verhalten: `ungranted`-Content-URI wird als lesbar behandelt; kein Produktcodefehler nachweisbar). Angepasst: TV-Tests entfernt, Filter-Chips-Test an neue UI angepasst, Dateipfad im Share-Test nutzt `BuildConfig.APPLICATION_ID`.
- Sicherheitsüberblick:
  - Identität: Jami-Konto = X.509-Zertifikatskette (Account-/Device-Keys), Jami-ID = Fingerprint; QR-Code-Anzeige/-Scan in Home, Kontodetails und Kontaktdetails vorhanden; Trust-Request muss gegenseitig bestätigt werden.
  - Transport/Medien: TLS 1.3 mit PFS für Signalisierung/Dateitransfer, SRTP für Medien; Schlüssel bleiben auf Gerät.
  - Keystore: Android Keystore wird für Biometrie-Schlüssel genutzt (`BiometricHelper`), Geräteidentität liegt in App-Dateien (`ring_device.key`); Hardware-Backing der Geräteidentität nicht ersichtlich → als offener Prüfpunkt dokumentiert.
  - Speicherung: Audio/Video werden nicht aufgezeichnet; Konversations-/Nachrichtenhistorie liegt lokal (Chat-UI ausgeblendet).
- Lizenz-/Upstream-Hinweise (GPL, Jami/Savoir-faire Linux) bleiben im About-Bereich erhalten.

## Zweite Runde Gerätetest-Feedback (26.12.2026)

- **Benutzername vergeben:** Wizard-Lookup (`account=""`, Standard-Nameserver) nutzt jetzt direkte HTTPS-Abfrage gegen `https://ns.jami.net/name/<name>` mit Gson; Daemon-Lookup bleibt Fallback bei Netzwerkfehler. Auf Emulator verifiziert: `alice` → vergeben, Zufallsname → frei. `JamiAccountUsernameFragment` setzt `setPush(false)` im noPush-Build.
- **Skip-Flow:** Account-Erstellung wartet auf `REGISTERED`/`READY` bzw. Fehlerstatus statt auf `UNREGISTERED`/`TRYING`; Erfolgsdialog nur bei registriertem Account. `profileCreated` speichert immer ein Profil: `fullName` oder registrierter Name oder Account-Alias (`OpenCom account`) → Kontakte sehen keinen Hex-Buchstabensalat mehr. `isInputValid` prüft nur Passwortstatus der aktuellen Seite (Username-Button/IME regelt Username-Validierung).
- **Button unten verdeckt:** `CallFragment.setBottomSheet` nutzt volle Inhaltshöhe (`constraint_bs_container`) + Navigationsleisten-Inset als Peek-Höhe; PTT-Button bekommt `bottomMargin = peekHeight + 16dp`. Beim Aufziehen der Leiste bleibt PTT ausgeblendet. Auf Emulator per Screenshot bestätigt: Speaker/Mikrofon/Ende vollständig über der Navigationsleiste sichtbar.
- **Tests:** `:app:testNoPushDebugUnitTest` 226/228 grün; nur bekannte 2 `ContactListShareActivityTest`-Fehler (Robolectric-URI-Verhalten). ARM64-Release neu gebaut (4m 13s), v2-signiert, `OpenCom-release-arm64.apk` aktualisiert.

## Rentner-Modus / OpenCom Einfach (26.12.2026)

- Eigener Build-Schalter `-PopencomSenior=true` in Gradle; erzeugt separates Paket `de.opencom.app.senior`, Label **OpenCom Einfach**, eigenes Icon-Label, eigene Daten; parallel zu `de.opencom.app` installierbar.
- **Startbildschirm (`SeniorHomeActivity`):** kein Account-Wizard; beim ersten Start wird automatisch ein Jami-Konto mit Standard-Discovery, DHT-Proxy, UPNP, Video aus und Profil „OpenCom“ angelegt. Große Kontakt-Kacheln (min. 104 dp, 28 sp) rufen per Tipp direkt an. Buttons „Kontakt hinzufügen“ (ID + optionaler Name) und „Meine ID zeigen“ (kopieren/teilen). Kontaktanfragen erscheinen als Karte mit großen „Annehmen“/„Ablehnen“-Buttons. Lokale Kontaktnamen werden in `senior_contact_names` gespeichert; Long-Press auf Kachel öffnet Umbenennen (für Helfer). Fallback-Anzeige „Kontakt XXXX“ statt Hex-ID.
- **Anrufbildschirm (`SeniorCallFragment`):** Vollflächig, große Typografie, große Buttons. Eingehend: „Annehmen“/„Ablehnen“. Aktiv: „Mikrofon ist an/stumm“ (Mikrofon standardmäßig an, Umschalten per Tipp), „Lautsprecher an/aus“, „Auflegen“. Kein PTT im Senior-Build. Eingehende Anrufe öffnen die `CallActivity` im Vordergrund automatisch; `CallActivity` nutzt im Senior-Build `SeniorCallFragment`.
- **Permissions:** Beim Start werden Mikrofon, Benachrichtigungen und (ab API 36) lokales Netzwerk angefragt; fehlendes Mikrofon zeigt großen Button „Mikrofon erlauben“. Dauerhintergrunddienst und Start beim Boot werden im Senior-Build voraktiviert.
- Auf Emulatoren getestet (Debug, x86_64): automatische Kontoanlage, „Kontakt hinzufügen“ mit ID, Kontaktanfrage annehmen, Kontakt umbenennen („Oma“), ausgehender Anruf, eingehender Anruf mit Senior-Anrufbildschirm, Annehmen, Mikrofon stumm/laut (`Audio Input muted [YES]/[NO]`), Lautsprecher-Toggle, Auflegen.
- **Zwei ARM64-Release-Builds:**
  - Normal ohne Rentner-Modus: `./gradlew :app:assembleNoPushRelease -Parchs=arm64-v8a` → `OpenCom-release-arm64.apk` (`de.opencom.app`, Label `OpenCom`, 1m 46s).
  - Mit Rentner-Modus: `./gradlew :app:assembleNoPushRelease -Parchs=arm64-v8a -PopencomSenior=true` → `OpenCom-Einfach-release-arm64.apk` (`de.opencom.app.senior`, Label `OpenCom Einfach`, 2m 34s).
  - Beide v2-signiert, `arm64-v8a`, ca. 45 MB.

## Haupt-App = OpenCom Rentner (26.12.2026, abends)

- **Rentner-Modus ist jetzt Standard:** Gradle-Property `opencomSenior` default `true`; Paket bleibt `de.opencom.app`, Label `OpenCom`, VersionCode `510`, VersionName `20261226-01`. Automatische Kontoanlage beim ersten Start bleibt erhalten (`SeniorHomeActivity`). Klassische UI weiterhin optional baubar mit `-PopencomSenior=false` (gleiches Paket). Alte separate Datei `OpenCom-Einfach-release-arm64.apk` entfernt; finaler ARM64-Release: `OpenCom-release-arm64.apk`.
- **Anrufbildschirm entschlackt:** Labels einzeilig und einfacher („Mikrofon an“/„Mikrofon stumm“, „Lautsprecher an“/„Lautsprecher aus“, „Annehmen“, „Ablehnen“, „Auflegen“), Buttons mit `wrap_content` + `minHeight` (108–124 dp), AutoSize-Text (20–36 sp), Name mit AutoSize/maxLines 2. Auf Emulator im aktiven Anruf geprüft: keine abgeschnittenen Texte.
- **Zweite Kontaktanfrage:** `SeniorHomeActivity` sendet nach `addContact` jetzt explizit `AccountService.sendTrustRequest(accountId, Uri)` (neue Überladung; `JamiService.sendTrustRequest`), damit die Kontaktanfrage unabhängig von bestehenden Kontakten zugestellt wird. Auf Emulator geprüft: Kontaktanfrage erscheint auf dem anderen Gerät mit großen Annehmen/Ablehnen-Buttons.
- **Auf beiden Emulatoren installiert:** x86_64-Release `de.opencom.app` Version 510 (Haupt-App mit Rentner-Modus); automatische Kontoanlage auf beiden Geräten bestätigt.

## Android Auto / Telecom-Anrufbehandlung deaktiviert (26.12.2026)

- Kein Telecom-PhoneAccount und kein `ConnectionService` mehr: `JamiApplication` registriert keinen `PhoneAccount` mehr; der alte `ConnectionService`-Eintrag und alle `ACTION_CALL`/`ACTION_DIAL`-Intent-Filter wurden aus dem Manifest entfernt. Beim App-Start wird ein von älteren Builds hinterlassener PhoneAccount per `TelecomManager.unregisterPhoneAccount` entfernt (dafür bleibt `MANAGE_OWN_CALLS` vorerst deklariert).
- `CallServiceImpl.requestPlaceCall()`/`requestIncomingCall()` rufen kein `TelecomManager.placeCall/addNewIncomingCall` mehr auf und liefern direkt `CALL_ALLOWED`; die bestehende AudioManager-/Bluetooth-Fallback-Logik in `HardwareServiceImpl` übernimmt Audio-Routing und Lautsprecher-Toggle.
- Benachrichtigungen verwenden kein `NotificationCompat.CallStyle` und nicht mehr `CATEGORY_CALL` (jetzt normale High-Priority-Notifications mit `CATEGORY_MESSAGE`, Annehmen/Ablehnen/Auflegen-Actions und FullScreenIntent für eingehende Anrufe). Damit ignoriert Androids `VoipCallMonitor`/Android Auto die OpenCom-Anrufe als Systemanruf.
- Auf Emulatoren verifiziert: `dumpsys telecom` zeigt keinen OpenCom-PhoneAccount; Logcat zeigt `category=msg` statt Call-Style und keine `VoipCallMonitor`-Call-Erkennung; ausgehender und eingehender OpenCom-Anruf, Annehmen, Mikrofon-Stumm und Auflegen funktionieren weiterhin; Audio-Fallback aktiv (`updateAudioState fallback`).
- Neuer ARM64-Release: `OpenCom-release-arm64.apk`, Version 510 / 20261226-01, SHA-256 `e65da90ccfbd24a01aee75e9369a18b2fbcf550ccbc877c74657b49b9144b1dd`. Beide Emulatoren haben den passenden x86_64-Release installiert.

## Anruf-Rückkehr & Kontaktverwaltung (26.12.2026)

- **Anrufbildschirm zurückholen:** `SeniorHomeActivity.resumeActiveCallIfNeeded()` prüft beim Start/Resume `CallService.activeConference()` und öffnet die `CallActivity` mit `ACTION_VIEW` + Conference-ID erneut. `SeniorCallFragment.updateConfInfo` synchronisiert Argumente/Activity-Intent mit der aktiven Conference. Auf Emulator geprüft: Anruf minimieren, App erneut öffnen → CallActivity zeigt weiterhin „Verbunden“, Dauer und die aktiven Anruf-Buttons.
- **Kontakt entfernen:** Neuer großer Button „Kontakt entfernen“ (nur sichtbar, wenn Kontakte vorhanden sind). Öffnet Liste der Kontakte, danach Bestätigungsdialog „Möchten Sie „Name“ wirklich entfernen?“ mit „Entfernen“/„Abbrechen“. Entfernung nutzt `AccountService.removeContact(..., block=false)`, löscht lokalen Alias und blendet den Kontakt sofort aus. Auf Emulator geprüft (Kontakt entfernt und anschließend wieder hinzugefügt).
- **Mehrere Kontakte:** Startbildschirm listet alle bestätigten Kontakte als große Kacheln in einem ScrollView; jede Kontaktanfrage sendet explizit `sendTrustRequest`. Mehrere Kontakte werden parallel angezeigt und können einzeln angerufen oder entfernt werden.
- ARM64-Release neu gebaut (`OpenCom-release-arm64.apk`), x86_64-Release auf beiden Emulatoren aktualisiert.

## Senioren-UX: QR, Namen, große Dialoge (26.12.2026)

- **QR-Code:** „Kontakt hinzufügen“ bietet jetzt „QR-Code scannen“ (neue `SeniorQrScanActivity` mit großer Kameraansicht und großem Abbrechen-Button) oder „ID eingeben“. „Meine ID zeigen“ zeigt den eigenen QR-Code groß (aus `QRCodeUtils` erzeugt) plus ID, großen „Namen ändern“-Button sowie Kopieren/Teilen/Leeren in großen Buttons.
- **Eigener Name + VCard:** Eigener Name wird lokal gespeichert (`ring_settings/senior_own_name`), per `AccountService.updateProfile` gesetzt und beim Kontaktanfrage-Versand als VCard-Blob (`FN:...`) mit `sendTrustRequest` übertragen. Empfänger sieht damit in der Kontaktanfrage den Namen statt der 40-stelligen ID.
- **Große Dialoge:** Kontakt hinzufügen, QR-Auswahl, „Meine ID“, Umbenennen, Kontaktverwaltung (Name ändern/Kontakt entfernen), Entfernen-Bestätigung und eigener Name nutzen eigene Vollbreite-Dialoge mit 22–28 sp Text und 66–84 dp hohen Buttons statt kleiner Material-Standardbuttons; ScrollView für lange Inhalte.
- **Kontaktverwaltung sichtbar:** Hauptbutton „Kontakte verwalten“ öffnet eine Liste aller Kontakte als große Buttons; pro Kontakt: „Namen ändern“, „Kontakt entfernen“ (mit Bestätigung), „Abbrechen“. Langdruck bleibt als Schnellweg zum Umbenennen.
- **Benachrichtigungshinweis:** Ist Benachrichtigungen deaktiviert, erscheint ein großer oranger Button „Benachrichtigungen erlauben“, der die Android-Benachrichtigungseinstellungen öffnet.
- **Hinweis:** Verpasste Anrufe als Kachel auf dem Startbildschirm und optionale Anrufbestätigung sind noch nicht umgesetzt.
- Finaler ARM64-Stand nach QR/Namen/Dialog-UX: SHA-256 `65e7440dded9da13ad9a400a21f1ef38ac8318208b4b155162a927d858301e60`; auf Emulatoren geprüft: QR-Anzeige, QR-Scan-Activity (Kamera + Abbrechen), großer Dialog „Mein Name“ („Enkel“), Kontaktanfrage zeigt „Kontaktanfrage von Enkel“, große Kontaktverwaltung mit „Namen ändern“/„Kontakt entfernen“. x86_64-Release auf beiden Emulatoren aktualisiert.

## Anrufe von unbekannten Kontakten (26.12.2026)

- Ursache: Jami-Daemon verwarf ICE-/SIP-Anfragen von Peers, die nicht in der Kontaktliste des Empfängers stehen (`Discarding ICE request from unauthorized peer`), weil `DHT.PublicInCalls` standardmäßig `false` ist.
- Fix: Senior-Konten setzen `DHT.PublicInCalls=true` bei der Erstellung und bestehende Konten beim Start über `setAccountDetails` (nur einmal pro Prozess, falls noch nicht gesetzt). Damit werden Anrufe von nicht gespeicherten Kontakten angenommen.
- `SeniorCallFragment` zeigt für nicht bestätigte/unbekannte Kontakte (Status != CONFIRMED) den Namen **„Unbekannter Anrufer“**; bekannte Kontakte weiter mit lokalem Namen/Profilnamen.
- `NotificationServiceImpl`: Null-Guard für fehlende Konversation bei unbekannten Anrufern, damit Benachrichtigung/Foreground-Service nicht abstürzt.
- Auf Emulatoren geprüft: Kontakt nur auf Gerät A, nicht auf Gerät B; Anruf von A → B öffnet auf B den großen Anrufbildschirm mit „Unbekannter Anrufer“, „Annehmen“ und „Ablehnen“; Daemon akzeptiert ICE (`Accepting ICE request`).
- ARM64-Release aktualisiert: SHA-256 `f4ed4c9bea7e372a85fc9eb531c92007da8ed401bf8a61562671fc50f8746ee7`.

## Anrufstatus für Anrufer (27.12.2026)

- `Call.CallStatus` um `PEER_BUSY` erweitert; `Call.lastDetailCode` speichert den SIP-Detailcode aus `CallService.callStateChanged`.
- `CallPresenter` behandelt Terminalzustände (HUNGUP/BUSY/PEER_BUSY/FAILURE/INACTIVE/OVER) jetzt zentral: zuerst `view.updateCallStatus(state)`, dann Finish. `currentCallDetailCode()` für die View.
- `SeniorCallFragment`: „Telefon klingelt…“ bei RINGING; „Anruf abgelehnt“ bei Decline/HUNGUP ohne Verbindung; „Anrufer hat nicht reagiert“ bei PEER_BUSY/Timeout (lokaler 30-s-Timer plus Daemon-Timeout), Anzeige bleibt 5 s mit ausgeblendeten Buttons, dann Rückkehr zum Startbildschirm. Lokales Auflegen schließt sofort. Auf Emulatoren geprüft: Klingeln, Ablehnen → „Anruf abgelehnt“, Nichtannahme → nach 30 s „Anrufer hat nicht reagiert“.
- ARM64-Release aktualisiert: SHA-256 `50b04e6eff0b3255ec127563b91eb0b085dc863b7a48448ab646a90a1faf842a`; x86_64-Release auf beiden Emulatoren installiert.

## Letzte UX-Fixes (27.12.2026)

- Erststart-Namensdialog „Wie heißen Sie?“ (einmalig, mit „Später“) + sichtbarer großer Button „Namen einrichten“, solange kein eigener Name gespeichert ist; eigener Name bleibt in „Meine ID zeigen“ änderbar.
- Anrufbestätigung: Tipp auf Kontakt zeigt großen Dialog „Möchten Sie NAME anrufen?“ mit „Anrufen“/„Abbrechen“.
- Kontakte alphabetisch nach Anzeigename sortiert (lokaler Name/Profilname); `contactDisplayNames` bleibt über Rebuilds erhalten.
- Verpasste Anrufe: `SeniorCallFragment` speichert unbeantwortete eingehende Anrufe in `senior_missed_call`; Startbildschirm zeigt große Karte „Verpasster Anruf von NAME“ mit „Zurückrufen“ und „OK“ (auch für unbekannte Anrufer per ID rückrufbar).
- Endmeldungen: „Keine Antwort“ statt „Anrufer hat nicht reagiert“; Anzeige jetzt 8 s mit großem „OK“-Button zum sofortigen Schließen.
- Auf Emulatoren geprüft: Anrufbestätigung, Klingeln, Ablehnen + OK, Timeout → „Keine Antwort“ + OK, verpasster Anruf auf Gegenseite mit „Zurückrufen“/„OK“.
- ARM64-Release aktualisiert.

## Kein Heads-Up über eingehendem Anrufbildschirm (27.12.2026)

- `JamiApplication.isAppInForeground` ergänzt. `NotificationServiceImpl` nutzt im Senior-Build bei eingehendem Anruf im Vordergrund den Kanal `current_call` (IMPORTANCE_DEFAULT, ohne FullScreenIntent, ohne HIGH_PRIORITY/INSISTENT) statt `incoming_call2` (IMPORTANCE_HIGH). Dadurch erscheint keine Heads-Up-Benachrichtigung über „Eingehender Anruf“/Name/Annehmen/Ablehnen. Im Hintergrund/gesperrten Zustand bleibt der hohe Kanal mit FullScreenIntent erhalten.
- Auf Emulator per Screenshot geprüft: oberer Bereich mit „Eingehender Anruf“, Name sowie Annehmen/Ablehnen vollständig sichtbar; `dumpsys notification` zeigt `channel=current_call`, `importance=3`.
- ARM64-Release aktualisiert.

## Benachrichtigungen im Vordergrund + Markenfix + Anruf-Kacheln (27.12.2026)

- Eingehender Anruf im Vordergrund: `NotificationServiceImpl.handleCallNotification` postet/startet bei `BuildConfig.SENIOR_MODE && isAppInForeground` weder Call-Notification noch `CallNotificationService` (kein Heads-Up, keine FGS-Call-Benachrichtigung, keine Überdeckung des Anrufbildschirms). `currentCalls` bleibt für Hintergrund-Nutzung erhalten. `JamiApplication` ruft `onAppForegrounded()`/`onAppBackgrounded()`; beim Wechsel in den Vordergrund werden bestehende Call-Notifications/der Call-FGS per `ACTION_STOP` + `KEY_FORCE_STOP` entfernt. Beim Wechsel in den Hintergrund wird die Call-Notification wiederhergestellt.
- `CallNotificationService`: auf Android 14+ werden beim Start nur noch `PHONE_CALL` (+ ggf. `MEDIA_PROJECTION`) als FGS-Typen angefordert, nicht mehr Mikrofon/Kamera. Das behebt `SecurityException: Starting FGS with type microphone ... requires ... eligible state` bei Hintergrund-Anrufen (API 36/37).
- „Läuft im Hintergrund“-Notification: Ursache für „Jami läuft derzeit im Hintergrund“ war `values-de-rDE/strings.xml` (de-DE ist spezifischer als `values-de`). Alle deutschen Ressourcen von Jami auf OpenCom bereinigt; `notif_background_service` heißt jetzt überall „OpenCom ist bereit für Anrufe“ (EN: „OpenCom is ready for calls“), Kanal „Anrufbereitschaft“ (EN: „Call readiness“). Andere Sprachen ebenfalls ohne Jami im Hintergrunddienst-Text. Die persistente Benachrichtigung bleibt technisch nötig, damit der Daemon im Hintergrund erreichbar bleibt; Text/Silent-Kanal wurden vereinheitlicht und verständlicher gemacht.
- Kontakt-Kacheln: neue `item_senior_contact.xml` mit großem grünem Button, Telefon-Symbol (52dp) links, Kontaktname fett und klarer zweiter Zeile „Anrufen“; Untertitel „Zum Anrufen auf einen Namen tippen.“; ContentDescription weiter „Anrufen: NAME“. `showContactPicker` sortiert jetzt ebenfalls alphabetisch nach Anzeigename.
- Emulator-Tests: Im Vordergrund kein `id=1001`-Call-Notification-Eintrag (nur persistente `id=1`-Service-Notification), Anrufbildschirm komplett frei; im Hintergrund erscheint `id=1001` mit `incoming_call2` (importance 4) und verschwindet beim Öffnen der App; Kontakt-Kachel per Screenshot geprüft. API-36-FGS-Fehler behoben und Hintergrund-Notification verifiziert.
- ARM64-Release aktualisiert.

## Erneuter Rentner-Test + gefundene Fixes (27.12.2026)

- Testablauf auf beiden x86_64-Emulatoren: Anruf antippen/Abbrechen, Klingeln, Ablehnen + „Anruf abgelehnt“/OK, Annehmen + aktive Ansicht (Mikrofon umschalten), Auflegen + „Anruf beendet“/OK, Hintergrundanruf, App aus Hintergrund öffnen, Timeout + „Keine Antwort“, verpasster Anruf + „Zurückrufen“, Kontaktverwaltung (ansehen/Abbrechen), „Meine ID zeigen“, „Kontakt hinzufügen“ (QR/ID-Dialoge), Schriftgröße 1,3.
- **Kritischer Fund + Fix:** Klingelte ein Anruf im Hintergrund und der Nutzer öffnete OpenCom über das App-Icon (statt über die Benachrichtigung), blieb der Startbildschirm sichtbar; der Anruf klingelte weiter, aber kein Anrufbildschirm erschien. Ursache: `SeniorHomeActivity.resumeActiveCallIfNeeded()` nutzte nur `CallService.activeConference()`, das einfache eingehende RINGING-Anrufe nicht enthält. Neu: `CallService.incomingRingingCall()` (calls- und conferences-Map) und `resumeActiveCallIfNeeded()` nutzt Conference-/Call-ID passend. Retest: App öffnen zeigt sofort „Eingehender Anruf“ mit Annehmen/Ablehnen, Call-Notification `id=1001` verschwindet.
- **Kritischer Fund + Fix:** Bei Systemschriftgröße 1,3 wurde der Dialog „Meine OpenCom-ID“ höher als der Bildschirm; „Schließen“ war abgeschnitten. `showSeniorDialog()` misst den Inhalt jetzt und begrenzt die Dialoghöhe auf 82 % der Bildschirmhöhe; der Inhalt scrollt. Retest: „Schließen“ nach Scrollen vollständig sichtbar und bedienbar.
- Weitere Beobachtungen: „Kontakte verwalten“-Dialoge und „Kontakt hinzufügen“-Dialoge vollständig sichtbar; verpasster Anruf erzeugt nach ~30 s Timeout die große Karte „Verpasster Anruf von NAME“ mit „Zurückrufen“/„OK“; Rückruf startet direkt und Gegenseite zeigt „Eingehender Anruf“; nach Ablehnen erscheint beim Rückrufer „Anruf abgelehnt“ mit OK; Kontakt-Kacheln klar mit Telefon-Symbol und „Anrufen“.
- ARM64-Release aktualisiert.

## WLAN „Person ist in der Nähe“ + NFC (27.12.2026)

- **WLAN-Erkennung:** `SeniorNearbyDiscovery` sendet alle 1,5 s ein kleines UDP-Paket (Port 47825, Broadcast + Multicast 239.255.42.99) mit OpenCom-ID und eigenem Namen, solange der Startbildschirm sichtbar ist. Kein Server, kein QR, keine ID-Eingabe. `SeniorHomeActivity` zeigt oben eine große Karte „NAME ist in der Nähe“ + „Kontakt hinzufügen“; nach Bestätigung werden `addContact` + `sendTrustRequest` mit VCard-Namen ausgeführt. Bereits bekannte Kontakte werden ausgeblendet; nach 7 s ohne Paket verschwindet der Peer; Lebenszyklus `onStart`/`onStop`, MulticastLock + `CHANGE_WIFI_MULTICAST_STATE`/`ACCESS_LOCAL_NETWORK`; Neustart nach Berechtigungsdialog. Auf beiden Emulatoren (10.0.2.16/17, gleiches WLAN) vollständig getestet: Karte erscheint, Bestätigungsdialog, Kontakt wird angelegt, bei frischem Gegenkonto erscheint Kontaktanfrage.
- **NFC:** `SeniorNfcHceService` (HostApduService, AID D2760000850101, NDEF Type 4 Tag, NDEF external record `opencom.app:contact` mit ID + Name) und `SeniorNfcActivity` (ReaderMode NFC-A/B, liest NDEF, zeigt großen Halte-Bildschirm mit NFC-Symbol, Hinweis „beide Handys entsperrt und OpenCom geöffnet“, NFC-aus-Dialog mit Einstellungen-Button). In „Kontakt hinzufügen“ erscheint bei NFC-Hardware der Button „NFC: Handys aneinander halten“; Ergebnis öffnet den bekannten Hinzufügen-Dialog mit vorausgefüllter ID und Name. Manifest: NFC-Permission, NFC/HCE-Features optional, HCE-Service mit BIND_NFC_SERVICE, `res/xml/senior_nfc_aid.xml`. HCE-NDEF-Protokoll mit Robolectric-Test `SeniorNfcHceServiceTest` (2/2 grün) geprüft: SELECT AID, CC-Datei, NDEF-Datei, Länge, Record-Inhalt. Emulator hat keine NFC-Hardware; echter Gerätetest (Pixel 10) steht aus.
- **Hinweis:** `FLAG_READER_SKIP_NDEF_CHECK` bewusst nicht verwendet, damit die Plattform die Ndef-Technologie ergänzt und `Ndef.get(tag)` funktioniert.
- Ein Add-contact-Dialog erklärt zusätzlich: „Ein anderes Handy im gleichen WLAN erscheint automatisch auf dem Startbildschirm.“
- ARM64-Release aktualisiert.

## Kontaktanfragen, Kurz-IDs, Netzwerkwechsel-Recovery & Opus (27.12.2026)

- **Kontaktanfrage nicht angekommen / Zuverlässigkeit:** `SeniorHomeActivity` speichert ausgehende Anfragen in `senior_outgoing_requests` und zeigt eine große Karte „Kontaktanfrage an NAME gesendet“ mit „Erneut senden“ und „Abbrechen“. Automatischer Resend nach 20 s, maximal 3 Mal, solange der Kontakt nicht bestätigt ist; bei Bestätigung wird die Karte entfernt. `NotificationServiceImpl` nutzt für Trust-Request-Dedup jetzt konsistent `request.uri.rawRingId` (vorher `rawUriString`, wodurch `removeRequestPreferences` den Key nicht entfernte und spätere Anfragen unterdrücken konnte).
- **Kurz-IDs:** Senior-Auto-Accounts registrieren automatisch eine 5-stellige Kurz-ID (Buchstaben ohne l/0/o/1 + Ziffern 2-9, SHA-256-abgeleitet, bei Kollision 6/7 Zeichen) über den Jami-Namensdienst `ns.jami.net` (`AccountService.registerName` mit `ACCOUNT_SCHEME_NONE`). Anzeige in „Meine ID zeigen“ als große Kurz-ID inkl. Kopieren/Teilen; QR bleibt Voll-ID. Eingabe im „Kontakt hinzufügen“-Dialog akzeptiert Kurz-ID oder 40-Hex-ID: Kurz-ID wird per HTTPS (`findRegistrationByName`/`lookupNameDirect`) aufgelöst, während der Suche Button „Suche…“, Fehlertexte für nicht gefunden/Netzwerk. Emulator-Test: Emu1 `a7h2d`, Emu2 `5f6gd`; Emu2 fügt Emu1 per `a7h2d` hinzu, Name wird aus VCard „Noah“/„Artur“ übernommen, Emu1 erhält „Kontaktanfrage von Noah“, nach Annehmen Kontakte auf beiden Seiten; Emu1 zeigte währenddessen Karte „Kontaktanfrage an 5f6gd gesendet“ mit „Erneut senden“/„Abbrechen“.
- **Audio bricht bei Netzwerkwechsel:** `DaemonNetworkMonitor` meldet `hardware.networkInterfaceChanged()` jetzt zuverlässig und entprellt bei `onAvailable` (700 ms), Link-Property-Änderungen (350 ms) und Transport-/Capabilities-Wechsel (500 ms), zusätzlich zu bestehenden ICE/SIP-Handover-Routinen. Im Daemon trackt `SocketPair` den Zeitstempel des letzten gültigen RTP-Pakets (`lastRtpReceivedMs`, über `RtpSession`), und `SIPCall` hat einen Media-Watchdog (1 s Tick, 5 s Stall-Timeout, 9 s Start-Grace, 7 s Recovery-Cooldown), der bei ausbleibendem Audio `beginCallRecovery(true)` auslöst (z. B. Mobilfunk-Tower-Wechsel ohne Android-Netzwerk-Callback). Emulator-Test mit laufendem Anruf + Flugmodus 9 s auf Emu1: Emu2-Logs „Audio media stalled (no RTP for more than 5000 ms); reconnecting media transport“, „Reconnecting SIP and ICE after a network change“, neue SIP-Channels, Call bleibt „Verbunden“ und UI zeigt weiter die laufende Zeit (kein Auflegen nötig).
- **Stabile Audioqualität:** Senior-Accounts konfigurieren per `AccountService.configureSeniorAudioCodec` Opus als einzigen aktiven Codec mit 32 kbit/s (`CodecInfo.bitrate=32000`, `CodecInfo.sampleRate=48000`). Native `MediaEncoder` übernimmt den Audio-Codec-Bitrate-Wert jetzt tatsächlich (`encoderCtx->bit_rate`, Clamp 8–64 kbit/s, Opus-Default 32000) und setzt Opus auf `application=voip`; FEC (10 % initial, RTCP-packet-loss-adaptiv) bleibt aktiv. Beide Senior-Geräte verhandeln damit denselben robusten Opus-Codec.
- **Hinweis:** BLE-Nähe-Suche/NFC bleiben unverändert; echte Pixel-10-/Android-17-Tests für Funkzellenwechsel, Carrier-Wechsel (Vodafone/Telekom) und Audio-Routing stehen weiter aus.
- ARM64-Release mit neuem native Daemon gebaut und aktualisiert.

## Bildschirmgrößen-Test & responsive Korrekturen (27.12.2026)

- Getestet per `wm size`/`wm density`/`font_scale` auf dem x86_64-Emulator:
  - **360x640 dp (720x1280 @320, kleine/ältere Geräte):** Startbildschirm, Kontakt-Kachel, Dialoge, eingehender Anruf und aktiver Anruf vollständig sichtbar; auch mit Systemschrift 1,3.
  - **320x568 dp (640x1136 @320, sehr klein):** Zwei echte Probleme gefunden und behoben: (1) Auf dem Startbildschirm blieb nur ein angeschnittener Kontakt-Bereich; neue kompakte Kopf-/Fußzeile (`applyCompactHomeLayoutIfNeeded`, nur bei Höhe < 620 dp) vergrößert den Kontaktbereich, Kontakt-Kachel passt vollständig. (2) Auf dem Anrufbildschirm wurde „Auflegen“ unten abgeschnitten; Anruf-Layout in `ScrollView` mit `fillViewport` verpackt und Button-Mindesthöhen über `values/senior_dimens.xml` (88/100 dp) plus `values-h600dp` (108/124 dp) responsiv gemacht; aktiver Anruf zeigt alle drei Buttons vollständig.
  - **Pixel 5 / 393x850 dp:** unverändert gut.
  - **Pixel 10 Pro XL / 448x997 dp (1344x2992 @480):** Startbildschirm, Kontakt-Kachel, „Meine ID“ mit Kurz-ID, Kopieren/Teilen/Schließen vollständig sichtbar.
  - **Tablet / 800x1280 dp (1600x2560 @320):** vorher gestreckte Vollbreite; jetzt Home-Inhalt auf 560 dp zentriert (Side-Padding via WindowInsets) und Dialogbreite auf max. 560 dp begrenzt; funktioniert sauber als zentrierte Telefon-Spalte.
- **Hinweise:** „Meine ID zeigen“ ist auf kleinen Bildschirmen scrollbar (Dialog auf 82 % Höhe begrenzt); NFC-Bildschirm konnte auf Emulator ohne NFC-Hardware nicht visuell getestet werden; echte Geräte mit Display-Zoom/Gesten-Navigation/Notch bleiben zu prüfen.
- ARM64-Release aktualisiert.

## Audio-Ausgabe-Auswahl & Bitraten-Glitch-Fix (27.12.2026)

- **Audioausgabe im Senior-Anruf:** Der bisherige Lautsprecher-Toggle ist jetzt ein großer Button **„Ton: <aktuelles Gerät>“** (z. B. „Ton: Lautsprecher“ oder „Ton: Pixel Buds Pro“). Tippen öffnet den großen Dialog **„Ton ausgeben über“** mit allen verfügbaren Kommunikationsgeräten: Lautsprecher, Telefon-Ohrhörer, kabelgebundene Kopfhörer und **jedes einzeln verbundene Bluetooth-/BLE-Gerät** (Name + Geräte-ID; bei zwei gleichen Namen Durchnummerierung). Aktuelle Ausgabe ist mit „(aktuell)“ markiert.
- **Technik:** `HardwareServiceImpl` nutzt auf Android 12+ `AudioManager.getAvailableCommunicationDevices()` / `setCommunicationDevice(AudioDeviceInfo)` statt der alten Telecom-/SCO-Pfade; `AudioDeviceCallback` aktualisiert die Liste bei Verbindungsänderungen; `clearCommunicationDevice()` beim Auflegen. `SeniorCallFragment` verarbeitet `updateAudioState` und zeigt die Auswahl. Emulator-Test: Dialog und Button erscheinen; Emulator hat nur Lautsprecher, daher „Kein anderes Ton-Gerät gefunden“; Bluetooth-/Mehrgeräte-Auswahl muss auf den Pixel-10-Geräten geprüft werden. Der klassische Pfad (API < 31) bleibt als Fallback erhalten.
- **Kurzes abgehacktes Audio bei Bitratenänderung:** Ursache war die dynamische RTCP-Paketverlust-/FEC-Anpassung von `AudioRtpSession` (änderte den Opus-Encoder während des Anrufs) sowie ggf. CBR/VBR-Wechsel. Jetzt: `AudioRtpSession::adaptQualityAndBitrate()` ändert den Encoder während eines Anrufs nicht mehr; Opus läuft mit festem **32 kbit/s CBR**, `application=voip`, FEC fix 10 %. `MediaEncoder::setPacketLoss` wird zur Laufzeit nicht mehr aufgerufen. Zusätzlich wird `configureSeniorAudioCodec` nur einmal pro Prozess und nie während eines aktiven Anrufs ausgeführt (`SeniorHomeActivity` prüft `mCallService.hasActiveCalls()`, `AccountService` hat globales Set). Damit keine Bitraten-/Encoder-Neukonfiguration mitten im Gespräch → kein ~1-s-Aussetzer mehr.
- ARM64-Release mit neuem native Daemon gebaut und aktualisiert.

## F-Droid-Buildvorbereitung & Release-naher Debug-Build (27.12.2026)

- **Neuer BuildType `releaseLog`:** `./gradlew :app:assembleNoPushReleaseLog -Parchs=arm64-v8a` erzeugt `de.opencom.app.debug` / Label `OpenCom Debug` / `versionName 20261226-01-debug`, `isDebuggable=true`, gleiche R8-Optimierung + `shrinkResources` + ProGuard-Regeln wie Release, Signierung mit lokalem Release-Key falls vorhanden. Neues `BuildConfig.OPENCOM_RELEASE_BEHAVIOR` (default true, debug false) hält den RxJava-Fehlerhandler identisch zum Release, obwohl `BuildConfig.DEBUG=true` (debugger/run-as/logcat). Eigener Paketname erlaubt Installation neben dem Release; App-Daten getrennt.
- **F-Droid-Vorbereitung im Build:**
  - Release-Signierung nur noch aktiv, wenn `keystore.properties` + Store-Datei existieren und nicht `-PopencomNoSigning=true`; ohne Keystore entsteht ein unsigniertes Release-APK (`app-noPush-release-unsigned.apk`) für F-Droid-Signierung. Getestet mit `-PopencomNoSigning=true -PopencomSkipCollabEditor=true`.
  - Neues `-PopencomSkipCollabEditor=true` überspringt `npm ci`/Collab-Editor-Assets (für Offline-/F-Droid-Build).
  - `-PopencomVersionCode` / `-PopencomVersionName` überschreiben Version.
  - Firebase/Huawei/UnifiedPush-Flavors, -Quellen, -Abhängigkeiten, Huawei-Maven-Repo/AGConnect-Plugin und Firebase-Analytics-Meta-Tags entfernt; `noPush` ist einziger Flavor. JitPack/Huawei-Repos aus Root-Gradle entfernt.
  - `.gitignore`: `keystore.properties`, `*.keystore`, `*.jks`, `keystore.bin` geschützt; `keystore.properties` erscheint nicht mehr als untracked.
- **APKs:** `OpenCom-release-arm64.apk` (SHA-256 `194388e5a814821bb5ab76afba9988ae10ea8fd908e2f894490d0ab55cc13150`) und `OpenCom-debug-arm64.apk` (releaseLog, SHA-256 `75675ee11db076f364b8c336050deac2b2b371daa4f801c64296f4e19ea5620a`), beide v2-signiert, arm64-v8a; x86_64-Release auf beiden Emulatoren installiert.
- **Noch offen für echte F-Droid-Einreichung:** öffentliches Git-Repo/Tag mit allen Änderungen inkl. Daemon-Submodul-Commit; F-Droid-Metadaten (`de.opencom.app.yml`, Beschreibung, Screenshots, Changelog, Lizenz); reproduzierbares Build-Rezept für nativen Daemon/Contrib + Toolchain (NDK 30/AGP 9.5/compileSdk 37); Signaturwechsel-Hinweis für bestehende Installationen (F-Droid-Key ≠ lokaler Key → Neuinstallation); VersionCode pro Release erhöhen.

## Rentner-UX Runde: Einrichtung, Nähe-Kontakte, Anrufliste, Gerätewechsel (28.12.2026)

- **Ersteinrichtung reduziert:** Statt mehrerer gleichzeitig sichtbarer Buttons (Mikrofon, Benachrichtigungen, Name) gibt es jetzt einen einzigen geführten orangefarbenen Button für den jeweils nächsten Schritt: Mikrofon erlauben → Benachrichtigungen erlauben/einschalten → Netzwerk erlauben → Bluetooth erlauben → Bluetooth einschalten → Namen einrichten. Der automatische Namensdialog erscheint erst, wenn die wesentlichen Berechtigungen/Bluetooth bereit sind. Dauerhaft abgelehnte Berechtigungen führen über den großen Button in die App-Einstellungen statt in einen wirkungslosen erneuten Dialog. `BLUETOOTH_ADMIN` ist jetzt ohne `maxSdkVersion=30` deklariert, damit MIUI-`PowerKeeperPolicy` die BLE-Suche nicht mit `SecurityException: Need BLUETOOTH_ADMIN permission` abbricht (Redmi-Note-9-Nachtest steht aus).
- **Kontakt hinzufügen standardmäßig „In der Nähe“:** Der große Button öffnet den dynamischen Dialog **„Kontakt in der Nähe“**: gefundene Handys erscheinen automatisch als große grüne Buttons `NAME hinzufügen`; Bluetooth-aus, fehlende Berechtigung und fehlendes Bluetooth werden direkt mit passenden großen Buttons erklärt. NFC (`Handys aneinander halten`) bleibt primär, wenn das Gerät NFC hat. **QR-Code scannen** und **ID eingeben** liegen jetzt unter **„Weitere Möglichkeiten“**. Auf beiden Emulatoren getestet: Peer erscheint im Dialog, Bestätigungsdialog, Kontaktanfrage, Annehmen; „Weitere Möglichkeiten“ öffnet QR/ID.
- **Anrufliste und mehrere verpasste Anrufe:** Neuer lokaler Speicher `SeniorCallLog` (`senior_call_log`, max. 40 Einträge, nur auf dem Gerät) für eingehende/ausgehende/angenommene/abgelehnte/verpasste/keine-Antwort/abgebrochene/fehlgeschlagene Anrufe. **„Letzte Anrufe“ ist jetzt ein kleines Untermenü:** Auf dem Startbildschirm erscheint nur ein sekundärer großer Button **„Letzte Anrufe“** (ausgeblendet, solange keine Einträge existieren). Er öffnet einen scrollbaren Dialog mit den letzten 12 Anrufen (Name, Status, Uhrzeit bzw. Datum); Tippen fragt wie gewohnt „Möchten Sie NAME anrufen?“ und ruft zurück. Die bestehende verpasste-Anruf-Karte mit „Zurückrufen“/„OK“ bleibt für den letzten verpassten Anruf erhalten; mehrere verpasste Anrufe stehen im Untermenü. Auf Emulatoren getestet: Ablehnen („Abgelehnt“), Timeout („Keine Antwort“ beim Anrufer, „Verpasst“ beim Empfänger), Annehmen („Ausgehend“/„Angenommen“), Rückruf per Tipp auf einen Historieneintrag, Untermenü auf kleinem Bildschirm.
- **Gerät wechseln / Sicherung:** In „Meine ID zeigen“ → **„Gerät wechseln“** gibt es **„Sicherung erstellen“** (speichert eine `.jac`-Datei über den Android-Dateiauswahldialog, z. B. in Downloads) und **„Sicherung einlesen“** (Datei auswählen, Bestätigung „Das jetzige Konto … wird ersetzt“, Import in den Daemon, anschließend wird das bisherige Konto entfernt). Der Import stellt Konto-Identität, Kurz-ID, Profil und Kontakte aus dem Jami-Archiv wieder her; lokale Zusatzdaten wie eigene Kontakt-Aliase, Anrufliste und der lokal gespeicherte eigene Name sind nicht Teil des Jami-Archivs. **Sicherheitshinweis:** Die Sicherung wird bewusst unverschlüsselt erzeugt (nur für Senior-Konten ohne Passwort), enthält den Kontoschlüssel und wird im Dialog rot gewarnt: geheim aufbewahren und nicht weitergeben. Auf Emulatoren getestet: Export nach Downloads, Import auf zweitem Emulator, Erfolgsdialog, Kurz-ID `swfca` wiederhergestellt, Kontakt wieder vorhanden, altes Konto entfernt.
- **Tests:** `SeniorCallLogTest` (2 Tests) neu; zusammen mit `SeniorNearbyDiscoveryTest` (2) und `SeniorNfcHceServiceTest` (2) alle 6 grün. Emulator-Tests (x86_64 `releaseLog`) für die neuen Abläufe durchgeführt; echte Geräte/Oma-Test und Redmi-Nachtest stehen noch aus.
- **Finale ARM64-APKs (v2-signiert, arm64-v8a, VersionCode 510 / VersionName 20261226-01):**
  - `OpenCom-release-arm64.apk` (`de.opencom.app`, Label `OpenCom`), SHA-256 `b259ebdcb111080dd3215c60af7a3237bf5deda1ae411313ac7f7f43c28f6126`.
  - `OpenCom-debug-arm64.apk` (`de.opencom.app.debug`, Label `OpenCom Debug`, releaseLog), SHA-256 `3ad47c96e0e0e59bf66616b9f5e6419a2b872b34bf98f8da9f5f3d4bbeb56088`.
- **Weiterhin offen:** Filter für Kontaktanfragen von Unbekannten (Anrufe unbekannter Peers sind seit 28.12. standardmäßig blockiert), F-Droid-Einreichung (öffentliches Repo/Tag inkl. Daemon-Submodul, Rezept/Metadaten, Signaturwechsel-Hinweis), echte Hardware-/Oma-Tests (u. a. Redmi-Note-9-BLE mit neuer Manifest-Berechtigung, Pixel-10-NFC/BLE/Audioauswahl, gesperrter Bildschirm/Akkuoptimierung).

### Rentner-Klicktest (28.12.2026)

- **Frischstart auf Emulator (Debug-Daten gelöscht):** Drei Systemdialoge nacheinander (Mikrofon → Geräte in der Nähe → Benachrichtigungen), danach „Wie heißen Sie?“; Tastatureingabe schiebt den Dialog nach oben, „Speichern“ bleibt sichtbar. Nach Speichern erscheint sofort „Oma ist in der Nähe“ mit großem „Kontakt hinzufügen“; Kontaktanfrage senden, Gegenseite nimmt an, Kontakt erscheint als große grüne Kachel. Ausgehender Anruf, Annehmen, aktiver Anruf (Mikrofon stumm/laut, Ton-Button), Auflegen und „Anruf beendet“/OK funktionierten; „Letzte Anrufe“ öffnete danach das Untermenü mit „Oma – Ausgehend · 01:07“.
- **Kritischer Fund + Fix (Annehmen/Ablehnen abgeschnitten):** Mit dem neuen vierten unteren Button und gleichzeitiger Nähe-Karte + Kontaktanfrage lag die Karte „Kontaktanfrage von …“ zwar oben, aber **Annehmen/Ablehnen** unterhalb des sichtbaren Bereichs; ein Rentner müsste ahnen, dass er scrollen muss. Behoben durch neue Reihenfolge im ScrollView: Kontaktanfragen → eigene ausgehende Anfragen → verpasste Anrufe → Kontakte → Nähe-Karte → Leerer-Hinweis. Zusätzlich wird der Leerer-Hinweis ausgeblendet, sobald eine andere Karte sichtbar ist. Nach Neuinstallation im Test: „Annehmen“/“Ablehnen“ stehen sofort oben und sind vollständig sichtbar.
- **Weiterer Fund + Fix:** Bei unbekanntem Gerätenamen zeigte die Karte „Ein Gerät in der Nähe ist in der Nähe“. Fallback-Text auf „Ein Gerät“ geändert → „Ein Gerät ist in der Nähe“.
- **Kleiner Bildschirm (320×568 dp, 640×1136 @320 dpi):** Mit vier unteren Buttons (Kontakt hinzufügen, Kontakte verwalten, Letzte Anrufe, Meine ID zeigen) bleiben Kontakt-Kachel und alle Buttons vollständig sichtbar; „Letzte Anrufe“-Dialog mit Eintrag und „Schließen“ passt vollständig. „Gerät wechseln“ liegt im „Meine ID“-Dialog unterhalb des ersten Bildschirms, ist aber scrollbar und „Schließen“ bleibt erreichbar.
- **Bewertung:** Täglicher Ablauf (Kontakt antippen → Anrufen bestätigen → Annehmen/Auflegen; Anrufliste; Kontakt hinzufügen in der Nähe) ist für einen Rentner klar und mit großen Flächen bedienbar. System-Berechtigungsdialoge und Ersteinrichtung bleiben für ungeübte Nutzer am ehesten Hilfe-bedürftig; echte Oma-/Hardware-Prüfung steht weiter aus. Die neuen ARM64-APKs oben enthalten die Korrekturen aus diesem Klicktest.


## Nur bestätigte Kontakte können anrufen (28.12.2026)

- **Umstellung:** Senior-Konten setzen `DHT.PublicInCalls=false` bei der Neuanlage, beim Backup-Import und per Migration für bestehende Konten (`SeniorHomeActivity`, Log „Incoming calls restricted to confirmed contacts“). Der Daemon prüft weiterhin `isAllowed(cert, allowPublicIncoming)` und verwirft ICE-Anfragen unbekannter Peers, bevor die App klingelt oder eine Anrufbenachrichtigung erscheint.
- **Emulator-Test:** Bestehende Konten wurden beim Start migriert. Bestätigter Kontakt ruft an → Klingeln/Annehmen funktioniert weiterhin. Neues Gegenkonto sendet Kontaktanfrage → „Annehmen“ auf der Gegenseite funktioniert weiterhin (Trust-Requests sind nicht von `PublicInCalls` betroffen). Danach Kontakt auf Empfängerseite entfernt, Anruf vom weiterhin bestätigten Anrufer: Empfänger bleibt auf dem Startbildschirm, keine CallActivity, keine Anrufbenachrichtigung; Daemon-Log `Discarding ICE request from unauthorized peer`; Anrufer bleibt bei „Wird angerufen…“ und kann auflegen. Eine Kontaktanfrage-Benachrichtigung kann weiterhin erscheinen (Schutz dagegen ist der noch offene Punkt „Kontaktanfragen nur per Einladung/Nähe“).
- **Folge:** Der bisherige „Unbekannter Anrufer“-Bildschirm bleibt nur als Fallback im Code, wird bei Standardkonten aber nicht mehr erreicht. Wer wieder Anrufe von Unbekannten erlauben will, müsste später einen bewusst versteckten Helfer-Schalter ergänzen.
- **APKs neu gebaut (v2-signiert, arm64-v8a):** `OpenCom-release-arm64.apk` SHA-256 `ac542935c35bd434e135760e1f5d90dc28ff42f9fa079f796a99b6ed63f0aa51`; `OpenCom-debug-arm64.apk` SHA-256 `bd363b05917a29cb64b4176a72cf608772f6a2993b2b98d9e4d8e5252ba208c4`.

## Audit-Fixes (28.12.2026, nach Security-Audit)

- **Backup verschlüsselt:** Export/Import verlangen jetzt ein Passwort (min. 8 Zeichen); Export nutzt Jami-`password`-Schema, Import setzt `Account.ArchivePassword`; Größenlimit 32 MB; Fehler-/Erfolgsdialoge werden verzögert nach Progress-Dismiss gezeigt (ANR-Fix). UI-Dialog auf Emulator geprüft; Ende-zu-Ende-Passwort-Export/-Import noch nachzutesten.
- **Exportierte Alt-Komponenten:** `ShareActivity` und `ImportArchiveReceiverActivity` sind im Senior-Build nicht mehr exportiert (Manifest-Placeholder; per adb `am start` mit SecurityException bestätigt).
- **Kontakt-Sicherheit:** Kontaktanfragen zeigen generischen Titel, „Name laut Gerät (nicht geprüft)“, ID und Sicherheitswort; Anruf-/Kontaktbestätigungen und Kontaktverwaltung zeigen Sicherheitswort + ID; Namen auf 60 Zeichen/Steuerzeichen bereinigt.
- **Mengenbegrenzung:** Startbildschirm zeigt max. 30 Kontakte + „Weitere Kontakte anzeigen“; max. 20 offene Anfragen + „Weitere anzeigen“/„Alle weiteren ablehnen“; Kontaktauswahl 50er-Seiten; BLE-Peers max. 32 (Anzeige max. 20); Kontaktnamen in VCard weiter CR/LF-bereinigt.
- **Anruf-Recovery:** `DaemonNetworkMonitor` deaktiviert Konten bei aktivem Anruf nicht mehr nach 20 s; Timer auf 60 s erhöht und bei aktivem Anruf erneut geplant (Ursache des 503 nach ca. 17 s Flugmodus).
- **API-35-Crashfix:** `ContentUri.checkContentUriPermissionFull` nur noch ab API 35 (vorher Guard API 34).
- **WakeLock/Locale:** Anruf-WakeLock mit 12-h-Timeout; Dauerformatierung mit `Locale.ROOT`.
- **Langzeit-Soak:** Anruf 2 lief auf Emulatoren 1 h 05 min stabil (04:xx Uhr) ohne App-Crash/Media-Stall, dann durch Neuinstallation für den Fix-Test beendet.
- **Finale ARM64-APKs:** `OpenCom-release-arm64.apk` SHA-256 `5673ffcf5ae9df6b0277d7a47333bf61fa9853851df55f904c5d5cbc2cc2cf13`; `OpenCom-debug-arm64.apk` SHA-256 `ec920e437e868d05a033b1ef5f496ef340f36627749b5521f9a83d100e1c03c7`.
- **Weiter offen:** zentrale Notification-Permission-Checks (Alt-Jami), LinkPreview/Classic-UI, NFC/BLE-Opt-in, native Daemon/Contrib-Audit, App-Lock/Step-up, echte Hardware-/Redmi-Tests.

## UX-Korrektur Kontaktanfrage + lokale AES-256-GCM-Verschlüsselung (28.12.2026)

- **Kontaktanfrage wieder rentnerfreundlich:** Sicherheitswort/ID-Zeile aus der Anfragekarte entfernt; Anzeige wieder „Kontaktanfrage von NAME“ mit großen „Annehmen“/„Ablehnen“-Buttons. Auch Sicherheitswort/ID aus Anrufbestätigung, Kontaktverwaltung und Kontaktauswahl entfernt (nur noch Name).
- **Lokale Senior-Daten verschlüsselt:** Neue `SeniorSecureStore.kt` verschlüsselt Kontaktnamen, eigene Namenspräferenz, Anrufliste, verpasste Anrufe, ausgehende Anfragen und NFC-Kontaktdaten mit **AES-256-GCM** und nicht exportierbarem Android-Keystore-Schlüssel; Altwerte werden beim Start migriert, In-Memory-Cache vermeidet Keystore-Zugriffe im 1-s-Refresh.
- **SRTP:** bleibt vorerst AES-128; AES-256-SRTP erfordert GnuTLS/FFmpeg-GCM-Erweiterung und Kompatibilitäts-Fallback, nicht in diesem Schritt umgesetzt.
- **APKs:** Release `76421e12264d57972ae38f41f39e269df1c6fff8631d6b090866d84a5109f927`, Debug `2fb90cf51a3301c078a502b630a118a008957130306d0f796a21054f2e8165be`.

## Annäherungssensor: Bildschirm aus am Ohr (28.12.2026)

- `SeniorCallFragment` registriert `Sensor.TYPE_PROXIMITY`, wenn ein Annäherungssensor vorhanden ist. Nur bei aktivem, verbundenem Anruf **und** Ausgabe auf Ohrhörer (`INTERNAL`, also nicht Lautsprecher/Bluetooth/Kabel) wird bei „nah“ der Bildschirm über `PROXIMITY_SCREEN_OFF_WAKE_LOCK` abgeschaltet und der Helligkeits-WakeLock freigegeben. Bei „weg“, Wechsel auf Lautsprecher/Bluetooth oder Anrufende wird der Näherungs-WakeLock freigegeben und der Bildschirm wieder geweckt.
- Kein Sensor vorhanden (z. B. Emulator) → Funktion wird sauber übersprungen. Listener/WakeLocks werden in `onDestroyView` freigegeben; WakeLock-Timeout 12 h.
- **APKs:** Release `c7989749af93efa25dfdf2f01e42bfb9fb57152c900188d632ad5c5adc535cb1`, Debug `72fc0a1860f1f7cf872f13ee2be263998fe9cd837dc71bb638affc7d626eee17`.

## Sprachwahl Deutsch/Englisch (28.12.2026)

- **Erststart:** Beim ersten Öffnen erscheint ein großer bilingualer Dialog „Sprache wählen / Choose language“ mit „Deutsch“ und „English“ (nicht abbrechbar); Berechtigungsdialoge kommen erst danach.
- **Später änderbar:** In „Meine ID zeigen“ → „Sprache ändern“ / „Change language“; Auswahl wird in `ring_settings/senior_language` gespeichert und per `AppCompatDelegate.setApplicationLocales` sofort auf alle AppCompat-Activities angewendet.
- **Übersetzungen:** Vollständige englische `values-en/strings_senior.xml` (206 Keys, deckungsgleich mit Deutsch); bestehende Jami-Strings nutzen deren englische Ressourcen.
- **Getestet:** Frischstart auf Emulator → Sprachdialog → „English“ → App neu gestartet mit „Tap a name to call.“, „No contacts yet.“, „Add contact“, „Show my ID“; `senior_language=en` in Prefs. Build x86_64 releaseLog + ARM64 release/releaseLog erfolgreich.
- **APKs:** Release `030c41a87e6acd9d2f2264ab7c62da4fb00435d36937c54eb0d9b3af5fef3e0c`, Debug `dc5b18b532c79b732854549c6496fb366eea419f1e4ff0ebb32cda5affa66340`.

## Abgleich-Code bei Kontaktanfragen (28.12.2026)

- **Annehmen nur nach Code-Abgleich:** Tippt der Empfänger bei einer Kontaktanfrage auf „Annehmen“, öffnet sich ein großer Dialog „Code abgleichen“ mit einem 6-stelligen Code (z. B. `482 913`), Erklärung und Buttons „Code stimmt – Annehmen“ / „Abbrechen“. Erst der zweite Tap auf „Code stimmt – Annehmen“ akzeptiert die Anfrage.
- **Gleicher Code auf dem Sendergerät:** Die ausgehende Karte „Kontaktanfrage an NAME gesendet“ zeigt denselben Code groß unter „Abgleich-Code: …“ mit Hinweis, dass der andere denselben Code sehen muss. Code wird deterministisch aus beiden Jami-IDs (sortiert, SHA-256) berechnet, daher offline/ohne Server identisch auf beiden Geräten.
- **Kein Bypass per Notification:** Im Senior-Build hat die Kontaktanfrage-Benachrichtigung keine direkten Annehmen/Ablehnen/Blockieren-Aktionen mehr; Annehmen geht nur über die App mit Code-Dialog.
- **Übersetzungen:** Neue Strings auf Deutsch und Englisch ergänzt.
- **APKs:** Release `ba14fc43a3aa42e1b2208f77923961126ac61818a9f4e714f14d8a9d07952b53`, Debug `c4abda900520162f43d87bd418c34b095ecfdafb9c8409d6d45687e93cd4035e`; auf Redmi kopiert. Build erfolgreich; Ende-zu-Ende-Test mit zwei Geräten noch offen.

## F-Droid-Vorbereitung & Version 511 (28.12.2026)

- Version auf **VersionCode 511 / VersionName 20261228-01** erhöht; ARM64-Release + releaseLog neu gebaut und signiert.
- Unsigned-Release-Test erfolgreich: `:app:assembleNoPushRelease -Parchs=arm64-v8a -PopencomNoSigning=true -PopencomSkipCollabEditor=true` → `app-noPush-release-unsigned.apk` (de.opencom.app, 511, 20261228-01, arm64-v8a).
- F-Droid-Vorlage und Ablauf unter `fdroid/README.md` und `fdroid/de.opencom.app.yml.in` angelegt (Platzhalter für Repo-URL, Autor, E-Mail, Tag/Commit).
- **APKs:** Release `1402b033be3543281bd20dee2576a8631acaf9ab2cf902c78ba47bd777918d29`, Debug `ffb1591f88b81c34a2b507ff058f7204f6107a2f1e7cedd2dab7772a8e118ecd`; auf Redmi kopiert.
- **Offen:** öffentliches Quellcode-Repo + Daemon-Submodul-Commit + Tag; Autor/E-Mail für Metadaten; F-Droid-Buildserver-Test der Contrib-/NDK-Buildkette; Merge Request in `fdroiddata`.

## GitHub-Push-Fix: Testschlüssel entfernt (28.12.2026)

- Der erste lokale Commit enthielt aus dem eingebundenen Daemon `daemon/tools/asterisk/keys/*` und `daemon/test/unitTest/plugins/data/Test.key` (Test-Private-Keys). GitHub-Push-Protection lehnt solche Blobs ab.
- Diese Testschlüssel wurden aus dem Commit entfernt und der Commit amended: neuer Commit `1e11bdb6da5958b78b174331e538909085afbb46`, Tag `v20261228-01` neu gesetzt. F-Droid-Metadaten aktualisiert.

## GitHub-Push-Fix 2: reine Quellcode-Snapshot-Historie (28.12.2026)

- Da der Push in das leere GitHub-Repo trotz entfernter Testschlüssel abgelehnt wurde, wurde die komplette Upstream-Historie durch einen einzigen sauberen Root-Commit ersetzt (Verdacht: Secret-/Push-Protection-Treffer in alten Upstream-Commits oder zu große Historie).
- Neuer Commit: `03e092b36ce2413f81478860250277802509e99b`; Tag `v20261228-01` neu gesetzt; 2956 Dateien, keine Submodule, keine Build-Artefakte/Keys.

## GitHub-Push erfolgreich (28.12.2026)

- `main` und Tag `v20261228-01` sind auf `https://github.com/netcx604/OpenCom` veröffentlicht (Commit `03e092b36ce2413f81478860250277802509e99b`).
- Nächster Schritt: `fdroid/de.opencom.app.yml` als `metadata/de.opencom.app.yml` in einen Fork von `https://gitlab.com/fdroid/fdroiddata` übernehmen und Merge Request stellen; dafür wird ein GitLab-Konto benötigt.

## GitLab-Fork und F-Droid-Merge-Request (28.12.2026)

- GitLab-Konto `netcx604`; Fork `https://gitlab.com/opencom-group1/fdroiddata` (öffentlich, Standardbranch `master`, `default_branch_only`).
- Branch `add-opencom` mit `metadata/de.opencom.app.yml` (Commit `9b42756b0349975471cee223eb341e495411e591` relativ zum Fork-Master).
- Merge Request: `https://gitlab.com/fdroid/fdroiddata/-/merge_requests/64690` (Titel `New app: OpenCom`, Ziel `fdroid/fdroiddata:master`, State `opened`, mergebar ohne Konflikte).
- Der Fork-Pipeline-Lauf `3255529013` ist fehlgeschlagen; es wurden keine Jobs angelegt (Fork ohne passende CI-Umgebung). Der eigentliche F-Droid-Buildserver-Test steht noch aus. Offene Build-Hürden: native Contrib-Bibliotheken offline/reproduzierbar, NDK `30.0.16248370`/CMake `4.1.2`/compileSdk 37, Signaturwechsel.

## Kompakte Oberfläche als Hauptversion 20261228-03 (28.12.2026)

- Kompaktmodus gilt jetzt auf allen Smartphone-Displays (auch Pixel 10 mit ca. 923 dp Höhe), nicht nur unter 720 dp. Große Call-Buttons-Overrides entfernt; Basiswerte 80 dp (Mikrofon/Lautsprecher) und 92 dp (Annehmen/Auflegen) gelten überall.
- Kontakt-Kacheln (grüne Anruf-Buttons): feste Höhe 64 dp, Text 22 sp, Icon 28 dp. Untere Buttons: 64 dp (Kontakt hinzufügen) bzw. 48 dp (Kontakte verwalten, Letzte Anrufe, Meine ID zeigen).
- Geprüft auf Emulator mit Pixel-10-ähnlichem Overlay 1080×2424 bei 420 dpi (ca. 411×923 dp) sowie zuvor mit 1080×1920 bei 480 dpi (P10).
- Hauptversion veröffentlicht: **VersionCode 513 / VersionName 20261228-03**, Commit `9afcbc398936f1155da7505f9d5c831f0a9aaa2f`, Tag `v20261228-03` auf `https://github.com/netcx604/OpenCom` (main + Tag gepusht). Version 512/`v20261228-02` ist damit abgelöst.
- ARM64-Release-APK: `OpenCom-release-arm64.apk` bzw. `Downloads/OpenCom-release-arm64-kleine-buttons.apk`, SHA-256 `7678542cdeeb4e3275c970d13a1486253846dcde9fdb060cc474e9493c4bd49d`, Signatur unverändert.
- F-Droid-MR `https://gitlab.com/fdroid/fdroiddata/-/merge_requests/64690` auf `20261228-03` aktualisiert; Build-Rezept an die bestehende Jami-F-Droid-Recipe (`cx.ring.yml`) angelehnt (sudo-Pakete, Prebuild-Patches, `gradle: noPush`, `gradleprops`, SWIG-Generierung, NDK/CMake). F-Droid-Buildserver-Lauf steht noch aus.

## NFC-Fix und Dialogbreite / Hauptversion 20261228-05 (28.12.2026)

- **NFC-Kontakt-Austausch repariert:** Plattform-NDEF-Prüfung hatte auf HCE-Tags einen Timeout (`NDEF detection timed out`, Status `0xB2`), dadurch wurde der Reader-Callback nie aufgerufen. `SeniorNfcActivity` nutzt jetzt `FLAG_READER_SKIP_NDEF_CHECK` und liest Type-4-NDEF selbst über ISO-DEP (SELECT AID, CC-Datei, NDEF-Datei, NLEN, Chunks); HCE-Logging ergänzt. Auf Redmi + Pixel + P10 praktisch bestätigt (ein Handy öffnet den NFC-Scan, das andere bleibt auf dem Startbildschirm).
- **NFC-Hinweis klarer:** „Öffnen Sie diesen NFC-Bildschirm nur auf einem Handy. Das andere Handy bleibt entsperrt auf dem Startbildschirm.“ (DE/EN).
- **Dialogbreite auf kleinen Geräten:** Dialogbreite wird jetzt an die tatsächliche Fensterbreite (`binding.root.width` bzw. `WindowMetrics`) begrenzt statt nur an `displayMetrics`; behebt abgeschnittene Dialoge auf Huawei P10. ScrollView-Kind mit explizitem `MATCH_PARENT/WRAP_CONTENT` vermessen.
- **Hauptversion veröffentlicht:** **VersionCode 515 / VersionName 20261228-05**, Commit `e686efd2296445279912e3f33af7b65453b14cc1`, Tag `v20261228-05` auf `https://github.com/netcx604/OpenCom` (main + Tag gepusht).
- **ARM64-Release-APK:** `OpenCom-release-arm64.apk` bzw. `Downloads/OpenCom-release-arm64-515.apk` (und `Downloads/OpenCom-release-arm64-kleine-buttons.apk`), SHA-256 `8984ce2772720e6ee74650e4bfeceb3851ba0a52f0b8c242d06d2b6ec71999c7`, Signatur unverändert.
- **F-Droid-MR** `https://gitlab.com/fdroid/fdroiddata/-/merge_requests/64690` auf `20261228-05` aktualisiert; Buildserver-Lauf steht weiter aus.

## Eigenes F-Droid-Repo über GitHub Pages (28.12.2026)

- Offizieller F-Droid-MR `#64690` wurde am 28.12.2026 von Reviewer `linsui` geschlossen: MR-Template nicht befolgt und 6-Monats-Policy (App noch nicht 6 Monate öffentlich gepflegt) nicht erfüllt.
- Schnellster Store-Weg: eigenes signiertes F-Droid-Repo auf GitHub Pages.
- Repo-URL: `https://netcx604.github.io/OpenCom/repo`
- URL mit Fingerprint für F-Droid-Client: `https://netcx604.github.io/OpenCom/repo?fingerprint=CFAB6CCBC708660AC9503F26F8E3800B666571DA0DDB5746E43A01FCCD2E0F21`
- Repo-Fingerprint (SHA-256): `CFAB6CCBC708660AC9503F26F8E3800B666571DA0DDB5746E43A01FCCD2E0F21`
- Inhalt: Version 516 / 20261228-06 (`de.opencom.app_516.apk`, SHA-256 `0821c711d1485a242f1b0dc262cb1e05872c761b49e90755a61bf32a103c3b88`), `index-v1.jar`, `index-v1.json`, `index-v2.json`, `entry.jar`.
- GitHub-Pages-Branch: `fdroid-pages` im Repo `netcx604/OpenCom`; Pages veröffentlicht.
- Repo-Signierschlüssel und Konfiguration lokal unter `/home/noah/Projekte/jami-kommunikation/fdroid-repo/` (`keystore.p12`, `config.yml`); unbedingt sichern, nicht veröffentlichen. Bei Schlüsselverlust müssen Nutzer das Repo neu hinzufügen.
- GitHub-Token des Nutzers liegt unter `/home/noah/Projekte/jami-kommunikation/github token/token2.txt` (nach Bedarf löschen/rotieren).
- **Hauptversion 516 / 20261228-06** veröffentlicht: Commit `7bb648736c6f28f8c2a8986a928bc5f0655a9ffc`, Tag `v20261228-06` auf GitHub (main + Tag gepusht); NFC-/Daemon-Fix für Pair-Code bei beidseitig ausgehenden Anfragen. Auf Pixel/Huawei/Redmi im praktischen NFC-Test bestätigt.
- ARM64-Release-APK: `OpenCom-release-arm64.apk` bzw. `Downloads/OpenCom-release-arm64-516.apk` und `fdroid-repo/repo/de.opencom.app_516.apk`, SHA-256 `0821c711d1485a242f1b0dc262cb1e05872c761b49e90755a61bf32a103c3b88`.
- Eigenes F-Droid-Repo auf GitHub Pages auf Version 516 aktualisiert; Seiten-Build erfolgreich (`index-v1.json` und APK öffentlich abrufbar).

## Gruppenanruf-Funktion (Version 517 / 20261228-07)

- **Neuer Button „Gruppe anrufen“ / „Call group“** auf dem Startbildschirm, sobald mindestens zwei bestätigte Kontakte vorhanden sind. Öffnet einen großen Auswahldialog mit Umschaltbuttons, Auswahlzähler, Bestätigung erst ab zwei Personen und einem Limit von 8 Teilnehmern.
- **Ablauf:** Der erste ausgewählte Kontakt wird normal angerufen; sobald der Anruf klingelt, werden die weiteren Kontakte automatisch als Teilnehmer angerufen und beim Annehmen in die Jami-Konferenz übernommen. Die Teilnehmer werden auch in beliebiger Reihenfolge angenommen; ein Teilnehmer kann den Anruf verlassen, ohne die Konferenz zu beenden.
- **Anzeige:** Gruppenanrufe zeigen `Gruppe: Name1, Name2, …` (maximal drei Namen plus `+N`) in DE/EN. Lokales Konto wird aus der Teilnehmerliste herausgefiltert; eingehende Gruppenanrufe zeigen die Gruppe ebenfalls an. Mikrofon, Lautsprecher und Auflegen bleiben unverändert groß.
- **Aufräumen:** `CallPresenter` beendet beim terminalen Konferenzende noch klingelnde Zusatzanrufe; `SeniorHomeActivity` nimmt keine HOLD/ACTIVE_DETACHED-Konferenz mehr als Geister-CallActivity wieder auf.
- **Layout-Fix:** Systemleisten-Insets liegen am Titel bzw. Fußbereich statt an der Root-LinearLayout-Padding (verhindert abgeschnittene untere Buttons auf dem Redmi Note 9); „Letzte Anrufe“ und „Meine ID zeigen“ stehen kompakt nebeneinander in einer Zeile und passen einzeilig hinein.
- **Tests (x86_64-Emulatoren, Release 517):** Drei Konten (`Jami_Test_1/2/3`) mit bestätigten Kontakten; Gruppenanruf mit drei Teilnehmern in beiden Annahme-Reihenfolgen erfolgreich, Gruppenanzeige ohne „Unbekannter Anrufer“, Teilnehmer verlässt Konferenz → andere beiden bleiben verbunden, Remote-Ablehnen und Auflegen während Klingeln beenden alle Zusatzanrufe sauber, kein Geister-Call nach Auflegen. Auf Redmi Note 9 UI/Screenshot geprüft; finale APK auf Pixel 10, Huawei P10 und Redmi Note 9 installiert.
- **Release:** VersionCode 517 / VersionName 20261228-07, Commit `a6d46464c663379eef73035d7506d295070c5d54`, Tag `v20261228-07` auf `https://github.com/netcx604/OpenCom` gepusht; GitHub Release `v20261228-07` mit APK-Asset `OpenCom-release-arm64.apk` angelegt.
- **APK:** `OpenCom-release-arm64.apk`, `/home/noah/Downloads/OpenCom-release-arm64-517.apk`, `fdroid-repo/repo/de.opencom.app_517.apk`; SHA-256 `ee866709ef5349699715e5328b7512028d097ffe3a5a60b6b2241977d42275d3`, arm64-v8a, v2-signiert.
- Eigenes F-Droid-Repo auf Version 517 aktualisiert; Repo-URL und Fingerprint bleiben unverändert.

## Zuverlässigkeitsfix Anrufe/Kontaktanfragen (Version 518 / 20261229-01)

- **Symptom:** Anrufe und Kontaktanfragen kamen auf realen Geräten nicht oder nur teilweise an; auf dem Pixel zeigte OpenCom „Bereit“, obwohl keine DHT-Proxy-Verbindungen mehr bestanden und ein ausgehender Anruf nach ~3 s mit leerer Call-ID abbrach. Nach App-Neustart bestand sofort wieder eine Proxy-Verbindung (TCP zu `dhtproxy2.jami.net:89`) und der Account war in <1 s verbunden.
- **Ursache:** Die OpenDHT-Proxy-Listen-Streams (`GET /key/.../listen`) werden vom Proxy gelegentlich sauber beendet (Server-Restart/Timeout). `DhtProxyClient` setzte dabei nur `opstate.ok=false`, startete aber keinen neuen Listen-Stream; der Proxy-Status blieb auf „Connected“. Dadurch blieb die Anzeige „Bereit“, während keine DHT-Werte, Trust Requests oder eingehenden Anrufe mehr zugestellt wurden. `connectivityChanged()` fragte nur den Proxy-Status ab und startete die Listener ebenfalls nicht neu, solange der Status „Connected“ blieb.
- **Fix (OpenDHT-Patch `daemon/contrib/src/opendht/0001-restart-proxy-listeners-after-stream-end.patch`):**
  - Beendete Listen-Streams (sauberes EOF mit HTTP 200 oder Fehler ohne Verbindungsabbruch) setzen `opstate.ok=false` und planen nach 2 s einen neuen Listener-Start.
  - `connectivityChanged()` stößt zusätzlich einen entprellten Listener-Refresh (1 s) an.
  - `restartListeners()` läuft nur bei verbundenem Proxy; `opFailed()`/Reconnect übernimmt weiterhin den Offline-Fall.
  - Patch ist in `daemon/contrib/src/opendht/rules.mak` eingebunden, damit auch F-Droid-/Contrib-Builds ihn anwenden.
- **Native Builds:** `libopendht.a` für `aarch64-linux-android` und `x86_64-linux-android` neu gebaut, `libjami-core-jni.so` in x86_64- und ARM64-Release neu gelinkt; Patch-Strings im APK verifiziert.
- **Tests 518:** x86_64-Emulatoren: eingehender Anruf und Verbindung funktionieren; nach Wi-Fi aus/an auf Emulator 2 kommt ein erneuter Anruf weiterhin an, `connectivityChanged()`/DHT-Reconnect sauber. Pixel 10: 518 installiert, Start sauber, Proxy-TCP-Verbindungen zu `dhtproxy2.jami.net:89` vorhanden. Kein Langzeit-Soak abgeschlossen.
- **Echter 3-Geräte-Gruppenanruf erfolgreich (29.12.2026, ~14:22):** Redmi Note 9, Huawei P10 und Pixel 10, alle mit Version 518 / 20261229-01. Per ADB geprüft: alle drei in `CallActivity`, Status „Verbunden“, jeweils korrekte Gruppe der anderen zwei Namen (`Pixel, Huawei` / `Pixel, Redmi` / `Redmi, Huawei`), Timer >2:12, Mikrofon stumm, Ton: Telefon (Ohrhörer). Nutzer bestätigt ausreichende Tonqualität. UPnP-Mapping-Fehler im Log sind harmlos (ICE/TURN-Verbindung steht).
- **Zusatzbefund Pixel:** Alte App `de.opencom.app.senior` (Version 509, Paket `.senior`) läuft parallel zu `de.opencom.app` und hält eigene Dienste/Verbindungen. Sie sollte auf dem Pixel deinstalliert werden, damit keine alten Kontakte/Anrufe/Benachrichtigungen dazwischenfunken.
- **Hinweis Kontaktanfragen:** Nach dem Update auf allen Geräten ggf. Kontaktanfrage erneut senden; beide Geräte müssen 518/20261229-01 nutzen und die App einmal geöffnet haben. Veraltete Gegenstellen (alte `.senior`-App oder nicht bestätigte Kontakte) werden vom Daemon als unauthorized peer abgelehnt (`Certificate check failed` / `Discarding ICE request`), was kein Fehler des neuen Kontos ist.
- **Release:** VersionCode 518 / VersionName 20261229-01, Commit `6f59048d0ce4f1629c788b987e6dec3920e27333`, Tag `v20261229-01`; APK `OpenCom-release-arm64.apk` / `Downloads/OpenCom-release-arm64-518.apk` / `fdroid-repo/repo/de.opencom.app_518.apk`, SHA-256 `9abb4bdf09636a275021c39b9f08987062fad28f96d0a6741dad9e91db4e64c1`. Eigenes F-Droid-Repo auf 518 aktualisiert.

## NFC-Kontakt über eigene AID (Version 519 / 20261229-02)

- **Symptom:** Beim NFC-Kontaktaustausch Huawei P10 (Scanner) → Redmi Note 9 (HCE-Ziel) erschien trotz laufender App die Meldung „Kein gültiger OpenCom-Kontakt gefunden.“
- **Ursache:** Das Redmi Note 9 nutzt einen NXP-NFC-Stack mit aktiviertem T4T NFCEE (`NXP_T4T_NFCEE_ENABLE=0x01`). Der Controller fing die Standard-NDEF-AID `D2760000850101` ab; die OpenCom-HCE-Service-Callbacks wurden nie aufgerufen und der Scanner erhielt nur den Status `6981`. Eine alte Debug-App mit derselben AID war zusätzlich installiert und wurde entfernt; danach blieb der T4T-NFCEE-Konflikt.
- **Fix:** OpenCom registriert jetzt zusätzlich die proprietäre ISO-DEP-AID `F04F50434F4D01` (`SeniorNfcHceService`, `senior_nfc_aid.xml`). Der Scanner sendet direkt `SELECT AID` und erhält die Kontaktdaten (Jami-ID + Name) in einer einzigen Antwort mit `9000`; damit entfällt der mehrstufige NDEF-Lesevorgang. Der bisherige Type-4-NDEF-Weg über `D2760000850101` bleibt als Fallback für ältere OpenCom-Versionen erhalten. Name wird für die Einzelantwort auf maximal 240 Byte UTF-8 begrenzt.
- **Tests:** Auf Huawei P10 + Redmi Note 9 mit Version 519 mehrfach praktisch geprüft: Bei kurzem Dranhalten (ca. 0,5 s) findet der Huawei-Scanner den Redmi-Kontakt. Vorheriger Test mit drei APDUs brach bei zu frühem Wegnehmen mit „Tag was lost“ ab; die Einzelantwort ist schneller und robuster. Finale APK 519 / 20261229-02 auf Redmi Note 9, Huawei P10 und Pixel 10 installiert.
- **Audioexperiment:** Das nicht veröffentlichte Experiment „nur OpenCom über Ohrmuschel, andere Töne über Lautsprecher“ wurde abgebrochen; die experimentellen Änderungen an `HardwareServiceImpl.kt` und `audiolayer.cpp` wurden vollständig zurückgenommen und sind nicht Teil von Version 519.
- **Release:** VersionCode 519 / VersionName 20261229-02, Commit `d2ed43c1544dc17b49f2edfec1465f236498e14a`, Tag `v20261229-02` auf `https://github.com/netcx604/OpenCom`; GitHub Release mit APK-Asset `OpenCom-release-arm64.apk`; APK `OpenCom-release-arm64.apk` / `Downloads/OpenCom-release-arm64-519.apk` / `fdroid-repo/repo/de.opencom.app_519.apk`, SHA-256 `cd136a2b0f2b174210637755a88e1983e07352bbd5a126918c3567d52d5216b1`. Eigenes F-Droid-Repo auf 519 aktualisiert.

## Schnellere Kontaktanfragen (Version 520 / 20261229-03)

- **Sofortige Anzeige:** `SeniorHomeActivity` beobachtet jetzt direkt `Account.getPendingSubject()` und aktualisiert den Startbildschirm bei neuen/entfernten Kontaktanfragen sofort. Gemessen auf realen Geräten: 7–15 ms nach dem Daemon-Callback, vorher bis zu 1 s durch den 1-s-Aktualisierungstakt.
- **Proxy-Listener bei Rückkehr:** Beim `onResume` ruft die Startseite `HardwareService.connectivityChanged(true)` auf, wodurch der 518-Listener-Refresh im OpenDHT-Proxy-Client sofort angestoßen wird. Gedrosselt auf höchstens einmal pro 10 s und nicht während eines aktiven Anrufs. Im Log bestätigt: `Refreshing DHT proxy listeners on resume` → `connectivityChange() true` → `connectivityChanged`.
- **Messung echte Kontaktanfrage (Huawei/Redmi):** Sender `Trust request queued` 21:41:10.081, nativer `Sending trust request` 21:41:10.450, Empfänger `conversationRequestReceived` 21:41:10.975, UI-Refresh 21:41:10.990. Nutzer meldete sichtbar 1–3 s; die Netzwerkstrecke selbst war ca. 0,5–0,9 s. Die Anfrage wurde im Test angenommen; Kontaktstatus wurde wiederhergestellt.
- **Testversion 520:** Auf Redmi Note 9, Huawei P10 und Pixel 10 installiert; Test vor dem Push mit `20261229-03-test1` durchgeführt. Test-APK entfernt.
- **Release:** VersionCode 520 / VersionName 20261229-03, Commit `511dee81fa667faaaf264e3ff96fd6e84d26889f`, Tag `v20261229-03` auf `https://github.com/netcx604/OpenCom`; GitHub Release mit APK-Asset `OpenCom-release-arm64.apk`; APK `OpenCom-release-arm64.apk` / `Downloads/OpenCom-release-arm64-520.apk` / `fdroid-repo/repo/de.opencom.app_520.apk`, SHA-256 `67b9bbd450496d21e728f27c9214e110b3207f6ab968726d1f1fae5966ca1bbc`. Eigenes F-Droid-Repo auf 520 aktualisiert.
- **Nächster Schritt:** lokaler BLE-/LAN-Weg für Kontaktanfragen zwischen nahen Geräten experimentell prüfen.

## MIUI/EMUI-Hintergrundproblem & Zuverlässigkeit (Version 523 / 20270101-01)

- **Hauptursachen für „nach Stunden keine Anrufe/Kontaktanfragen“ gefunden und behoben:**
  - **Kritisch – `appInForeground` startete mit `true`:** Wird der Prozess im Hintergrund neu gestartet (START_STICKY, JobScheduler, BootReceiver, Keepalive-Alarm, typisch nach MIUI/EMUI-Kill), hielt sich die App fälschlich für sichtbar. `NotificationServiceImpl` unterdrückte dann eingehende Anrufbenachrichtigungen/Full-Screen-UI und zeigte keinen Anrufbildschirm; der Anruf klingelte nur unsichtbar und lief ins Timeout. Default jetzt `false`; Regressionstest nach `kill -9` im Hintergrund mit Bildschirm aus: Anruf öffnet wieder `CallActivity`. In Version 522 behoben.
  - **Kritisch – `DRingService` nach Prozess-Neustart nicht mehr Foreground:** Bei START_STICKY/Keepalive-Neustart ohne Activity wurde `showSystemNotification()` nie aufgerufen (Settings-Subject hatte noch keinen Wert). Service lief ohne FGS-Notification und wurde leichter gekillt. `DRingService` setzt die Foreground-Benachrichtigung jetzt in `onCreate()` und `onStartCommand()` immer synchron (inkl. synchroner Kanalanlage).
  - **Kritisch – keine Akku-/OEM-Führung:** Neuer geführter Einrichtungsschritt „Akku-Optimierung ausschalten“ (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, Statusprüfung `isIgnoringBatteryOptimizations`/`isBackgroundRestricted`) und „Anrufe im Sperrbildschirm erlauben“ (`canUseFullScreenIntent`, API 34+). Auf Xiaomi/Redmi/Poco bzw. Huawei/Honor erscheint zusätzlich „Hintergrund erlauben“ mit großem Dialog: Anleitung für Autostart, „Keine Einschränkung“/App-Start-Verwaltung und Sperren in der letzten-App-Übersicht, plus Buttons für MIUI-Autostart/PowerKeeper bzw. EMUI/Honor-App-Start (inkl. Fallbacks). Der Dialog ist auch unter „Meine ID zeigen → Akku & Hintergrund“ erreichbar; „Fertig“ merkt sich die Bestätigung.
  - **Keepalive-Sicherheitsnetz:** Neuer `DaemonKeepAlive`-Alarm (`setAndAllowWhileIdle`, 15 min, `DaemonKeepAliveReceiver`) prüft/rstartet bei Bedarf Prozess + `DRingService`-FGS und stößt `DaemonNetworkMonitor.refreshNow()` an (DHT-Proxy-Listener-Refresh; während aktiver Anrufe bewusst übersprungen, um SIP/ICE nicht zu stören). Alarm wird bei App-Start, Service-Start, Boot, App-Update, `onTaskRemoved` und `onResume` neu geplant. `DaemonKeepAliveReceiver` wird bei Prozess-/Service-Tod getestet.
  - **DHT-Proxy/Trust-Request-Robustheit (aus 522 übernommen):** OpenDHT-Patch (Listener-Neustart nach Stream-Ende/Timeout, permanente Puts, TCP-Timeout/Keepalive), `JamiAccount::retryPendingTrustRequests`/`resendCachedTrustRequest` mit Presence-Tracking, `PresenceManager` Listener-Leak-Fix, `AccountService` puffert Trust-Request-Callbacks beim Kaltstart statt sie zu verlieren. Getestet: Sender ohne Netz (Flugmodus) sendet Anfrage → nach Netzrückkehr kommt sie an.
  - **Kontaktanfrage-Benachrichtigung blieb nach Annahme stehen:** Race zwischen Pending-Update und asynchronem Profil-Laden; Benachrichtigung wird jetzt bei Annahme/Ablehnung sofort, nach dem Laden erneut geprüft und nach 1,5 s aufgeräumt. Auf Emulator verifiziert (vorher reproduziert, nachher keine `channel=requests`-Benachrichtigung mehr).
  - **Sauberer F-Droid-/Clean-Build repariert:** Mit CMake 4.1.2 fehlten im frischen Build die statischen Private-Abhängigkeiten von dhtnet/opendht (libupnp, natpmp, ixml, srtp, yuv, argon2 …) → Linkerfehler. `daemon/CMakeLists.txt` setzt für Android `PKG_CONFIG_ARGN=--static`; frischer x86_64- und ARM64-Build erfolgreich.
- **Emulator-Tests (x86_64, API 35/36, Version 523):** Prozess-Kill im Hintergrund + Bildschirm aus → FGS startet in 1 s neu, Anruf öffnet `CallActivity`; 26 min Hintergrund/Bildschirm aus (Keepalive-Alarm 17:54:20 gefeuert) → Anruf kommt an, Annehmen/Auflegen sauber (HUNGUP/OVER 0); Deep Doze (`force-idle`) → Anruf kommt an; Kontaktanfrage im Hintergrund → `requests`-Notification und Karte; Annahme mit Code-Abgleich → Kontakte beidseitig, Notification weg; `install -r` im laufenden Betrieb → BootReceiver/SyncService/DRingService starten automatisch; Keepalive-Broadcast aus totem Prozess → Prozess + FGS + Connectivity-Refresh; keine FATAL/ANR in den Testläufen.
- **Grenzen:** Auf Redmi Note 9 (MIUI) und Huawei P10 (EMUI) nicht in diesem Lauf getestet (nicht verbunden); die neuen OEM-Dialoge/Intents müssen dort einmal praktisch durchgeklickt werden. Pixel 10 hat weiterhin die alte App `de.opencom.app.senior` (509) parallel installiert → bitte deinstallieren.
- **Unit-Tests:** 199 Tests, 196 bestanden, 3 Fehler: 2 bekannte `ContactListShareActivityTest`-Fehler (Robolectric-URI-Permission) + `PortableSettingsBackupTest.classMethod` (Robolectric SDK 37 braucht Java 21, Gradle-Test-JVM ist JDK 17 laut `~/.gradle/gradle.properties`); Senior-Tests 6/6 grün. Kein neuer Fehler durch 523.
- **Builds/APKs:** VersionCode 523 / VersionName 20270101-01; ARM64-Release `OpenCom-release-arm64.apk` bzw. `OpenCom-release-arm64-523.apk`, SHA-256 `332e1a468b06a2fbe1ae79b6ba2f8cd7ab15b2054718cfe1d6d2ddd8db51e3e1`, v2-signiert (gleicher Zertifikat-Fingerprint wie bisher); x86_64-Test-APK `/tmp/opencode/OpenCom-523-x86_64-release.apk`. Detailbericht: `TESTBERICHT-2027-01-01.txt`.

## Hilfe-Bildschirm, Hilfe holen & Buttonfarben-Überarbeitung (Version 524 / 20270101-02)

- **Buttonfarben für Senioren vereinheitlicht:**
  - **Blau** = normale Aktion/Navigation (Kontakt hinzufügen, Letzte Anrufe, Meine ID zeigen, Hilfe, Namen ändern, Speichern, Kopieren, Teilen, Sicherung).
  - **Grün** = Anruf starten/annehmen, Code bestätigen, positive Bestätigung/Erfolg/Kontakt-Kacheln.
  - **Rot** = nur beenden/ablehnen/löschen (Auflegen, Ablehnen, Kontakt entfernen, Fehler).
  - **Orange** = Einrichtung/Aufmerksamkeit (Berechtigungen, Akku/OEM, „Hilfe holen“).
  - **Grau** = Abbrechen/Zurück/Später.
  - **„Kontakte verwalten“ ist nicht mehr rot**, sondern blaues Outline wie die anderen Navigations-BUTTONS; rot bleibt nur für die tatsächliche Löschaktion „Kontakt entfernen“ in der Bestätigung. Ebenso angepasst: „Kopieren“ (vorher grün), „Kontakt hinzufügen“ in der Nähe-Karte (vorher grün), „Sicherung erstellen“ (vorher grün).
- **Hilfe-Button auf dem Startbildschirm** direkt unter „Letzte Anrufe | Meine ID zeigen“ (blaues Outline, große Fläche; im Kompaktmodus 48 dp). Öffnet den neuen **Hilfe-Bildschirm** `SeniorHelpActivity`.
- **Hilfe-Bildschirm:** scrollbare, große Erklärungen in kurzen Abschnitten (Anrufen, Anruf annehmen, während des Anrufs, Kontakt hinzufügen, Kontaktanfrage mit Code, Meine ID, Letzte Anrufe/Gruppe, Kontakte verwalten, oranger Setup-Button, Hilfe holen) mit großen weißen Karten, 25 sp Überschriften, 21 sp Text; unten feste große Buttons **„Hilfe holen“** (orange) und **„Zurück“** (grau).
- **Hilfe-Kontakt (vorher einstellen):** Karte „Ihr Hilfe-Kontakt“ am Ende des Hilfe-Bildschirms; Auswahl aus den bestätigten Kontakten über großen Dialog. Speicherung verschlüsselt in `SeniorSecureStore` (`senior_help_contact_id` in `ring_settings`). Ohne eingestellten Kontakt erklärt „Hilfe holen“ den Schritt und bietet direkt „Hilfe-Kontakt auswählen“ an.
- **„Hilfe holen“:** großer Bestätigungsdialog („Möchten Sie NAME um Hilfe bitten?“ → „Ja, Hilfe senden“), danach sendet OpenCom eine verschlüsselte Jami-Nachricht mit Marker `[OpenCom Hilfe] NAME braucht Hilfe!` an den Hilfe-Kontakt. Erfolgsdialog „Hilfe-Anfrage gesendet“; Fehlerdialog mit „Erneut versuchen“.
- **Benachrichtigung beim Hilfe-Kontakt:** Die Nachricht wird auf dem Helfer-Handy (neue Version) abgefangen und als **hochpriorisierte Benachrichtigung** im neuen Kanal `help_requests` („Hilfe-Anfragen“, IMPORTANCE_HIGH, Ton/Vibration, Lockscreen public) angezeigt: Titel „Hilfe-Anfrage von NAME“, Text „NAME braucht Hilfe! Tippen Sie hier, um zu helfen.“ Tippen öffnet OpenCom. Ältere OpenCom-Versionen zeigen die Nachricht als lesbaren Text. **Hinweis:** Es gibt weiterhin kein FCM/Huawei/UnifiedPush (NoPush-Vorgabe); die Benachrichtigung läuft über die bestehende Jami-Verbindung und kommt an, solange das Helfer-Handy OpenCom im Hintergrund laufen lässt (wie bei Anrufen/Kontaktanfragen).
- **Tests (Emulatoren x86_64, Version 524):** Hilfe-Button und Hilfe-Bildschirm auf großem und 320×640-kleinem Display; Hilfe-Kontakt „Enkel“ auf 5554 ausgewählt; 5556 im Hintergrund mit Bildschirm aus → „Hilfe holen“ → 5556 erhält Notification `channel=help_requests`, `android.title=Hilfe-Anfrage von Oma`, `android.text=Oma braucht Hilfe! Tippen Sie hier, um zu helfen.`; 5554 zeigt „Hilfe-Anfrage gesendet“. Ohne Hilfe-Kontakt erscheint „Kein Hilfe-Kontakt“ mit Auswahl-Button. Keine FATAL/ANR. Unit-Tests: 199 Tests, 3 bekannte Fehler (2× ContactListShareActivityTest, 1× PortableSettingsBackupTest Java-21-Umgebung), Senior-Tests 6/6 grün.
- **APKs:** VersionCode 524 / VersionName 20270101-02; ARM64 `OpenCom-release-arm64.apk` bzw. `OpenCom-release-arm64-524.apk`, SHA-256 `74233cf6a814dcce47b89c4b77955ff1e6033a2821826ab59be7f974e4eedbd9`, v2-signiert; x86_64-Test-APK `/tmp/opencode/OpenCom-524-x86_64-release.apk` (SHA-256 `5badf010dbdb01a7bbb6ec09054bcc410002570fad84c86a5b52831a70cc1a5c`).

## Firebase/FCM optional, GMS-Weiche & kleinere Hilfe-Buttons (Version 525 / 20270101-03)

- **Push-Entscheidung nur anhand Google-Diensten (nicht Hersteller):** `JamiApplicationNoPush` prüft beim Start `GoogleApiAvailability.isGooglePlayServicesAvailable() == SUCCESS` und initialisiert Firebase. Nur wenn **Google Play Services verfügbar UND Firebase konfiguriert** ist, wird FCM-Push verwendet (`pushPlatform="android"`, Token via `setPushNotificationConfig(token, "", "android")` an die Jami-Konten/den DHT-Proxy). Fehlt GMS (z. B. Huawei/Xiaomi ohne GMS) oder fehlt `google-services.json`, bleibt der bisherige dauerhafte Foreground-Service/Keepalive-Fallback aktiv. Die bisherige OEM-Erkennung (MIUI/EMUI) wird weiterhin **nur** für die Akku-/Autostart-Hinweisdialoge genutzt, nicht für die Push-Entscheidung.
- **`google-services.json` ist optional und nicht im Repo:** Die Datei ist per `.gitignore` ausgeschlossen; `app/build.gradle.kts` wendet das `google-services`-Plugin (4.6.0) nur an, wenn `app/google-services.json` existiert. Vorlage: `jami-client-android/jami-android/app/google-services.json.example` (Pakete `de.opencom.app` und `de.opencom.app.debug`). Ohne Datei baut die App normal und fällt auf den Foreground-Service zurück. **Hinweis für echte FCM-Zustellung:** Das Firebase-Projekt in `google-services.json` muss zu dem Push-Gateway passen, das der verwendete Jami-DHT-Proxy für FCM nutzt (bei `dhtproxy.jami.net` also dessen Firebase-Projekt); sonst wird zwar ein Token erzeugt, der Proxy kann aber keine Push-Nachrichten an dieses Token senden.
- **FCM-Implementierung:** Abhängigkeiten `firebase-messaging` 26.0.2 und `play-services-base` 18.11.1 (ohne Analytics). Neuer `JamiFirebaseMessagingService` (`onMessageReceived`, `onNewToken`, `com.google.firebase.MESSAGING_EVENT`) übernimmt die Klassifikation der Proxy-Wakeups (`pt`/`ids`: Audio-/Videoanruf, `application/im-gitmessage-id`, `application/invite`, `sync`, Dedupe-Caches), startet bei hochpriorisierten Anruf-/Nachrichten-Pushes im Hintergrund den kurzen `PushForegroundService` (`remoteMessaging`/`dataSync`, 5 s Timeout, eigener Kanal-Fallback) und reicht den Push an den Daemon weiter (`pushNotificationReceived`). Token werden lokal gecacht (`opencom_push`), damit der Push-Modus beim nächsten Start ohne FGS-Flackern direkt aktiv ist; `onNewToken` aktualisiert Cache und Konten. `JamiApplicationNoPush` deaktiviert Proxy-Konten im Hintergrund nach 5 s (30 s Nachrichten-/60 s Anruf-Grace, max. 10 min am Stück) und reaktiviert sie bei Push/Rückkehr in den Vordergrund (wie Upstream `JamiApplicationFirebase`).
- **Sauberer Fallback bei Token-Problemen:** Schlägt der Token-Abruf ohne gecachten Token fehl (z. B. ungültige Firebase-Konfiguration, kein Netz), schaltet die App automatisch auf den dauerhaften Foreground-Service um, leert das Push-Token und versucht es mit Backoff erneut (60 s…300 s, max. 5 Versuche; bei Vordergrund-/Netzwechsel zurückgesetzt, Netzwerk-Retry gedrosselt auf 5 min). Mit gecachtem Token bleibt der Push-Modus bei temporärem Refresh-Fehler erhalten. Im Push-Modus sind `DaemonKeepAlive`, Boot-Sync und periodischer `JamiJobService`-Sync deaktiviert; im Fallback bleiben Keepalive/Alarm, `DRingService`-FGS und OEM-Hinweise unverändert aktiv.
- **Senior-Einstellungen automatisch:** `JamiApplicationNoPush` synchronisiert im Senior-Modus `enablePushNotifications`/`enablePermanentService`/`runOnStartup` zentral; `SeniorHomeActivity` überschreibt die Einstellungen nicht mehr. Kontoanlage/Import trägt Push-Token/-Plattform mit ein und wendet die Konfiguration auf bestehende Konten an.
- **Hilfe-Bereich etwas kleiner:** `senior_help_request` 68 dp/24 sp (statt 84 dp/28 sp), `senior_help_back` 52 dp/21 sp (statt 64 dp/24 sp), dynamische Helfer-Buttons in `SeniorHelpActivity` auf ca. 85 % Höhe/Schriftgröße (mind. 52 dp/19 sp). Auf 1080×2424: Hilfe-holen-Button 179 px (~65 dp), Zurück 137 px (~50 dp); auf 320×640: 68 px bzw. 52 px; alles passt ohne Abschneiden.
- **Tests (Emulatoren x86_64, Version 525):**
  - **Ohne `google-services.json`:** Pixel_10 AVD (API 36, GMS vorhanden) → „Firebase not configured (missing google-services.json) -> foreground service fallback“; nudgebox_api35 (API 35, kein GMS) → Status 9 → FGS-Fallback. Beide: `DRingService` `isForeground=true`, Notification id=1 Kanal `service`; Anruf zwischen beiden Emulatoren im FGS-Fallback kommt an (`incoming_call2`, „Eingehender Anruf von Enkel“), nach Auflegen verschwindet die Benachrichtigung; keine FATAL/ANR.
  - **Mit Test-`google-services.json` (Dummy-Projekt):** Pixel erkennt GMS+Firebase → „Connection mode: FCM push“; Token-Abruf scheitert erwartungsgemäß am Dummy-API-Key → automatischer Fallback auf FGS („Connection mode: persistent foreground service“, `isForeground=true`). nudgebox ohne GMS bleibt trotz Firebase-Konfiguration im FGS-Fallback.
  - **Push-Modus mit gecachtem Token (Test-Injektion, Dummy-Projekt):** `push_notifs=true`, `persistent_notif=false`, `DRingService` nicht im Vordergrund, kein Keepalive-Alarm; nach Home + 30 s Grace „App went to background with push enabled — deactivating accounts“ / `deactivateProxyAccountsForBackground() running…`; bei Rückkehr in die App `restoreProxyAccountsAfterBackground() running… (1 accounts)`.
  - **`PushForegroundService`:** direkter Start → `isForeground=true`, id=2001, Kanal `sync_channel`, Typ `remoteMessaging` (0x200), stoppt nach 5 s.
  - **Unit-Tests:** 199 Tests, 196 grün, dieselben 3 bekannten Fehler wie zuvor (2× `ContactListShareActivityTest` Robolectric-URI, 1× `PortableSettingsBackupTest` Java-21/AGP-Umgebung); keine neuen Fehler.
  - **Grenzen:** Echte FCM-Zustellung über Google-Server sowie der Push-Empfang auf physischen Geräten (Pixel 10, Redmi, Huawei) wurden nicht getestet, da keine gültige `google-services.json`/Firebase-Projekt vorliegt; der physische Pixel 10 wurde nicht verändert. Der Emulator-Test mit Dummy-Datei bestätigt nur Weiche, Token-Fehler/Fallback und Push-Modus-Logik.
- **APKs:** VersionCode 525 / VersionName 20270101-03, v2-signiert mit lokalem OpenCom-Release-Key. ARM64: `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-525.apk`, SHA-256 `471037248bffc76b000fdbb05aeed877773a36554c77e3d978f26284d45809e3`. x86_64-Test: `/tmp/opencode/OpenCom-525-x86_64-release.apk`, SHA-256 `e5e40d26911da00b1dcde26ea21316b631fadaf5d123fd72ec559c8f3a5a7d31`.

## Fokus auf den Alltagsnutzen: aufgeräumter Startbildschirm, klare Hilfe, verständliche Begriffe (Version 526 / 20270101-04)

- **Umgesetzt nach kritischer UI-Durchsicht (Punkte 2, 3, 4, 5, 7):**
  - **Fußbereich entlastet (2):** „Hilfe“ ist aus dem Fußbereich in die Kopfzeile oben rechts gewandert (orange Outline, fett, 56 dp / 22 sp, im Kompaktmodus 52 dp / 20 sp). Unten bleiben nur noch „Kontakte bearbeiten“ (nur bei vorhandenen Kontakten) und die Zeile „Letzte Anrufe | Meine Nummer“. Auf 320×640 wuchs der scrollbare Kontaktbereich dadurch von ca. 215 px auf ca. 317 px; auf dem Pixel-10-Emulator bleiben unten nur zwei kompakte Zeilen.
  - **Hierarchie an den Alltag angepasst (3):** „Kontakt hinzufügen“ ist nur noch dann der große blaue Hauptbutton, wenn noch keine Kontakte vorhanden sind. Sobald Kontakte existieren, stehen die grünen Kontakt-Kacheln im Vordergrund; Kontakte verwalten/hinzufügen liegt sekundär unter „Kontakte bearbeiten“ (der Dialog enthält oben „Kontakt hinzufügen“ und darunter die vorhandenen Kontakte zum Umbenennen/Entfernen).
  - **„Hilfe“ auffälliger und oben (4):** Die Hilfe-Schaltfläche sitzt jetzt oben rechts in der Kopfzeile statt am unteren Bildschirmrand, ist orange umrandet und fett beschriftet. Auf schmalen Displays (< 360 dp Breite) wird der Titel leicht nach links gerückt, damit „OpenCom“ und „Hilfe“ nicht aneinanderstoßen.
  - **Orange kontrastreicher (5):** `senior_orange` von `#B85C00` auf `#9A4D00` abgedunkelt (Weiß auf Orange ca. 6,1:1, Orange auf hellem Hintergrund ca. 5,7:1) – besser lesbar für Texte und Buttons.
  - **Verständlichere Begriffe & aufgeräumte Dialoge (7):** „Meine ID zeigen“ → **„Meine Nummer“**, „Kontakte verwalten“ → **„Kontakte bearbeiten“**, „Bereit“ → **„Anrufe möglich“**, „Kurz-ID“ → **„Kurz-Nummer“**, „ID eingeben“ → **„Nummer eingeben“** (Deutsch und Englisch angepasst). Der Dialog „Meine Nummer“ zeigt Nummer/QR-Code und nur noch die direkten Aktionen (Name ändern, Kopieren/Teilen, Schließen); Sprache, Akku & Hintergrund und Gerät wechseln liegen gebündelt unter **„Helfer-Einstellungen“** („Einstellungen für Helfer“). Der Hilfe-Kontakt steht im Hilfe-Bildschirm jetzt als erste Karte ganz oben und ist damit sofort sichtbar; der Erklärungstext verweist auf „oben“.
- **Bewusst nicht geändert (Punkte 1, 6, 8):** Das kompakte Layout bleibt wie bisher immer aktiv; feste Button-Höhen und Schrift-Skalierung wurden nicht angefasst; die Zeile „Letzte Anrufe | Meine Nummer“ bleibt nebeneinander.
- **Tests (Emulatoren x86_64, Version 526):** Pixel_10 (1080×2424) und nudgebox_api35 (320×640): Startbildschirm mit Kontakt, Kopfzeile mit „OpenCom“ + orangem „Hilfe“-Button, Status „Anrufe möglich“, Fußbereich „Kontakte bearbeiten“ + „Letzte Anrufe | Meine Nummer“; keine Überlappung von Titel und Hilfe auf 320 px; „Kontakte bearbeiten“ öffnet Dialog mit „Kontakt hinzufügen“ / Kontakt / „Abbrechen“; „Meine Nummer“ öffnet Dialog mit Kurz-Nummer, QR-Code, Name ändern, Kopieren/Teilen, „Helfer-Einstellungen“, Schließen; „Helfer-Einstellungen“ öffnet Sprache ändern / Akku & Hintergrund / Gerät wechseln / Zurück; Hilfe-Bildschirm zeigt „Ihr Hilfe-Kontakt“ als erste Karte oben; keine FATAL/ANR. Unit-Tests: 199 Tests, 3 bekannte Fehler wie zuvor (2× ContactListShareActivityTest, 1× PortableSettingsBackupTest Java-21-Umgebung).
- **APKs:** VersionCode 526 / VersionName 20270101-04, v2-signiert. ARM64: `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-526.apk`, SHA-256 `cba2e63f5f3f3b8e01bef4a576b7977bf7a78812190e5964de0a3916d47e2d30`. x86_64-Test: `/tmp/opencode/OpenCom-526-x86_64-release.apk`, SHA-256 `f6781dbe9aaf29184441711e58d9b3017d9bed1de8bde2315828fd4022df9644`.


## FCM aktiviert & Ende-zu-Ende getestet (Version 527 / 20270101-05)

- **FCM ist jetzt aktiv:** Die zum öffentlichen Jami-DHT-Proxy (`dhtproxy.jami.net`) passende Firebase-Konfiguration (Jami-Projekt `gnu-ring`, Sender `46459832812`, App-ID `1:46459832812:android:e3ff7f02d31c42d7`) liegt als `jami-android/app/google-services.json` lokal vor (per `.gitignore` nicht im Git). Die `google-services`-Plugin-Verarbeitung erzeugt die Firebase-Ressourcen im Build; das Release-APK enthält sie. Ohne lokale `google-services.json` baut die App weiterhin und fällt auf den FGS-Fallback zurück.
- **Test auf Emulator (Pixel_10 API36, GMS vorhanden, x86_64 Release 527):** FCM-Token erfolgreich erhalten (`FCM token received`), Verbindungsmodus `FCM push`, `push_notifs=true`, `persistent_notif=false`. Echte Push-Nachrichten vom Jami-Proxy (`from=46459832812`, Priority high) kamen an.
- **Hintergrund-/Cold-Start-Test:** App im Hintergrund → Konten nach Grace deaktiviert (`App went to background with push enabled — deactivating accounts`). Anruf vom zweiten Emulator (nudgebox, 320×640, kein GMS, FGS-Modus) → FCM-Push weckt die App, startet den Prozess nach `kill -9` neu, reaktiviert die Konten und liefert den Anruf (`New incoming call`, `RINGING`, Benachrichtigung `incoming_call2` „Eingehender Anruf von Enkel“).
- **Gerät ohne GMS (nudgebox_api35, mit derselben `google-services.json` gebaut):** `Google Play services unavailable (status=9) -> foreground service fallback`; Firebase wird nicht für Push genutzt, der bisherige FGS-Fallback bleibt aktiv.
- **Hinweis:** Die Firebase-Konfiguration ist absichtlich nicht im Git (`.gitignore`), da sie sonst beim Klonen/Bauen fehlt bzw. Secret-Scanner anschlagen kann; das fertige Release-APK enthält die Konfiguration. Die Firebase-Konfiguration gehört zum Jami-Projekt `gnu-ring`; bei einem eigenen Firebase-Projekt müsste auch das Push-Gateway des DHT-Proxys dazu passen.
- **Tests:** 199 Unit-Tests, 196 grün, dieselben 3 bekannten Fehler (2× `ContactListShareActivityTest`, 1× `PortableSettingsBackupTest` Java-21-Umgebung).
- **APKs:** VersionCode 527 / VersionName 20270101-05, v2-signiert. ARM64: `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-527.apk`, SHA-256 `39822bd811c8886665dff40f3bf249cb475d79d929a562c9b27e4925113b4fe9`. x86_64-Test: `/tmp/opencode/OpenCom-527-x86_64-release.apk`, SHA-256 `3ede576e64e4ac326984c70e293cb27aa5187484a2c44e998899dde09d8585e3`.


## Große Systemschrift / maximale Schriftgröße repariert (Version 528 / 20270101-06)

- **Problem:** Bei Omas Handy war die Systemschrift auf „ganz groß“ (2,0×) gestellt. Die Senior-UI nutzt bereits große Basisschrift (18–36 sp); mit 2,0× wurden feste Button-Höhen und `maxLines=1` überschritten: „Anrufen“ in der Kontakt-Kachel, „Letzte Anrufe“/„Meine Nummer“ und Dialoge waren abgeschnitten bzw. kaum lesbar.
- **Lösung 1 – Schrift-Skalierung begrenzen:** Neues `SeniorFontScale` kappt die effektive System-Schriftgröße in `SeniorHomeActivity`, `SeniorHelpActivity`, `SeniorNfcActivity`, `SeniorQrScanActivity` und (im Senior-Modus) `CallActivity` auf maximal **1,3×**. Die App bleibt damit auch bei Systemschrift 2,0× deutlich größer als Standard, ohne zu zerreißen.
- **Lösung 2 – flexible Layouts:** Alle festen Button-Höhen in Startbildschirm, Hilfe, Anruf, NFC-/QR-Screens und Dialogen wurden auf `wrap_content` + `minHeight` umgestellt; „Letzte Anrufe“/„Meine Nummer“ dürfen jetzt zweizeilig umbrechen, Kontakt-Kacheln wachsen mit dem Text, NFC-Inhalt ist scrollbar. Speisen bleiben scrollbar.
- **Tests (Emulatoren x86_64, Systemschrift `font_scale=2.0`):**
  - Pixel_10 (1080×2424) und nudgebox_api35 (320×640): Startbildschirm mit „OpenCom“/„Hilfe“, Status „Anrufe möglich“, oranger Berechtigungsbutton, Kontakt-Kachel „Oma/Enkel – Anrufen“, „Kontakte bearbeiten“ und „Letzte Anrufe | Meine Nummer“ vollständig lesbar, nichts abgeschnitten; auf 320 px bricht „Meine Nummer“ sauber zweizeilig um.
  - Hilfe-Bildschirm: „Ihr Hilfe-Kontakt“-Karte, „Hilfe holen“ und „Zurück“ vollständig sichtbar (Karteninhalt scrollt).
  - Dialog „Meine Nummer“: Titel, QR-Code, Erklärung, Name und Kurz-Nummer lesbar; restlicher Inhalt per Scroll erreichbar.
  - Anrufansicht (eingehend und ausgehend) auf beiden Emulatoren: Status, Name, „Annehmen“/„Ablehnen“/„Auflegen“ vollständig sichtbar.
  - Unit-Tests: 199 Tests, 196 grün, dieselben 3 bekannten Fehler (2× `ContactListShareActivityTest`, 1× `PortableSettingsBackupTest` Java-21-Umgebung).
- **APKs:** VersionCode 528 / VersionName 20270101-06, v2-signiert, inkl. FCM-Konfiguration. ARM64: `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-528.apk`, SHA-256 `98affe3017af49bd843a55f46850c23e8c24d3edb9a34d34ed5e6aabc2dd2202`. x86_64-Test: `/tmp/opencode/OpenCom-528-x86_64-release.apk`, SHA-256 `0e88be0f6bda8bc2ef6587f3bbed10f1f3dea0024fea9d28c03f9222084419dc`.


## Kontakt-Kachel wieder kompakt (Version 529 / 20270101-07)

- **Ursache:** Bei der Umstellung auf `wrap_content` (Font-Fix 528) gewann das XML-`android:minHeight="132dp"` der Kontakt-Kachel gegen die bisherige feste 64-dp-Höhe. Außerdem setzten die kompakten Footer-Buttons ebenfalls auf 64 statt 48 dp. `MaterialButton.minHeight` ist zudem die TextView-Mindesthöhe, nicht die View-Mindesthöhe (`minimumHeight`), weshalb der Code-Wert nicht griff.
- **Fix:** Kontakt-Kachel auf `minHeight=64dp` und Padding 4 dp zurückgesetzt; bei den vom Kompakt-Layout gesteuerten Home-Buttons wurde das XML-`minHeight` entfernt und die kompakten Mindesthöhen (48/52/60/64 dp) über `View.minimumHeight` gesetzt. Bei großer Schrift wachsen die Buttons weiterhin per `wrap_content` mit, bleiben aber im Normalzustand wieder so kompakt wie vor 528.
- **Tests (nudgebox 320×640, Schrift `font_scale` 1,0 und 2,0):**
  - `font_scale=1.0`: Kontakt-Kachel 64 px (vorher 132 px), „Kontakte bearbeiten“ 48 px, „Hilfe“ 52 px, „Kontakt hinzufügen“/Fußzeile wieder wie im kompakten Layout.
  - `font_scale=2.0` (effektiv 1,3×): Kontakt-Kachel 64 px und vollständig lesbar („Oma / Anrufen“), „Letzte Anrufe“ 48 px, „Meine Nummer“ bricht zweizeilig auf 58 px um, kein Text abgeschnitten.
  - Unit-Tests: 199 Tests, 196 grün, dieselben 3 bekannten Umgebungsfehler.
- **APKs:** VersionCode 529 / VersionName 20270101-07, v2-signiert, FCM aktiv. ARM64: `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-529.apk`, SHA-256 `6c2601297e9c8fdc2f966ea71e221c0f424d6f9f1f70719c649558fc54d45b44`. x86_64-Test: `/tmp/opencode/OpenCom-529-x86_64-release.apk`, SHA-256 `d6ac9fc916a5f5ed86f28214a91b5d23107de15e6076468dfc80ffad9f0b6835`.


## Schneller Offline-/LAN-Start ohne Internet (Version 530 / 20270102-01)

- **Beobachtung:** In einem isolierten WLAN/LAN ohne Internet zeigte OpenCom erst nach ca. 2 Minuten „Anrufe möglich“; danach funktionierten Anrufe.
- **Ursachen:**
  - Im lokalen DHT-Modus (`proxyEnabled=false`) versuchte der Daemon weiterhin, `turn.jami.net` aufzulösen (`TurnCache`). Bei nicht erreichbarem DNS blockierte die synchrone Auflösung den Daemon-Thread (im Pixel-Log ca. 17 s pro Konto-Start; je nach DNS-Timeout deutlich länger).
  - Zusätzlich wurde `bootstrap.jami.net` auch im Offline-Modus aufgelöst/angepingt; ohne Bootstrap-Statuswechsel lief der lokale Multicast-Retry-Timer der Peer-Erkennung nicht zuverlässig an (Backoff 10+20+40+60 s ≈ 2 Minuten).
  - Android-WLAN filtert Multicast ohne gehaltenen `WifiManager.MulticastLock`; die lokale DHT-Erkennung konnte dadurch Pakete verlieren.
  - Neu angelegte/importierte Konten erhielten offline zunächst `proxyEnabled=true`, weil der Netzwerkmodus vor der Kontoanlage ermittelt wurde.
- **Fix:**
  - `SIPAccountBase`/`JamiAccount`: TURN-Auflösung wird im lokalen Modus (`proxyEnabled=false`) übersprungen.
  - `JamiAccount::doRegister_`: Standard-Bootstrap `bootstrap.jami.net` wird im lokalen Modus ausgelassen (benutzerdefinierte Bootstrap-Einträge bleiben erhalten) und `dht_->connectivityChanged()` stößt den lokalen Peer-Discovery-Timer an.
  - `DaemonNetworkMonitor`: hält im lokalen Modus `MulticastLock` `opencom-local-dht` (Freigabe bei DHT-Proxy-Modus/Stop), beobachtet die Kontoliste und wendet den erkannten Modus auch auf neu angelegte/importierte Konten an.
  - `NetworkUtils.hasValidatedInternet()` zentralisiert die Prüfung; Kontoanlage/-import im Senior-Modus setzt `PROXY_ENABLED` passend zum validierten Internet.
- **Tests (zwei Android-16-x86_64-Emulatoren, gemeinsames virtuelles WLAN 10.0.2.16/17, Internet per iptables blockiert, DNS verworfen, Mobilfunk aus, WLAN unvalidiert):**
  - Frische Offline-Einrichtung auf beiden Emulatoren: kein `Using proxy`, keine TURN-Auflösung im lokalen Modus, `MulticastLock` gesetzt; „Anrufe möglich“ nach ca. 1,7–3,7 s inkl. frischer Kontoanlage bzw. 0,7 s nach Kaltstart mit bestehendem Konto (vorher bis zu ~2 min).
  - Wechsel online → offline: 0,13 s nach Netzwerkwechsel wieder `REGISTERED`/„Anrufe möglich“; Wechsel offline → online: DHT-Proxy aktiv, `MulticastLock` freigegeben, „Anrufe möglich“ in < 1 s.
  - Offline-Anruf: Kontakt per BLE-Nähe gekoppelt, Anruf angenommen, beide Seiten „Verbunden“ mit laufender Gesprächsdauer, sauberes Auflegen.
  - Unit-Tests: 199 Tests, 196 grün, dieselben 3 bekannten Umgebungsfehler (2× `ContactListShareActivityTest`, 1× `PortableSettingsBackupTest`).
  - **Grenzen:** Auf physischen Geräten (Pixel 10/Huawei/Redmi) noch nicht mit Version 530 gegengeprüft; echte WLAN-Multicast-Filterung und OEM-Akkuverhalten müssen dort noch bestätigt werden.
- **APKs:** VersionCode 530 / VersionName 20270102-01, v2-signiert, FCM aktiv. ARM64: `OpenCom-release-arm64.apk` / `OpenCom-release-arm64-530.apk`, SHA-256 `528c2b308f20d97d537f8771c78ca731ff9afbfe72fd4e4de9f7a262c0f5e767`. x86_64-Test: `/tmp/opencode/OpenCom-530-x86_64-release.apk`, SHA-256 `c0067c869944738668439161c3a14f05742faae4a8f647666a600cadbcd93b3d`.
