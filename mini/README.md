# bTUNES Mini

Kleiner Bruder von bTUNES für alte Handys ab **Android 4.4** (gebaut für ein Galaxy S3 Neo, das als Musikquelle per Kopfhörerkabel an einem alten Radio hängt).

- **Platte:** Plattenspieler mit drehendem Cover als Etikett. Platte antippen = Start/Pause, nach links/rechts wischen = nächstes/voriges Stück bzw. nächster Sender
- **Musik:** Alben mit Cover aus der Musik auf dem Handy, „Alles zufällig“, „Neu einlesen“ nach dem Kopieren per USB
- **Radio:** voreingestellte Sender (Bayern 1/2/3, BR24, BR-Klassik, Antenne Bayern, Deutschlandfunk, Ö3, FM4) aus dem freien Verzeichnis radio-browser.info, Suche, eigene Liste (lange drücken = sortieren/entfernen); bei Verbindungsabbruch wird automatisch neu verbunden
- **Podcasts:** Suche, Abos, Folgen streamen oder herunterladen, Position wird gemerkt, Kapitel (aus dem Feed oder aus Zeitmarken in der Beschreibung)
- **Radio-Modus:** Bildschirm bleibt an und dunkelt nach 1 Minute ab, nach dem Einschalten des Handys geht's automatisch weiter

Technik: natives Java ohne Web-Oberfläche, ExoPlayer 2.19 (letzte Reihe für Android 4.4), Conscrypt + mitgelieferte Stammzertifikate, damit heutige HTTPS-Seiten auf KitKat funktionieren.

**Installieren:** Unter *Releases* → `mini-latest` die Datei `bTUNES-Mini.apk` aufs Handy laden und öffnen (vorher in den Einstellungen unter *Sicherheit* „Unbekannte Quellen“ erlauben).

Gebaut wird über `.github/workflows/mini.yml` – nur wenn sich etwas in `mini/` ändert, unabhängig vom großen bTUNES.
