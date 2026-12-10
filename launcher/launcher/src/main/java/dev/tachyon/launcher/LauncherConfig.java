package dev.tachyon.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Properties;

/**
 * Einstellungen des Launchers: tachyon-launcher.properties (wird beim ersten Start mit Erklaerungen angelegt).
 * Jede Einstellung laesst sich per Umgebungsvariable ueberschreiben (praktisch fuer Hosting-Panels):
 * TACHYON_VERSION, TACHYON_SOFTWARE, TACHYON_RAM_MIN, TACHYON_RAM_MAX, TACHYON_JAVA, TACHYON_UPDATES,
 * TACHYON_ALL_CLIENTS, TACHYON_RESTART_ON_CRASH. Pterodactyl/Pelican: SERVER_MEMORY wird automatisch genutzt.
 */
final class LauncherConfig {

    static final Path FILE = Paths.get("tachyon-launcher.properties");

    String version = "latest";
    String software = "auto";
    String ramMin = "1G";
    String ramMax = "4G";
    int cpuMax;
    String java = "auto";
    boolean restartOnCrash = true;
    int maxCrashes = 3;
    int crashWindowMinutes = 10;
    int hangTimeoutSeconds = 90;
    boolean allClientVersions = true;
    String updates = "auto";
    boolean backupWorlds = true;
    boolean compressOnStop = true;
    String compressWorlds = "all";
    int keepBackups = 5;
    String patches = "https://raw.githubusercontent.com/Balanceakt/tachyon/main/patches/";
    String extraJvmArgs = "";

    static LauncherConfig load(boolean hosting) {
        LauncherConfig c = new LauncherConfig();
        boolean existed = Files.isRegularFile(FILE);
        Properties p = Props.load(FILE);
        c.version = p.getProperty("version", c.version).trim();
        c.software = p.getProperty("software", c.software).trim().toLowerCase(Locale.ROOT);
        c.ramMin = p.getProperty("ram.min", c.ramMin).trim();
        c.ramMax = p.getProperty("ram.max", c.ramMax).trim();
        c.cpuMax = intOf(p.getProperty("cpu.max"), 0);
        c.java = p.getProperty("java", c.java).trim();
        c.restartOnCrash = boolOf(p.getProperty("restart-on-crash"), true);
        c.maxCrashes = intOf(p.getProperty("max-crashes"), 3);
        c.crashWindowMinutes = intOf(p.getProperty("crash-window-minutes"), 10);
        c.hangTimeoutSeconds = intOf(p.getProperty("hang-timeout-seconds"), 90);
        c.allClientVersions = boolOf(p.getProperty("all-client-versions"), true);
        c.updates = p.getProperty("updates", c.updates).trim().toLowerCase(Locale.ROOT);
        c.backupWorlds = boolOf(p.getProperty("backup-worlds"), true);
        c.keepBackups = intOf(p.getProperty("keep-backups"), 5);
        c.compressOnStop = boolOf(p.getProperty("compress-on-stop"), true);
        c.compressWorlds = p.getProperty("compress-worlds", c.compressWorlds).trim();
        c.patches = p.getProperty("patches", c.patches).trim();
        c.extraJvmArgs = p.getProperty("extra-jvm-args", "").trim();
        if (!existed) {
            c.save();
        }
        // Umgebungsvariablen (Hosting-Panels) haben Vorrang
        c.version = env("TACHYON_VERSION", c.version);
        c.software = env("TACHYON_SOFTWARE", c.software).toLowerCase(Locale.ROOT);
        c.ramMin = env("TACHYON_RAM_MIN", c.ramMin);
        c.ramMax = env("TACHYON_RAM_MAX", c.ramMax);
        c.java = env("TACHYON_JAVA", c.java);
        c.updates = env("TACHYON_UPDATES", c.updates).toLowerCase(Locale.ROOT);
        c.allClientVersions = boolOf(env("TACHYON_ALL_CLIENTS", String.valueOf(c.allClientVersions)), true);
        c.restartOnCrash = boolOf(env("TACHYON_RESTART_ON_CRASH", String.valueOf(c.restartOnCrash)), true);
        c.compressOnStop = boolOf(env("TACHYON_COMPRESS", String.valueOf(c.compressOnStop)), true);
        String panelMemory = System.getenv("SERVER_MEMORY"); // Pterodactyl/Pelican: Container-Limit in MB
        if (hosting && panelMemory != null && System.getenv("TACHYON_RAM_MAX") == null) {
            try {
                long mb = Long.parseLong(panelMemory.trim());
                if (mb > 0) {
                    long heap = Math.max(256, (long) (mb * 0.85) - 64); // Rest fuer Metaspace, Threads, Netty
                    c.ramMax = heap + "M";
                    c.ramMin = heap + "M"; // Hoster: fester Heap = vorhersehbar
                }
            } catch (NumberFormatException ignored) {
                // Panel liefert Unsinn - eigene Werte behalten
            }
        }
        return c;
    }

    void save() {
        boolean en = Out.english;
        StringBuilder sb = new StringBuilder();
        sb.append(en ? "# Tachyon Launcher - settings (every value can be overridden by environment variables, see README)\n"
                : "# Tachyon Launcher - Einstellungen (jeder Wert laesst sich per Umgebungsvariable ueberschreiben, siehe README)\n\n");
        sb.append(en ? "# Minecraft version: latest = always the newest (with Tachyon: newest version that has Tachyon patches),\n# or e.g. 1.8.8, 1.12.2, 1.16.5, 1.20.4, 1.21.11, 26.3\n"
                : "# Minecraft-Version: latest = immer die neueste (bei Tachyon: die neueste mit Tachyon-Patches),\n# oder z.B. 1.8.8, 1.12.2, 1.16.5, 1.20.4, 1.21.11, 26.3\n");
        sb.append("version=").append(version).append("\n\n");
        sb.append(en ? "# Software: auto (Tachyon where available, otherwise Paper) | tachyon | spigot | paper\n"
                : "# Software: auto (Tachyon wo moeglich, sonst Paper) | tachyon | spigot | paper\n");
        sb.append("software=").append(software).append("\n\n");
        sb.append(en ? "# RAM (e.g. 1G, 4096M). In hosting panels the panel limit (SERVER_MEMORY) is used automatically.\n"
                : "# RAM (z.B. 1G, 4096M). In Hosting-Panels wird automatisch das Panel-Limit (SERVER_MEMORY) genutzt.\n");
        sb.append("ram.min=").append(ramMin).append("\nram.max=").append(ramMax).append("\n");
        sb.append(en ? "# max. CPU cores (0 = all)\n" : "# max. CPU-Kerne (0 = alle)\n");
        sb.append("cpu.max=").append(cpuMax).append("\n\n");
        sb.append(en ? "# Java: auto = find or download the right Java for the version, or a path to a Java installation\n"
                : "# Java: auto = passendes Java zur Version suchen oder herunterladen, oder Pfad zu einer Java-Installation\n");
        sb.append("java=").append(java).append("\n\n");
        sb.append(en ? "# Crash/hang detection: restart automatically (stop after max-crashes within crash-window-minutes)\n"
                : "# Absturz-/Haenger-Erkennung: automatisch neu starten (Abbruch nach max-crashes innerhalb crash-window-minutes)\n");
        sb.append("restart-on-crash=").append(restartOnCrash).append("\nmax-crashes=").append(maxCrashes)
                .append("\ncrash-window-minutes=").append(crashWindowMinutes).append("\nhang-timeout-seconds=").append(hangTimeoutSeconds).append("\n\n");
        sb.append(en ? "# Players of ALL versions (1.8 to newest) may join: installs and updates ViaVersion/ViaBackwards/ViaRewind\n"
                : "# Spieler ALLER Versionen (1.8 bis neueste) duerfen joinen: installiert und aktualisiert ViaVersion/ViaBackwards/ViaRewind\n");
        sb.append("all-client-versions=").append(allClientVersions).append("\n\n");
        sb.append(en ? "# New versions: auto = build in the background, switch on next restart (with world backup) | notify | off\n"
                : "# Neue Versionen: auto = im Hintergrund bauen, beim naechsten Neustart umstellen (mit Welt-Backup) | notify = nur melden | off\n");
        sb.append("updates=").append(updates).append("\n");
        sb.append("backup-worlds=").append(backupWorlds).append("\nkeep-backups=").append(keepBackups).append("\n\n");
        sb.append(en ? "# Compact worlds losslessly when the server stops (removes gaps in region files, stronger compression).\n# Only changed files are processed. compress-worlds: all or a comma-separated list (world,world_nether)\n"
                : "# Welten beim Stoppen verlustfrei verdichten (Luecken in Region-Dateien entfernen, staerkere Kompression).\n# Nur geaenderte Dateien werden bearbeitet. compress-worlds: all oder Liste mit Komma (world,world_nether)\n");
        sb.append("compress-on-stop=").append(compressOnStop).append("\ncompress-worlds=").append(compressWorlds).append("\n\n");
        sb.append(en ? "# Source of the Tachyon patches\n" : "# Quelle der Tachyon-Patches\n");
        sb.append("patches=").append(patches).append("\n");
        sb.append(en ? "# Additional JVM arguments\n" : "# Zusaetzliche JVM-Argumente\n");
        sb.append("extra-jvm-args=").append(extraJvmArgs).append("\n");
        try {
            Files.write(FILE, sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Out.warn(FILE + ": " + e.getMessage());
        }
    }

    /** Setzt einen Wert direkt in der Datei (z.B. version nach "tachyon version set"). */
    static void setValue(String key, String value) {
        try {
            if (!Files.isRegularFile(FILE)) {
                return;
            }
            java.util.List<String> lines = Files.readAllLines(FILE, StandardCharsets.UTF_8);
            boolean found = false;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith(key + "=")) {
                    lines.set(i, key + "=" + value);
                    found = true;
                }
            }
            if (!found) {
                lines.add(key + "=" + value);
            }
            Files.write(FILE, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Out.warn(FILE + ": " + e.getMessage());
        }
    }

    private static String env(String name, String def) {
        String v = System.getenv(name);
        return v == null || v.trim().isEmpty() ? def : v.trim();
    }

    static int intOf(String s, int def) {
        try {
            return s == null ? def : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static boolean boolOf(String s, boolean def) {
        return s == null ? def : s.trim().equalsIgnoreCase("true") || s.trim().equals("1") || s.trim().equalsIgnoreCase("yes");
    }
}
