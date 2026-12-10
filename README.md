<p align="center">
  <img src="assets/banner.jpg" alt="Tachyon" width="100%">
</p>

<h1 align="center">⚡ Tachyon</h1>

<p align="center">
  <b>Minecraft-Server für 26.3 – ohne Lags, mit Turbo-Start und eingebautem World-Manager.</b><br>
  Ein Fork von Spigot, der die Stellen umbaut, an denen der Server dich warten lässt.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-26.3-7ee0c3?style=for-the-badge">
  <img src="https://img.shields.io/badge/Java-25%2B-c9a7ff?style=for-the-badge">
  <img src="https://img.shields.io/badge/Basis-Spigot-8a8fa3?style=for-the-badge">
  <img src="https://img.shields.io/badge/Plugins-kompatibel-7ee0c3?style=for-the-badge">
</p>

---

## Warum Tachyon?

Du kennst das: Jemand erstellt eine neue Welt und **der komplette Server friert ein**. Alle Spieler stehen still, Chat hängt, Mobs bleiben stehen. Oder du startest neu und wartest, während in der Konsole hunderte Zeilen durchrattern.

Tachyon räumt damit auf – gemessen, nicht geschätzt:

<p align="center">
  <img src="assets/benchmark.png" alt="Benchmark Tachyon vs Spigot" width="100%">
</p>

| | Spigot 26.3 | **Tachyon** | |
|---|---:|---:|---|
| Server-Hänger beim Erstellen einer Welt | 545 ms | **52 ms** | **10× weniger** |
| Neustart bis „Done“ | 7,5 s | **2,4 s** | **3× schneller** |
| Erster Start bis „Done“ | 10,4 s | **6,5 s** | **1,6× schneller** |
| TPS während eine Welt erstellt wird | 20 | **20** | Server läuft einfach weiter |

> Die Zahlen kommen aus [`benchmark/benchmark.py`](benchmark/benchmark.py) – lass es auf deinem Rechner laufen und überzeug dich selbst.

### 📊 Wenig Leistung, viel Leistung – alle Statistiken

Wie gut kommt Tachyon mit **1, 2 oder 3 CPU-Kernen**, einer **schwachen CPU** und **96 MB bis 8 GB RAM** klar – im direkten Vergleich mit Spigot?

<p align="center"><img src="assets/stats/lowres-welt-erstellen.png" width="100%"></p>

| | Spigot | Tachyon |
|---|---:|---:|
| Welt erstellen auf **1 schwachen Kern** (kalt) | 12,5 – 14,8 s Hänger | **0,6 – 1,1 s** |
| Welt erstellen auf **1 Kern** (kalt / warm) | 6,4 – 8,7 s / 2,4 s | **0,16 – 0,27 s / 0,32 s** |
| Welt erstellen mit **dem ganzen PC** (kalt / warm) | 1,3 s / 0,31 s | **0,15 s / 0,06 s** |
| Chunks generieren | gleich schnell | gleich schnell |
| Kleinster lauffähiger RAM | 192 – 256 MB | 192 – 256 MB |

➡️ **[Alle Statistiken, Grafiken und Messbedingungen in STATS.md](STATS.md)**

---

## 🏢 Für Hoster und kleine Server: der Tachyon-Launcher

Ein Befehl, und der Rest passiert von selbst: **`java -jar tachyon.jar`** (oder `Start-Tachyon.bat` / `start-tachyon.sh`).

| | |
|---|---|
| 🎚️ **Jede Version ab 1.8** | 1.8.8, 1.12.2, 1.16.5, 1.20.4, 1.21.11, 26.x … – als **Tachyon** (wo es Patches gibt), **Paper** (offizieller Download) oder **Spigot** (BuildTools) |
| 🔁 **Version in der Konsole umstellen** | `/launcher set 1.20.4` · `/launcher update` · `/launcher versions` – Welten werden vorher gesichert, Downgrades müssen bestätigt werden |
| ☕ **Passendes Java automatisch** | 1.8 braucht Java 8, 26.x Java 25 – der Launcher findet es oder lädt Eclipse Temurin selbst herunter |
| 🛡️ **Absturz- und Hänger-Erkennung** | stürzt der Server ab oder hängt (kein Herzschlag mehr), startet er automatisch neu – mit Schutz vor Absturz-Schleifen. Pregen und Welten machen dort weiter, wo sie aufgehört haben |
| 👥 **Spieler aller Versionen** | ViaVersion, ViaBackwards und ViaRewind werden passend zur Serverversion installiert und aktuell gehalten |
| 🗜️ **Welten verdichten** | beim Stoppen oder per `/launcher compress [welt …]` – verlustfrei, die Welt bleibt ganz normal ladbar |
| 🐳 **Hosting-fertig** | erkennt Pterodactyl/Pelican/Docker, nutzt das RAM-Limit des Panels, farbige Panel-Konsole, Schlafmodus aus. [Egg](hosting/egg-tachyon.json) und [Dockerfile](Dockerfile) liegen bei |
| ⬆️ **Updates im Hintergrund** | neue Builds werden vorbereitet, während der Server läuft, und sind ab dem nächsten Neustart aktiv |

Der Launcher enthält **keinen Mojang-Code** – Java und die Server-Jar werden auf dem Server selbst geladen bzw. gebaut. Deshalb darf er als fertige Datei im [Release „launcher“](https://github.com/Balanceakt/tachyon/releases/tag/launcher) liegen.

<details>
<summary><b>Befehle und Einstellungen des Launchers</b></summary>

**Im Spiel / in der Server-Konsole** (Recht `tachyon.launcher`, Standard: OP)

| Befehl | |
|---|---|
| `/launcher status` | Version, Java, Abstürze, verfügbare Updates |
| `/launcher versions [1.20]` | alle Versionen, ★ = Tachyon |
| `/launcher set <version\|latest> [tachyon\|paper\|spigot] [confirm] [now]` | umstellen – beim nächsten Neustart oder mit `now` sofort |
| `/launcher update [now]` | auf die neueste Version |
| `/launcher restart` | sauber neu starten (auch `/restart` funktioniert jetzt wirklich) |
| `/launcher compress [all\|welt …] [now]` | Welten verdichten (beim nächsten Stopp oder sofort) |
| `/launcher cancel` | geplante Änderung verwerfen |

**Auf der Kommandozeile:** `java -jar tachyon.jar versions` · `set <version> [software] [--confirm-downgrade]` · `build <version>` · `compress [welt …]` · `status`

**`tachyon-launcher.properties`** (wird beim ersten Start mit Erklärungen angelegt) – jede Einstellung auch als Umgebungsvariable:

| Einstellung | Umgebungsvariable | Standard |
|---|---|---|
| `version` | `TACHYON_VERSION` | `latest` |
| `software` (`auto`/`tachyon`/`paper`/`spigot`) | `TACHYON_SOFTWARE` | `auto` |
| `ram.min` / `ram.max` | `TACHYON_RAM_MIN` / `TACHYON_RAM_MAX` (Panel: `SERVER_MEMORY`) | `1G` / `4G` |
| `java` (`auto` oder Pfad) | `TACHYON_JAVA` | `auto` |
| `restart-on-crash`, `max-crashes`, `crash-window-minutes`, `hang-timeout-seconds` | `TACHYON_RESTART_ON_CRASH` | `true`, 3, 10, 90 |
| `all-client-versions` | `TACHYON_ALL_CLIENTS` | `true` |
| `updates` (`auto`/`notify`/`off`) | `TACHYON_UPDATES` | `auto` |
| `backup-worlds`, `keep-backups` | | `true`, 5 |
| `compress-on-stop`, `compress-worlds` | `TACHYON_COMPRESS` | `true`, `all` |

EULA ohne Rückfrage (Docker/Panel): `EULA=true`. Hosting-Modus erzwingen: `TACHYON_HOSTING=true`.
</details>

**Ehrlich zum Verdichten:** Gemessen an 868 MB echter Welten (93 053 Chunks) bringt verlustfreies Verdichten rund **3–4 %** in unter einer Sekunde – jeder Chunk bleibt Byte für Byte gleich. Mehr geht verlustfrei nicht: Das Region-Format polstert jeden Chunk auf 4 KB auf, und das muss so bleiben, damit Minecraft die Datei lesen kann.

---

## Was Tachyon besser macht

### 🌍 Welten erstellen ohne Freeze
Spigot sucht beim Erstellen einer Welt den Spawnpunkt, indem es **bis zu 121 Chunks direkt auf dem Haupt-Thread generiert**. Solange das läuft, tickt der Server nicht – für alle Spieler.

Tachyon legt die Welt sofort an und sucht den Spawn **im Hintergrund** über Chunk-Tickets. Die eigentliche Generierung läuft auf den Worldgen-Threads, der Server tickt währenddessen ganz normal mit 20 TPS weiter. Sobald der Spawnbereich fertig ist, gilt die Welt als bereit.

### 🧭 World-Manager eingebaut – ohne Plugin
Kein Multiverse nötig. Alles direkt im Server:

| Befehl | Was passiert |
|---|---|
| `/wm create <name> [normal\|flat\|amplified\|large_biomes\|void\|nether\|end] [seed]` | Neue Welt erstellen – ohne Lag |
| `/wm load <name>` | Vorhandenen Weltordner laden |
| `/wm unload <name> [nosave]` | Welt entladen (Spieler werden sicher rausgebracht) |
| `/wm delete <name> confirm` | Welt löschen – die Dateiarbeit läuft im Hintergrund |
| `/wm clone <quelle> <ziel>` | Welt kopieren, perfekt für Minigame-Vorlagen |
| `/wm tp <name> [spieler]` | Teleport – lädt die Welt bei Bedarf und wartet, bis sie bereit ist |
| `/wm pregen <welt> <radius>` | Welt im Hintergrund **vorgenerieren** |
| `/wm list` · `/wm info <name>` · `/wm setspawn` · `/wm autoload <name> <true\|false>` | Übersicht und Verwaltung |

Geladene Welten merkt sich Tachyon in `tachyon.yml` und lädt sie nach einem Neustart automatisch – gestaffelt, nicht alle auf einmal. Jeder Ladevorgang zeigt einen **Live-Ladebalken** unten in der Konsole.

### 🔐 Rechte für jeden Befehl
Nicht jeder soll Welten erstellen oder löschen dürfen. Jeder `/wm`-Befehl hat einen eigenen Permission-Knoten – standardmäßig **nur für OPs**. Mit jedem Permission-Plugin (z. B. LuckPerms) verteilst du sie gezielt:

| Permission | Erlaubt |
|---|---|
| `tachyon.wm.*` | alles |
| `tachyon.wm.create` · `load` · `unload` · `delete` · `clone` | Welten verwalten |
| `tachyon.wm.tp` · `tachyon.wm.tp.others` | Teleport (selbst / andere Spieler) |
| `tachyon.wm.list` · `info` · `setspawn` · `autoload` · `pregen` · `reload` | Übersicht und Werkzeuge |

Wer einen Befehl nicht darf, sieht ihn auch nicht in Hilfe und Tab-Vervollständigung.

### 🧩 API für Plugins
Plugins können den World-Manager direkt nutzen – alles ohne Server-Hänger, mit `CompletableFuture`:

```java
if (TachyonAPI.isAvailable()) {
    TachyonAPI.worlds()
        .createWorld(WorldOptions.builder("arena").type(WorldOptions.Type.VOID).build())
        .thenAccept(world -> player.teleport(world.getSpawnLocation()));
}
```

Dazu: `loadWorld`, `unloadWorld`, `deleteWorld`, `cloneWorld`, `whenReady`, `teleportWhenReady`, `startPregen`, `getManagedWorlds` und das Event **`TachyonWorldReadyEvent`**, sobald eine Welt bereit ist. Zum Kompilieren gegen die API: `build-tachyon` ausführen – es installiert die API (`org.spigotmc:spigot-api:26.3-R0.1-SNAPSHOT` mit Tachyon-Erweiterungen) in dein lokales Maven-Repository.

### 🗺️ Pregenerator, der sich selbst bremst
`/wm pregen world 5000` generiert die Welt im Voraus, damit beim Erkunden nichts mehr ruckelt.
- **Spieler gehen vor:** dauert ein Tick länger als 50 ms, wartet der Pregenerator kurz. Ist niemand online, läuft er mit voller Kraft – auch die Server-Pause und der Schlafmodus warten, bis er fertig ist.
- **Live-Ansicht in der Konsole:** Mini-Karte der Spirale, Fortschritt, Chunks/s, Restzeit – aktualisiert sich laufend.
- **Übersteht Abstürze:** der Stand wird alle 5 s gesichert. Nach einem Neustart oder Absturz geht es genau dort weiter.

### ⚡ Schneller Join
Vanilla lädt beim Join erst **7×7 = 49 Chunks**, bevor der Spieler die Welt betritt. Tachyon wartet nur auf **den Chunk, auf dem er steht** – der Rest kommt wie gewohnt über die Sichtweite nach (`world-manager.join-preload-radius`, Vanilla-Wert: 3).

### 🌙 Lazy-Welten
Nether, End und `/wm`-Welten werden erst geladen, wenn sie jemand braucht (Portal, Join, Respawn, `/wm tp`), und **wenige Sekunden nachdem der letzte Spieler sie verlässt** wieder entladen. Die Hauptwelt bleibt immer geladen.

### 🚀 Turbo-Start mit Java-AOT-Cache
`Start-Tachyon.bat` / `start-tachyon.sh` nutzen den **AOT-Cache von Java 25+** (Project Leyden): Java lädt alle Server-Klassen fertig gelinkt aus dem Cache – **bereit in ~2,8 s statt ~7 s**.

Nach einem Update wartest du **nicht** auf ein Training: Tachyon startet sofort ohne Cache (~7 s) und baut den Cache danach **im Hintergrund** – mit niedriger Priorität, in einer eigenen Mini-Welt (`tachyon-libs/aot-training`), ohne deine Welten, Logs oder Einstellungen anzufassen. Die Konsole meldet, wann er fertig ist; ab dem nächsten Start bist du wieder bei ~3 s.

Damit das überhaupt geht, startet Tachyon den Server direkt über den Classpath statt über den Spigot-Bootstrap-Classloader – den kann Javas Cache nämlich nicht cachen.

### ⏱️ Kein Warten beim Hochfahren
- **Schnellstart:** Der Server wartet beim Start nicht mehr auf die synchrone Spawnsuche, sondern erledigt sie in den ersten Sekunden nach „Done“ im Hintergrund.
- **Kein Hashen bei jedem Start:** Spigot prüft bei jedem Start sämtliche Bibliotheken per SHA-256. Tachyon merkt sich Größe und Datum und prüft nur, was sich geändert hat.
- **Paralleler Crash-Report-Preload:** Minecraft baut beim Start einen Vorrats-Absturzbericht inklusive langsamer Hardware-Abfrage. Läuft bei Tachyon parallel zum restlichen Start.
- **Kein 20-Sekunden-Zwangswarten:** Spigot wartet bei Builds, die älter als 4 Wochen sind, bei jedem Start 20 Sekunden. Tachyon gibt nur einen Hinweis aus.

### 🔌 Schnelleres Plugin-Laden
- Die `plugin.yml` aller Plugins wird **parallel** gelesen.
- Bibliotheken aus `libraries:` werden für **alle Plugins gleichzeitig** aufgelöst und heruntergeladen – statt Plugin für Plugin nacheinander.
- Reihenfolge, Abhängigkeiten und Fehlermeldungen bleiben exakt wie bei Spigot. Klappt das parallele Laden mal nicht, fällt Tachyon auf den normalen Weg zurück.

### 🖥️ Konsole, die Spaß macht
- Farbiges Banner und **ein einziger Ladebalken**, der sich live aktualisiert – statt hunderter Log-Zeilen.
- **Kein Spam:** Beim Start erscheinen nur Warnungen und Fehler. Die 30 Zeilen „World Settings“ pro Welt, „Saving chunks…“ und ähnliche Routine laufen nur noch ins Logfile.
- **Live-Balken im Betrieb:** Welt laden, Welt erstellen und `/wm pregen` zeigen einen Fortschrittsbalken unten in der Konsole – du kannst währenddessen weiter tippen. Am Ende bleibt genau eine Zeile: „✔ Welt 'arena' bereit“.
- Am Ende des Starts eine **Zusammenfassung**: Startzeit, Port, Slots, Whitelist, Welten, Plugins, RAM und ob es Probleme gab.
- Eingefärbte Logs: Joins grün, Leaves gelb, Befehle lila, Warnungen gelb, Fehler rot.
- Funktioniert im Windows Terminal und im klassischen Konsolenfenster. In Hosting-Panels automatisch schlichter Text. `-Dtachyon.verboseStartup=true` bringt das klassische Log zurück.

### 🌐 Deutsch oder Englisch
Beim ersten Start fragt Tachyon in der Konsole nach der Sprache. Alle Tachyon-Texte – Konsole, Ladebalken, Zusammenfassung, `/wm`, `/tps`, Startdatei – folgen dieser Wahl. Ändern: `language: de` oder `language: en` in `tachyon.yml`.

### ✅ EULA direkt in der Konsole
Kein „eula.txt bearbeiten und neu starten“ mehr: Tachyon fragt beim ersten Start „EULA akzeptieren? (ja/nein)“ und **startet direkt weiter**.

### 📊 `/tps` und Befehle im Look großer Server
`/tps` zeigt TPS (1/5/15 min), MSPT inklusive Spitzenwert, RAM, **CPU-Last von Server und System, aktive Worker-Threads** und wie Tachyon die Ressourcen **dynamisch** steuert (RAM-Bereich, gerade reserviert, Rückgabe im Leerlauf, Lastregelung, ausgelagerte Welten) – mit Farbverlauf-Präfix, Balken und Ampelfarben. Alle Tachyon-Meldungen nutzen denselben Stil.

### 🧠 Dynamische Leistung
In `Start-Tachyon.bat` legst du einen **Bereich** fest – `RAM_MIN`, `RAM_MAX` und optional `CPU_MAX`. Der Server startet klein, holt sich Speicher, wenn er ihn braucht, und **gibt ihn im Leerlauf wieder ans System zurück** (periodische, nebenläufige G1-Läufe – ohne Pausen im Spiel). Ohne Spieler pausiert Minecraft außerdem das Ticken (`pause-when-empty-seconds`).

### 😴 Schlafmodus: leerer Server = 0 MB RAM
Ist niemand online, gibt Tachyon in zwei Stufen RAM frei – und sagt es dir jeweils in der Konsole (`⇄ RAM …`):

1. **Nach 1 Minute ohne Spieler:** einmal gründlich aufräumen und den freien Speicher ans Betriebssystem zurückgeben (bis zur Untergrenze `RAM_MIN`). Ohne Spieler merkt niemand die kurze Pause.
2. **Nach 15 Minuten ohne Spieler:** Der Server **legt sich schlafen**. Er speichert alle Welten und beendet Java komplett – der gesamte Server-RAM ist frei, die Welten liegen nur noch auf der SSD/HDD. Ein winziger Wächter (~30–40 MB) hält den Port offen und zeigt in der Serverliste *„Server schläft · joinen zum Aufwecken“* mit deinem Icon.
3. **Jemand joint:** Der Spieler bekommt *„Tachyon wacht gerade auf – verbinde dich in ein paar Sekunden erneut“*, und Tachyon ist dank AOT-Cache **in ~3 s wieder bereit** (gemessen: 2,9 s vom Join bis „bereit“).

In der Wächter-Konsole: `wake` weckt sofort, `stop` beendet ganz. `/tps` zeigt, wann der Server einschläft.

**Für eigene Maschinen** heißt das: Ein leerer Server kostet praktisch keinen RAM mehr. (In Hosting-Panels ist der Schlafmodus standardmäßig aus, weil dort das Panel Start und Stopp steuert.) Auf einer Maschine passen so deutlich mehr Server, weil nur die gerade aktiven Speicher belegen.

> Der Schlafmodus funktioniert nur mit `Start-Tachyon.bat` / `start-tachyon.sh` (die starten den Wächter und wecken den Server). Wird Tachyon anders gestartet, bleibt er wach – nur die RAM-Rückgabe läuft. Brauchst du Plugins, die auch ohne Spieler laufen müssen (z. B. Discord-Bots), schalte ihn mit `sleep-mode.enabled: false` aus.

### 💤 Leere Welten wandern auf die SSD
Welten des World-Managers, in denen seit 10 Minuten niemand war, werden gespeichert und aus dem RAM genommen – auch wenn der Server ohne Spieler pausiert. Sobald jemand hin will (`/wm tp`, `/wm load` oder die Plugin-API), lädt Tachyon sie **ohne Server-Hänger** wieder (im Test: bereit nach 0,3 s). Standard- und Plugin-Welten bleiben unberührt. Einstellbar mit `world-manager.unload-idle-minutes` (0 = aus).

> Warum nicht einfach Arbeitsspeicher auf die SSD auslagern wie manche KI-Modelle? Weil ein Server alle 50 ms einen Tick fertig haben muss und kreuz und quer auf den Speicher zugreift – Auslagern (Swap) würde aus GC-Pausen von Millisekunden Sekunden machen. Ganze ungenutzte Welten auszulagern spart RAM ohne dieses Risiko.

### ⚖️ Lastregelung gegen Lags
Steigt die Tick-Zeit Richtung 50 ms (= Lag), verkleinert Tachyon automatisch und schrittweise die **Simulationsdistanz** – also den Bereich um Spieler, in dem Mobs, Redstone und Pflanzen berechnet werden. Die Sichtweite bleibt gleich. Ist wieder Luft, geht es schrittweise zurück auf deinen Wert. `/tps` zeigt den aktuellen Stand. Einstellbar unter `performance` in `tachyon.yml` (Untergrenze und Schwellen).

### 📦 Weniger Item- und XP-Entities
Drops werden in einem größeren Radius zusammengefasst (Items 3,5 statt 2,5 Blöcke, XP 4,0 statt 3,0). Gerade bei Farmen heißt das deutlich weniger Entities pro Tick.

### 🛠️ Fixes und Aufräumarbeiten
- **Bugfix:** Spigot wirft beim Stoppen `AsyncStructureSpawnEvent cannot be triggered asynchronously from primary server thread`, wenn gerade noch Chunks generiert werden – das Herunterfahren schlägt dann fehl. Behoben.
- **Whitelist standardmäßig aus:** Minecraft 26.x schaltet sie bei neuen Servern ein – dann kommt erstmal niemand rein.
- **Sinnvolle Standards:** 100 Slots, MOTD „Powered by Tachyon“, eigenes Server-Icon.
- **MCStats raus:** Das uralte Statistik-System von 2013 meldet sich nicht mehr im Hintergrund.
- **Startdateien ohne veraltete JVM-Flags:** `ParallelRefProcEnabled` (in Java 26 abgekündigt) entfernt, dafür **Compact Object Headers** aus Java 25 für weniger RAM pro Objekt.

---

## Ehrlich gesagt: was *nicht* schneller wurde

Tachyon soll nicht mehr versprechen, als es hält:

- **Tick-Zeit (MSPT), TPS und RAM im normalen Betrieb** sind praktisch gleich wie bei Spigot. Der Main-Thread macht dieselbe Arbeit – Tachyon nimmt ihm nur die blockierenden Brocken ab.
- **Event-System:** Ein Umbau ohne Reflection brachte auf Java 26 nichts Messbares und wurde deshalb wieder entfernt.
- **„Welt bereit“** dauert bei Tachyon etwas länger (1,5–2 s statt 0,5 s), weil der Spawnbereich vorgeladen wird – dafür läuft der Server währenddessen ohne Hänger weiter.

---

## Installation

### Schnellstart (empfohlen)
1. [`Start-Tachyon.bat`](Start-Tachyon.bat) (Windows) oder [`start-tachyon.sh`](start-tachyon.sh) (Linux/macOS) in einen leeren Ordner legen.
2. Starten. Das Skript lädt den Launcher (`tachyon.jar`), der Launcher lädt Java und baut Tachyon – beim ersten Mal 5–15 Minuten, danach startet er in Sekunden.
3. Version wählen (optional): in `tachyon-launcher.properties` oder später im Spiel mit `/launcher set <version>`.

**Pterodactyl/Pelican:** [`hosting/egg-tachyon.json`](hosting/egg-tachyon.json) importieren. **Docker:** `docker build -t tachyon . && docker run -it -p 25565:25565 -v ./data:/data -e EULA=true tachyon`

### Manuell bauen

> **Warum gibt es keine fertige Server-Jar zum Download?**
> Die Server-Jar enthält den Minecraft-Server-Code von Mojang, und den darf niemand weiterverbreiten. Genau deshalb gibt es bei Spigot BuildTools. Tachyon macht es genauso: Der Launcher (oder `build-tachyon`) baut die Jar auf deinem Rechner – das Ergebnis ist identisch.

### Voraussetzungen
- **Java 25 oder neuer** (z. B. [Adoptium](https://adoptium.net))
- **Git** ([git-scm.com](https://git-scm.com))
- ca. 5–10 Minuten und Internet

### Bauen
```bash
git clone https://github.com/Balanceakt/tachyon.git
cd tachyon
```
- **Windows:** `build-tachyon.bat` doppelklicken
- **Linux/macOS:** `./build-tachyon.sh`

Das Skript lädt BuildTools, baut Spigot 26.3 (Build 4664), spielt die Tachyon-Patches ein und legt `tachyon-26.3.jar` daneben.

### Starten
1. `tachyon-26.3.jar` und `Start-Tachyon.bat` (bzw. `start-tachyon.sh`) in deinen Server-Ordner legen – der Launcher übernimmt die vorhandene Jar, statt neu zu bauen.
2. Starten. Tachyon fragt nach der Sprache und nach der Minecraft-EULA – einfach in der Konsole antworten, der Server startet direkt weiter.
3. Ab dem zweiten Start trainiert Tachyon einmalig den Start-Cache – danach geht's in Sekunden.

Leistung einstellen: `ram.min`, `ram.max` und `cpu.max` in `tachyon-launcher.properties`.

**Plugins:** Tachyon ist ein Spigot-Fork – Bukkit- und Spigot-Plugins laufen wie gewohnt.

---

## Konfiguration (`tachyon.yml`)

```yaml
language: de                                # de oder en
startup:
  fast-start: true                          # nicht auf die Spawnsuche warten
world-manager:
  fast-world-creation-for-plugins: false    # true = auch Plugin-Welten (z.B. Multiverse) ohne Hänger
  spawn-preload-radius: 2                   # Chunks um den Spawn, die vor "bereit" geladen werden
  join-preload-radius: 0                    # Chunks, die beim Join geladen sein müssen (0 = nur der eigene, Vanilla 3 = 49)
  autoload-interval-ticks: 20               # Abstand beim automatischen Laden nach dem Start
  pregen-parallel-chunks: 40                # gleichzeitige Chunks bei /wm pregen
  unload-idle-minutes: 10                   # leere Welten nach X Minuten auf die SSD auslagern (0 = aus)
performance:
  dynamic-simulation-distance: true         # unter Last Simulationsdistanz senken, danach wieder anheben
  min-simulation-distance: 4                # nie weiter runter als das
  mspt-high: 40.0                           # ab so vielen ms pro Tick wird gedrosselt
  mspt-low: 25.0                            # darunter geht es wieder hoch
  release-ram-when-empty: true              # nach 1 min ohne Spieler RAM ans System zurückgeben
lazy-worlds:
  enabled: true                             # Nether/End erst laden, wenn jemand sie benutzt
  world-manager-worlds: true                # auch /wm-Welten erst bei Bedarf laden
  unload-after-seconds: 5                   # leere Welten (nie die Hauptwelt) nach X s entladen (-1 = nie)
console:
  live-panel: true                          # Live-Panel unten in der Konsole
sleep-mode:
  enabled: true                             # Server ohne Spieler schlafen legen (nur mit Launcher; bei Hostern aus)
  after-minutes: 15                         # nach so vielen Minuten ohne Spieler
```

---

## Benchmark selbst ausführen

```bash
cd benchmark
python benchmark.py --original pfad/zu/spigot-26.3.jar --tachyon pfad/zu/tachyon-26.3.jar
```

Startet beide Server nacheinander in eigenen Testordnern (gleicher Seed, gleiche Einstellungen) und misst Startzeiten, Hänger beim Welterstellen, Tick-Zeiten, Events und RAM. Am Ende gibt es eine Tabelle und einen Bericht in `benchmark/ergebnisse/`.

---

## Aufbau des Repos

| Pfad | Inhalt |
|---|---|
| `patches/tachyon-server.patch` | Alle Änderungen am Server (World-Manager, Rechte, Sprachen, Konsole, Start, Fixes) |
| `patches/tachyon-api.patch` | Tachyon-API für Plugins, paralleles Plugin-Laden, Event-Fix |
| `patches/index.properties` | Welche Minecraft-Versionen Tachyon-Patches haben (liest der Launcher) |
| `launcher/` | Tachyon-Launcher (`tachyon.jar`, Java 8+) und Begleit-Plugin für `/launcher` |
| `hosting/egg-tachyon.json`, `Dockerfile` | Pterodactyl/Pelican-Egg und Docker-Image |
| `build-tachyon.bat` / `.sh` | Baut die Jar lokal |
| `Start-Tachyon.bat` / `start-tachyon.sh` | Startdateien: laden Java und Launcher bei Bedarf und starten ihn |
| `benchmark/` | Vergleichs-Benchmark inkl. Mess-Plugin |

---

## Lizenz & Hinweise

Die Patches bauen auf [Spigot](https://www.spigotmc.org) / CraftBukkit / Bukkit auf und stehen wie diese unter der **GPL-3.0** (siehe [LICENSE](LICENSE)).
Tachyon ist kein offizielles Produkt von Mojang, Microsoft oder SpigotMC und steht mit ihnen in keiner Verbindung. Minecraft ist eine Marke von Mojang AB.
