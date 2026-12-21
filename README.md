# NightWave IPTV · 1.4.1 Public Beta

[Download the signed APK](https://github.com/fhck4fdsdd-hub/IPTV/releases/tag/v1.4.1) · [Report a bug](https://github.com/fhck4fdsdd-hub/IPTV/issues/new/choose) · [Privacy](PRIVACY.md) · [Third-party notices](app/src/main/assets/licenses.txt)

NightWave is a remote-friendly player for Android 8+, Android TV and compatible Fire TV devices. Bring your own authorized M3U playlist or Xtream account. No channels, movies, subscriptions or login details are included.

### Try the beta

1. Install the signed APK over your existing NightWave installation. Stop if Android reports a signature mismatch. Uninstalling deletes local data. The in-app updater checks stable releases only.
2. Select your source and connect over HTTPS. If your provider requires insecure HTTP, review the warning for that provider. Previous device-wide HTTP permissions do not carry over.
3. Use the left arrow to open the library. Browse the guide, search for programs or try Multiview if your device and account support multiple simultaneous streams.

The interface follows the device language, with German and English available. **The sports calendar is on by default.** It contacts ESPN and TheSportsDB. You can turn it off during setup or in Settings → Home screen. An existing opt-out is respected. Scores may be delayed and broadcast matches are suggestions.

Feedback on remote navigation, startup time and playback on real devices is welcome. Please include the device model, OS and steps to reproduce. Never share credentials, QR codes, playlist links or unredacted logs.

## Änderungen und Einrichtung ab 1.4

- **HTTPS als Standard**. Die HTTP-Ausnahme gilt ab 1.4.1 für den jeweiligen Anbieter einschließlich Streams, EPG und Bildern. Frühere geräteweite Freigaben müssen neu bestätigt werden.
- **Android-Handy koppeln**. Am TV unter „Mit Handy einrichten“ den verschlüsselten Code anzeigen. Auf einem zweiten Android-Gerät den Code fotografieren und in NightWave bei der Einrichtung über „Foto des TV-Codes öffnen“ auswählen. Nur eigene Codes verwenden. Der Code enthält einen einmaligen Schlüssel. Foto privat halten und anschließend löschen. Die Browseralternative ist unverschlüsselt.
- **Anbieter wechseln**. Acht getrennte Plätze mit eigenen Katalogen und Profilverläufen. Entfernen und Ersetzen löscht auch zugehörige Timer und Aufnahmen. Alle Profile teilen sich die Anbieter. Verschlüsselte Backups übertragen Profilnamen, Wiedergabeoptionen, Favoriten und Fortschritt des aktuellen Platzes. Sie enthalten keine Zugangsdaten, PINs oder Videos. Das Backup-Passwort ist nicht wiederherstellbar.
- **Aktuelles**. Der Online-Sportkalender ist standardmäßig aktiv und kontaktiert ESPN und TheSportsDB. Eine gespeicherte Abwahl bleibt erhalten. Du kannst ihn bei der Einrichtung und unter Einstellungen → Startseite ausschalten. Daten und Logos können unvollständig oder verzögert sein. Die Zuordnung zum EPG ist ein Vorschlag. Vor einer Aufnahme Sender und Uhrzeit prüfen.
- **Live-TV**. Unter EPG → TV-Optionen gibt es Multiview (2–4 Verbindungen und ausreichend Decoder erforderlich) und, nach einer Katalogaktualisierung, Xtream-Catch-up bei Sendern mit Archiv. Die Zeitversatzfunktion nutzt das verfügbare Spulfenster des Streams. Serienregeln suchen beim App-Start und Öffnen des Senderprogramms nach identischen Titeln auf demselben Sender. Wiederholungen sind möglich. Gesperrte Sender werden bei der automatischen Planung übersprungen. Bei Überschneidungen hat der bestehende Timer Vorrang.
- **Updates**. Unter Einstellungen → Updates manuell oder optional täglich beim Start nach regulären GitHub-Releases suchen. Die App prüft Download-Adresse, SHA-256, Paketnamen, Version und Signatur. Android entscheidet über die Installation. Das erste Update auf 1.4.0 erfolgt manuell.

Für den Gerätecheck auf Fire TV bitte das Update über die vorhandene App installieren, die Fernbedienung in großen Kategorien prüfen und mit berechtigten Quellen Wiedergabe, Aufnahme, Archiv, Sport und mehrere parallele Streams testen. Die folgenden älteren Versionshinweise sind historisch.

[Aktuelle APK bei GitHub Releases](https://github.com/fhck4fdsdd-hub/IPTV/releases/latest)

NightWave ist ein IPTV-Player für Android und Android TV ab Android 8. Du benötigst eine eigene berechtigte Quelle per Xtream oder M3U. Für ein Update von 0.17.0 installiere die APK über die vorhandene App. Bei einer Signaturwarnung brich die Installation ab. Eine Deinstallation löscht deine lokalen Daten.

Unter „Einstellungen → Zeitzone“ wählst du zwischen Wien/Berlin mit automatischer Sommerzeit und der Zeitzone deines Geräts. Die Auswahl gilt für Sportkalender, TV-Programm und Aufnahmezeiten. Bereits geplante Aufnahmen behalten ihren absoluten Startzeitpunkt.

Auf der Profilseite stehen „Profil bearbeiten“ und „Profil hinzufügen“ unten rechts. Von der letzten Profilzeile kommst du mit ↓ zu den Aktionen. Langes Drücken auf ein Profil öffnet weiterhin die Umbenennung.

Während der Profilwahl beginnt der XMLTV-Abruf. Die App verwendet vorhandene Programmdaten für laufende Sendungen und fasst gleichzeitige Anfragen für denselben Sender zusammen. Cover werden beim Anzeigen geladen und für bis zu 24 Stunden im privaten App-Cache wiederverwendet. Android kann die Dateien bei Platzmangel früher entfernen.

Nach der Einrichtung wählst du beim App-Start dein lokales Profil. Das Hauptprofil übernimmt die bisherigen Favoriten und Wiedergabestände. Unter „Einstellungen → Profil“ lassen sich weitere Profile anlegen, auswählen und umbenennen. Anbieter, PIN-Schutz, Aufnahmen und Geräteeinstellungen bleiben gemeinsam.

Mit offener Live-Vorschau wechseln ↑ und ↓ nach einer kurzen Pause automatisch den Sender. Bei gesperrten Sendern erst OK drücken und die PIN eingeben. Zurück schließt die Vorschau. Im Vollbild sind Bildformat, Tonspur und Untertitel direkt unter den Wiedergabesteuerungen erreichbar.

Unter dem Zahnrad → „Intro und Abspann festlegen“ kannst du die aktuelle Position als Intro-Anfang oder -Ende markieren. Die App merkt sich außerdem auf Wunsch die Restzeit ab Abspannbeginn für weitere Folgen dieser Serie im jeweiligen Profil.

Bei vorhandener Folge kannst du im eingeblendeten Player oben direkt „Nächste Folge“ wählen. Für die zusätzliche Einblendung gegen Ende verwendet die App benannte ID3-Kapitel, optionale Anbieterfelder oder die selbst markierte Restzeit. Bei sehr späten Marken erscheint der Hinweis bei üblichen Folgenlängen spätestens 30 Sekunden vor Schluss. Ohne Marken schätzt die App den Zeitpunkt anhand der Laufzeit. Fehlt die Player-Laufzeit, prüft sie Xtream-, M3U- und gespeicherte Zeitangaben. Fehlen auch diese, kann nur eine explizite Abspannmarke den Hinweis auslösen. Der Hinweis wechselt die Folge erst auf Tastendruck.

In der Bibliothek erreichst du über „Aktuelles“ mit ↑ die Lupe. Mit → geht es weiter zu Aufnahmen und Einstellungen. Unter dem Zahnrad findest du auch den Profilwechsel.

Der Sportkalender auf „Aktuelles“ lädt Fußballtermine von ESPN und Dartstermine von TheSportsDB für heute und morgen. Bei fehlenden Fußballterminen wird auch TheSportsDB abgefragt. An diese Dienste gehen Datums- und Sportabfragen sowie gegebenenfalls Abrufe von Vereinswappen. IPTV-Zugangsdaten werden dabei nicht übertragen. Die App speichert die Termine bis zu 15 Minuten im Arbeitsspeicher. Uhrzeiten folgen der gewählten Zeitzone. Für manche Turniere liegen nur Tagesangaben vor. Die Auswahl kann unvollständig sein.

„Heute im TV“ zeigt laufende und später am selben Tag beginnende Übertragungen aus dem EPG. OK öffnet Details und Aufnahmeplanung. Laufende Sendungen kannst du dort direkt ansehen. „Jetzt“ bezieht sich auf den Sendeplan. Titel, Kategorien und Sendernamen helfen bei der Zuordnung, deshalb können Einträge fehlen oder falsch zugeordnet sein. Gesperrte Sender bleiben ausgeblendet. Wenn das automatische XMLTV keine Treffer liefert, prüft NightWave bei Xtream zusätzlich bis zu zwölf Sportsender einzeln.

Beim Scrollen werden weitere Kategorien, Filme, Serien und Sender automatisch eingeblendet.

Im Live-TV öffnet „Kategorien“ die Sendergruppen und Sortierung. Der Fokus startet auf einem Sender. Mit OK öffnest du die Vorschau und mit erneutem OK das Vollbild. Rechts wählst du Sendungen auf der Zeitleiste aus. OK zeigt Details und Aufnahmeoptionen. Links gehst du zurück bis zum Sender und von dort ins Seitenmenü. Auf dem Touchscreen kannst du Sender oder Sendungen direkt antippen. Unter „Einstellungen → EPG-Quelle“ kannst du die automatische Programmquelle durch eine XMLTV-URL ersetzen.

„Aufnahmen“ enthält Timer und lokale Dateien. Unterstützt werden unverschlüsselte MPEG-TS-Streams und HLS mit TS-Segmenten. Eine Aufnahme gleichzeitig, bis zu sechs Stunden. Für Timer muss Android gegebenenfalls „Alarme und Erinnerungen“ erlauben. Nach einem Geräteneustart bitte geplante Aufnahmen entfernen und neu anlegen. Die Aufnahme benötigt eine freie Verbindung zum Anbieter. Die Dateien werden bei der Deinstallation gelöscht.

[Änderungen und Testumfang](CHANGELOG.md)
Eigenständige Android-App für Smartphone und Android TV, Deutsch.

## Installation der APK (wenn separat mitgeliefert)
1. APK auf das Android-Gerät übertragen und öffnen. Bei Android TV kann die Datei über USB oder einen Dateimanager übertragen werden.
2. Android kann die Erlaubnis zur Installation unbekannter Apps für genau den verwendeten Dateimanager oder Browser verlangen. Nur die eigene vertrauenswürdige APK installieren; die Erlaubnis danach wieder entziehen.
3. NightWave IPTV starten. Android 8 (API 26) oder neuer wird benötigt.
4. Eine Quelle wählen: Xtream Codes (Serveradresse, Benutzername und Passwort), M3U-Link oder lokale M3U-Datei.
5. „Verbinden und Inhalte laden“ wählen. Es werden ausschließlich die Inhalte des eigenen IPTV-Anbieters geladen.

Version 1.0.0 wird als signierter Release-Build verteilt. Für die Aktualisierung der früheren Testversionen verwendet die APK eine Signaturhistorie. Ab Android 9 gilt der neue Release-Schlüssel, auf Android 8 weiterhin der bisherige Schlüssel.

**Upgrade von v0.3:** Der ursprüngliche Test-Signaturschlüssel war in der neuen Build-Umgebung nicht mehr verfügbar. Version 0.4 ist deshalb mit einem neuen, im privaten Projektarbeitsbereich aufbewahrten Testschlüssel signiert. Android kann Version 0.4 nicht über Version 0.3 installieren. Deinstalliere Version 0.3 einmalig, bevor du die neue Version installierst. Dabei gehen die lokal gespeicherten Zugangsdaten, Favoriten und Fortschritte verloren. Sichere benötigte Angaben vorher außerhalb der App. Die neue APK besitzt weiterhin dieselbe App-ID und benötigt Android 8 oder neuer.
 
## Version 0.6: eigenständige Weiterentwicklung anhand der technischen Referenz
Eine bereitgestellte APK von 8K Player Vip+ 1.33 wurde ausschließlich statisch anhand ihrer Paketmetadaten und enthaltenen Bibliotheksnamen verglichen. Die APK enthält Hinweise auf OkHttp, Realm, Leanback sowie native FFmpeg-Komponenten. Daraus geht nicht hervor, welcher konkrete HTTP-Ablauf oder welche Anbieteranbindung zur Laufzeit verwendet wird. Kein proprietärer Code, kein Zugang, kein fremdes natives Modul, keine Datenbank und kein Design aus der Referenz-APK wurde übernommen.

- NightWave nutzt jetzt OkHttp 4.12.0 (veröffentlichte Open-Source-Bibliothek) für Netzwerkanfragen. Die App behält die zuvor getesteten Timeouts, Redirect-Sicherheit, Fehlermeldungen, Abbruch und Wiederholungslogik bei. Ein eigenes Programm verwendet die reguläre Identifikation seiner Netzwerkbibliothek; es gibt sich nicht als die Referenz-App aus.
- Der einmal erfolgreich importierte Katalog wird komprimiert und in einem app-privaten, AES-GCM-verschlüsselten Snapshot gespeichert. Der Schlüssel liegt im Android Keystore. Einzelne authentifizierte Blöcke erlauben das Lesen großer Kataloge ohne einen zweiten unkomprimierten Komplettbuffer. Daten sind an den jeweiligen Anbieterzugang gebunden. Die Datei enthält keine Videoinhalte.
- Beim nächsten Start lädt NightWave vorhandene Katalogdaten lokal. Auf der Startseite steht Datum/Uhrzeit des Katalogs und „Aktualisieren“. Ein fehlgeschlagener oder nur teilweise erfolgreicher Refresh ersetzt einen bereits vollständigen, passenden Katalog nicht. „Anbieter entfernen“ löscht auch den gespeicherten Katalog.
- Im Player gibt es die Auswahl „Extern“ für einen selbst ausgewählten, installierten Videoplayer. Die Übergabe der Streamadresse kann Zugangsdaten enthalten und muss ausdrücklich bestätigt werden. Der Fortschritt im externen Player wird nicht erfasst. Media3 bleibt der fest eingebaute Player; die FFmpeg-Komponenten der Referenz wurden nicht übernommen.
- Version 0.6 hat denselben Test-Signaturschlüssel wie Version 0.4 und 0.5. Ein direktes Update ist möglich, wenn diese App-Version installiert ist.
- Tests: dieselben verzögerten HTTP-Antworten, Wiederholungen, Weiterleitungen, gzip und QR-Eingaben mit OkHttp erfolgreich. Der verschlüsselte Snapshot mit 75.000 synthetischen Testeinträgen wurde vollständig gespeichert und zurückgelesen (1,31 MiB bei dieser Teststruktur), geänderte Daten, falscher Anbieter/Schlüssel, abgeschnittene Datei und unzulässige Eintragszahl wurden abgewiesen. Android Keystore, reale Stream-Kompatibilität und Fire-TV-Bedienung müssen noch auf dem tatsächlichen Gerät getestet werden.

## Version 0.5: stabilerer Verbindungsaufbau und Timeout-Diagnose
- Katalog-, M3U- und Xtream-Anfragen: Verbindungsaufbau bis 30 Sekunden, Antwort/Lese-Timeout bis 180 Sekunden ohne weitere Daten (kein Gesamtdownload-Limit in Sekunden).
- Bei einem Timeout vor Beginn der Übertragung erfolgt ein einmaliger erneuter Versuch mit unkomprimierter Datenanfrage; HTTP 401/403/429 werden nicht automatisch wiederholt.
- Ladeanzeige zeigt aktuelle Phase, vergangene Zeit und empfangene Datenmenge. Bei bekanntem Antwortumfang wird ein Fortschrittsbalken angezeigt.
- Präzisere Fehlerhinweise für DNS, HTTPS, HTTP-Fehler, fehlende Serverantwort und unterbrochenen Download. Weiterleitungen auf gültige HTTP(S)-Adressen werden berücksichtigt, mit Schutz vor HTTPS-zu-HTTP-Downgrade. Keine Zertifikatsprüfung wird deaktiviert.
- Der M3U-Link wird standardmäßig verborgen. Bei kompatiblen get.php-Links kann die App die enthaltenen Xtream-Zugangsdaten lokal übernehmen. Der Benutzer muss die Verbindung anschließend bestätigen. Nicht jeder Anbieter unterstützt Xtream.
- Version 0.5 verwendet denselben Test-Signaturschlüssel wie Version 0.4. Ein normales Update ist möglich, wenn auf dem Gerät genau diese Version von NightWave installiert ist; die Einstellungen bleiben beim Update erhalten. Keine Deinstallation nötig.

## QR-Code: Zugang bequem am Handy eingeben
1. Auf dem Fire TV in der Einrichtung oder unter Einstellungen auf **Mit Handy einrichten · QR-Code** drücken.
2. Handy und Fire TV müssen im selben vertrauenswürdigen Heimnetz (WLAN oder LAN) sein.
3. Scanne den Code mit der Handy-Kamera, öffne die lokale Webseite und wähle Xtream Codes oder M3U-Link.
4. Gib Serveradresse, Benutzername und Passwort bzw. den vollständigen M3U-Link ein und sende die Daten an den TV.
5. Am TV die übernommenen Daten mit **Verbinden und Inhalte laden** bestätigen.
 
Der QR-Code enthält nur eine einmalig gültige lokale Adresse mit einem zufälligen Token. Die Eingabeseite läuft direkt auf dem Fernseher und wird nach einem gültigen Formular, nach fünf Minuten, beim Schließen oder beim Wechsel der App beendet. Kein externer Dienst ist erforderlich. Das Handy-Formular verwendet lokal HTTP (keine Transportverschlüsselung). Verwende deshalb nur ein vertrauenswürdiges Heimnetz, nicht öffentliches WLAN. M3U-Dateien selbst werden weiterhin über den Dateiauswahldialog ausgewählt; per QR werden Texteingaben übertragen.

## Große Senderlisten
Die alte 40-MiB-Grenze wurde für M3U-Dateien und M3U-Links entfernt. M3U (auch gzip) wird jetzt zeilenweise verarbeitet; auch die Xtream-Inhaltslisten werden schrittweise eingelesen. Als Schutz vor extremen Datenmengen gilt ein Sicherheitslimit von 512 MiB für den entpackten Katalog. Die Anzahl der im Speicher gehaltenen Einträge hängt vom Gerät ab; beim Erreichen der Speichergrenze zeigt die App ausdrücklich an, dass der Katalog unvollständig ist. Große Listen können einige Minuten laden. Auf echtem Fire TV wurde die maximale Kapazität noch nicht gemessen.

## Aus dem ZIP selbst bauen
- ZIP vollständig entpacken; den Ordner NightWaveIPTV in Android Studio öffnen.
- Android SDK 35 mit Build Tools 35.0.0 installieren; JDK 17 oder 21 verwenden.
- Gradle-Synchronisierung zulassen (Google Maven und Maven Central müssen erreichbar sein).
- Build > Build Bundle(s) / APK(s) > Build APK(s) wählen oder im Projektverzeichnis ausführen:
  - Linux/macOS: `./gradlew :app:assembleDebug`
  - Windows: `gradlew.bat :app:assembleDebug`
- Die APK liegt danach unter `app/build/outputs/apk/debug/app-debug.apk`.
- Für den unsignierten Release-Build verwende `:app:assembleRelease`. Die öffentlichen GitHub-Releases werden außerhalb des Repositorys mit Androids `apksigner` signiert.

Das Projekt nutzt Gradle 8.9, Android Gradle Plugin 8.7.3 und AndroidX Media3 1.5.1 (ExoPlayer, HLS, DASH und PlayerView) sowie ZXing Core 3.5.3 für QR-Codes und OkHttp 4.12.0 für Netzwerkverbindungen. Die Versionen sind bewusst festgelegt, damit das Projekt reproduzierbar gebaut werden kann. Der offizielle Gradle Wrapper ist enthalten. Ein persönlicher Signaturschlüssel ist nicht enthalten.

## Umgesetzte Funktionen
- Eigenständige dunkelblaue/türkise Oberfläche mit Posterreihen, abspielbaren Film- und Seriendetails, Kategorien, Suche und Favoriten.
- Ein Anbieter je Gerät: Xtream Codes, M3U-URL oder lokale M3U-Datei.
- M3U-Import inkl. tvg-id, tvg-logo, group-title, EXTGRP und EPG-Adresse aus dem Header.
- Xtream-API-Anmeldung, Live-TV, VOD, Serien, Staffeln und Episoden.
- Integrierter Media3-Player mit Resume-Punkten und automatischer nächster Episode; Senderwechsel innerhalb der Live-TV-Liste im Player.
- Kanalweiser EPG: Xtream get_short_epg bzw. XMLTV bei M3U (falls passende Daten vorhanden).
- Fokusrahmen, TV-Launcher-Eintrag, D-Pad-bedienbare Menüeinträge, Poster, Listen und Wiedergabe.
- Anbieter-Konfiguration per Android Keystore (AES/GCM) verschlüsselt, kein Backup der App-Daten.
- Favoriten und Wiedergabefortschritt lokal gespeichert.

## Teststatus und Grenzen
- 14 automatisierte Prüfungen des M3U-Parsers und der URL-Verarbeitung: erfolgreich.
- Generierter Testkatalog mit 75.000 eindeutigen Einträgen, 52,5 MiB: normal und gzip vollständig verarbeitet; Warnung bei Begrenzung sowie Schutz gegen überlange Zeilen geprüft.
- QR-Code erzeugt und wieder dekodiert. Beide lokalen Eingabeformulare, ungültige QR-Token, Eingabeprüfung, fremde Herkunft, Einmalverwendung und Ablaufzeit getestet.
- Netzwerk-Tests mit simulierten langsamen Antworten, einmaliger Wiederholung, HTTP-Fehlern, Weiterleitungen, gzip, Xtream-Ableitung und Abbruch erfolgreich.
- Vollständiger Gradle-Build erfolgreich. APK-Signatur (v2), ZIP-Ausrichtung, Paketversion und Android-TV-Startaktivität verifiziert.
- Noch kein Test auf echtem Android-TV, Smartphone oder mit einem echten IPTV-Konto. Die tatsächliche Stream-Kompatibilität, Fernbedienungsnavigation und Anbieter-APIs müssen mit deinem Gerät überprüft werden.
- M3U ist kein einheitlicher Film-/Serienkatalog: Filme und Episoden werden anhand von Pfad, Gruppenname und SxxExx-Muster erkannt. Details und Cover sind nur so vollständig wie die Daten des Anbieters.
- EPG ist eine senderbezogene Programmübersicht, noch keine vollständige mehrtägige TV-Rasteransicht.
- Keine Catch-up-, DRM-, Timeshift- oder Chromecast-Funktion. Kein Cloud-Sync, keine Mehranbieter-Funktion.
- Media3 unterstützt viele Streamformate, aber Codecs sowie Serverkonfigurationen können die Wiedergabe beeinflussen. Manche Anbieter nutzen abweichende Xtream-API-Strukturen.
- HTTPS ist empfohlen. HTTP ist für kompatible Anbieter und Stream-URLs erlaubt; Zugangsdaten und Streams können dabei unverschlüsselt übertragen werden. Die App fragt vor Verbindung mit einer per HTTP eingegebenen Anbieteradresse nach.
- NightWave enthält keine Senderlisten, Filme, Serien oder Abonnements. Nutze nur Quellen, zu deren Nutzung du berechtigt bist.

## Parser-Test
Mit installiertem JDK und Klassepfad der offiziellen Maven-Abhängigkeiten: `NETWORK_CP` muss den absoluten, durch Doppelpunkt getrennten Pfad zu OkHttp 4.12.0, Okio JVM 3.6.0 und Kotlin stdlib 1.9.10 (inkl. JDK7/JDK8-Module) enthalten. Danach `tests/run-parser-tests.sh` (Linux/macOS). `tests/run-cache-tests.sh` benötigt nur das JDK. Für den großen Listen- und QR-Test den Pfad zur ZXing Core 3.5.3-JAR setzen und `ZXING_JAR=/absoluter/pfad/core-3.5.3.jar tests/run-large-and-pairing-tests.sh` ausführen. Zusätzlich `tests/run-network-import-tests.sh` für die simulierten Netzwerktests ausführen. Die Tests benötigen kein Android-Gerät und keine echten Zugangsdaten. Die Ursache der konkreten Serverantwort auf dem Fire TV ist noch nicht praktisch verifiziert.
