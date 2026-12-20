# NightWave IPTV 0.7.0

## Wiedergabe

- Der erste Klick startet die Live-Vorschau. Ein zweiter Klick auf denselben Sender öffnet das Vollbild ohne neue Stream-Anforderung. Ein langer Druck öffnet die Details.
- Beim Fokuswechsel zu einem anderen Sender endet die Vorschau. Zurück führt vom Vollbild zur Vorschau und dann zur Liste.
- Das Vorschaufenster zeigt Senderlogo, Name und bei passenden Zeitdaten die aktuelle Sendung. XMLTV-Downloads werden kurzzeitig zwischengespeichert.
- Filme und Serien starten direkt im Vollbild. Die gemeinsame Steuerung blendet sich nach drei Sekunden Inaktivität aus. Bei Pause bleibt sie sichtbar.
- Android 8.0 oder neuer. Test-APK mit Android-Debugsignatur, Versionscode 7.

## Testumfang

Fünf Robolectric-Tests für die Player-Oberfläche und fünf Java-Regressionstests. Die Android-Tests simulieren Eingaben und Wiedergabezustände. Die Wiedergabe mit einem echten Anbieter, Audio- und Untertitelspuren, Systemleisten und Fernbedienung auf physischen Geräten muss noch geprüft werden.
