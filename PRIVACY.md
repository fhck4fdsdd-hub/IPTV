# NightWave IPTV · Privacy and data flows

## What stays on your device

NightWave stores encrypted provider credentials, catalog and guide caches in app-private storage. Profile names, settings, watch progress, favorites, artwork, recording details and video files also stay on the device. Profiles share accounts and recordings. Profile selection does not isolate users at the operating-system level. Protect access to your device.

## Network requests

- Your selected providers, stream hosts, artwork servers and TV guide sources receive the requests needed to deliver content. These may contain account credentials. HTTPS is preferred. Enabling HTTP allows people on the network to read or alter traffic for that provider.
- **Sports is enabled by default.** When Home opens, NightWave requests dates, fixtures, scores and team badges from ESPN and TheSportsDB, including their image hosts. The servers receive your IP address and normal request metadata. NightWave does not include IPTV credentials in these sports requests. Turn off the calendar during setup or in Settings → Home screen. See the [ESPN privacy policy](https://privacy.thewaltdisneycompany.com/) and [TheSportsDB](https://www.thesportsdb.com/).
- Manual and optional automatic update checks contact [GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement). Downloading an update contacts GitHub and its file hosts. Android asks before installing.
- Opening a trailer launches YouTube. Choosing an external player sends it the stream URL, which may contain your account details.
- Phone setup works on the local network. Prefer the encrypted Android option. Its QR photo contains a temporary secret. Delete the photo, including synced copies. Browser pairing uses unencrypted HTTP.

## Control and deletion

Settings → Privacy & security → Erase all app data removes local accounts, settings, caches, timers and recordings. Exported backups and photos must be deleted separately. Removing or replacing a provider also deletes its recordings and timers. Other services control their own retention. Never include private data when reporting a problem via GitHub Issues.

## Datenschutz auf Deutsch

Zugänge, Katalog und EPG-Cache liegen verschlüsselt auf dem Gerät. Profile, Einstellungen, Verlauf, Favoriten, Bilder und Aufnahmen bleiben lokal. Alle Profile teilen Anbieter und Aufnahmen. Externe Player erhalten die Stream-Adresse, die Zugangsdaten enthalten kann. Die HTTP-Ausnahme und die Browser-Kopplung erlauben unverschlüsselte Übertragung. Die verschlüsselte Android-Kopplung ist vorzuziehen. Das Codefoto anschließend auch aus synchronisierten Speichern entfernen.

Beim Laden sehen Anbieter, Stream-, Bild- und EPG-Server deine IP-Adresse. Der standardmäßig aktive Sportkalender fragt ESPN und TheSportsDB nach Terminen, Ergebnissen und Bildern. Diese Dienste erhalten IP-Adresse und übliche Anfragedaten. Du kannst den Kalender bei der Einrichtung oder unter Einstellungen → Startseite ausschalten. Updates rufen GitHub auf, Trailer öffnen YouTube. Für die Speicherung bei Drittanbietern gelten deren eigene Regeln.

Unter Einstellungen → Datenschutz & Sicherheit kannst du alle lokalen Daten einschließlich Aufnahmen löschen. Exportierte Sicherungen und Fotos bleiben erhalten. Bitte keine persönlichen Daten in öffentlichen Fehlerberichten teilen.
