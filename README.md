# bTUNES

Einfacher Musik-Player für Android, der die Musik auf dem Handy abspielt – mit einem Plattenspieler als Startansicht: Das Albumcover liegt als Etikett auf der Schallplatte, die sich beim Abspielen dreht.

- Bibliothek nach Alben (mit Cover), Interpreten, Ordnern oder Titeln
- Suche, Zufall, Wiederholen, eigene Playlists
- Spielt im Hintergrund weiter, Steuerung in Benachrichtigung und Sperrbildschirm
- Reiter **TV**: Live-Fernsehen – alle Öffentlich-Rechtlichen (Senderliste aus ÖR Live) und weitere frei verfügbare Sender (aus dem offenen Verzeichnis iptv-org, z. B. n-tv, WELT, Regionalsender)
  - Wischen ↑/↓ auf dem Bild schaltet um, → zurück zum letzten Sender, Doppeltipp = Vollbild (am Handy auch: quer halten)
  - Am PC: Pfeiltasten ↑↓, Zifferntasten für den Senderplatz, `F` Vollbild, Leertaste Pause
  - ♥ markiert Lieblingssender („Meine“), am Griff ≡ lässt sich ihre Reihenfolge ziehen; Untertitel sind aus; Musik und TV halten sich gegenseitig an
  - Umschalter **Programm**: laufende und nächste Sendung mit Fortschrittsbalken, aufklappbar mit den weiteren Sendungen – direkt von ARD, ZDF und Bundestag (private Sender liefern kein Programm)
- Podcasts mit **Kapiteln**: Kapitelliste in der Folge und im Player, antippen springt direkt hin, ‹ › springt zum vorigen/nächsten Kapitel (Kapitel aus dem Feed, aus Zeitmarken in der Beschreibung oder aus der MP3-Datei)
- Reiter **Zeitung**: PDF-Ausgaben (z. B. DIE ZEIT) aus lokalen Ordnern – die App sucht auf Wunsch selbst nach Ordnern mit PDFs
  - Seitenansicht: Doppeltipp zoomt auf die Spalte, „Spalte ›“ springt weiter; Zoom mit zwei Fingern (PC: Strg + Mausrad)
  - Lesemodus: Artikel als Fließtext mit großer Schrift, hell/dunkel, Inhaltsverzeichnis mit Suche
  - Am Handy braucht die App dafür einmalig den Zugriff „Alle Dateien verwalten“

**Installieren:** Unter *Releases* → `apk-latest` die Datei `bTUNES.apk` aufs Handy laden und öffnen.

Die App wird bei jeder Änderung automatisch über GitHub Actions gebaut (`.github/workflows/android.yml`).
`index.html` lässt sich auch im Browser öffnen – dann läuft ein Vorführmodus mit Beispielalben.

## Linux-Version

Unter *Releases* → `linux-latest`: `bTUNES-….AppImage` (ausführbar machen und starten) oder `bTUNES-….rpm` für Fedora (`sudo dnf install ./bTUNES-*.rpm`).
Die Musikordner wählst du in der Bibliothek über das Ordner-Symbol.
