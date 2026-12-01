# bTUNES Mini

Kleiner Bruder von bTUNES für alte Handys ab **Android 4.4** (gebaut für ein Galaxy S3 Neo, das als Musikquelle per Kopfhörerkabel an einem alten Radio hängt).

- **Platte:** Plattenspieler mit drehendem Cover als Etikett. Platte antippen = Start/Pause, nach links/rechts wischen = nächstes/voriges Stück bzw. nächster Sender
- **Musik:** Alben mit Cover aus der Musik auf dem Handy, „Alles zufällig“, „Neu einlesen“ nach dem Kopieren per USB
- **Radio:** voreingestellte Sender (Bayern 1/2/3, BR24, BR-Klassik, Antenne Bayern, Deutschlandfunk, Ö3, FM4) aus dem freien Verzeichnis radio-browser.info, Suche, eigene Liste (lange drücken = sortieren/entfernen); bei Verbindungsabbruch wird automatisch neu verbunden
- **Podcasts:** Suche, Abos, Folgen streamen oder herunterladen, Position wird gemerkt, Kapitel (aus dem Feed oder aus Zeitmarken in der Beschreibung)
- **Radio-Modus:** Bildschirm bleibt an und dunkelt nach 1 Minute ab, nach dem Einschalten des Handys geht's automatisch weiter
- **Plattenkiste:** unter „Platte“ – zufällig gemischte, vollständige Alben mit Cover (mind. 4 Titel, lückenlose Titelnummern) zum Durchblättern; Antippen legt auf
- **Fernbedienung im WLAN:** im Browser `http://<Adresse>:8686` öffnen (Adresse steht unter der Platte). Schnittstelle `/api/state`, `/api/cmd`, `/api/play`, `/api/radio`, `/api/albums`, `/api/podcasts` – auch für bTUNES gedacht
- **Musik übers WLAN aufs Handy:** in der Fernbedienung unter „Übertragen“ Album-Ordner wählen oder hineinziehen; landen in `Music/…`, schon vorhandene Dateien werden übersprungen. Alben lassen sich dort auch löschen – aber erst, wenn es **am Handy bestätigt** wird
- **Kamera:** eigener Reiter mit Vorschau (vorne/hinten, Bildqualität, Licht). Solange er offen ist, zeigt die Fernbedienung unter „Kamera“ das Live-Bild (`/api/camera.mjpg`, Einzelbild `/api/camera.jpg`)

Technik: natives Java ohne Web-Oberfläche, ExoPlayer 2.19 (letzte Reihe für Android 4.4), Conscrypt + mitgelieferte Stammzertifikate, damit heutige HTTPS-Seiten auf KitKat funktionieren.

**Installieren:** Unter *Releases* → `mini-latest` die Datei `bTUNES-Mini.apk` aufs Handy laden und öffnen (vorher in den Einstellungen unter *Sicherheit* „Unbekannte Quellen“ erlauben).

Gebaut wird über `.github/workflows/mini.yml` – nur wenn sich etwas in `mini/` ändert, unabhängig vom großen bTUNES.
