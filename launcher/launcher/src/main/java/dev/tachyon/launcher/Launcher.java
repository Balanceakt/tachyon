package dev.tachyon.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Tachyon Launcher (tachyon.jar) - startet jede Minecraft-Version ab 1.8 als Tachyon, Paper oder Spigot,
 * holt das passende Java, baut/laedt die Server-Jar, passt auf Abstuerze auf und verdichtet die Welten.
 *
 * <pre>
 *   java -jar tachyon.jar                      Server starten (mit Aufpasser)
 *   java -jar tachyon.jar versions             alle Versionen anzeigen
 *   java -jar tachyon.jar set 1.20.4 [paper]   Version/Software umstellen
 *   java -jar tachyon.jar build 1.21.11        nur bauen/laden
 *   java -jar tachyon.jar compress [welt ...]  Welten verlustfrei verdichten
 *   java -jar tachyon.jar status               Status anzeigen
 * </pre>
 */
public final class Launcher {

    static final String VERSION = readVersion();
    static final Path SERVER_DIR = Paths.get("").toAbsolutePath();
    static final Path HOME = SERVER_DIR.resolve("tachyon-launcher");
    static final Path JAR_DIR = jarDir();
    static final boolean HOSTING = detectHosting();

    private static final Path STATE = HOME.resolve("state.properties");
    private static Properties state;

    private Launcher() {
    }

    public static void main(String[] args) {
        Out.init(HOSTING);
        try {
            Files.createDirectories(HOME);
        } catch (IOException e) {
            Out.error(HOME + ": " + e.getMessage());
            System.exit(1);
        }
        List<String> a = new ArrayList<String>(Arrays.asList(args));
        boolean confirm = a.remove("--confirm-downgrade");
        String cmd = a.isEmpty() ? "run" : a.remove(0).toLowerCase(java.util.Locale.ROOT);
        LauncherConfig cfg = LauncherConfig.load(HOSTING);
        int rc = 0;
        try {
            switch (cmd) {
                case "run":
                case "start":
                    rc = new Supervisor(cfg, confirm).run();
                    break;
                case "versions":
                case "list":
                    printVersions(Versions.load(cfg, a.contains("--refresh")), cfg);
                    break;
                case "set":
                    rc = set(cfg, a, confirm);
                    break;
                case "build":
                    rc = build(cfg, a);
                    break;
                case "compress":
                    rc = compress(a);
                    break;
                case "status":
                    status();
                    break;
                default:
                    help();
            }
        } catch (IOException e) {
            Out.error(e.getMessage());
            rc = 1;
        }
        System.exit(rc);
    }

    private static int set(LauncherConfig cfg, List<String> a, boolean confirm) throws IOException {
        if (a.isEmpty()) {
            help();
            return 1;
        }
        String version = a.get(0);
        String software = a.size() > 1 ? a.get(1).toLowerCase(java.util.Locale.ROOT) : cfg.software;
        if (!Arrays.asList("auto", "tachyon", "paper", "spigot").contains(software)) {
            Out.error(Out.t("Software muss auto, tachyon, paper oder spigot sein", "Software must be auto, tachyon, paper or spigot"));
            return 1;
        }
        cfg.version = version;
        cfg.software = software;
        Supervisor.Target t = Supervisor.resolve(cfg, Versions.load(cfg, false));
        LauncherConfig.setValue("version", version);
        LauncherConfig.setValue("software", software);
        if (confirm) {
            Properties req = Props.load(Supervisor.REQUEST);
            req.setProperty("confirm-downgrade", "true");
            Props.save(Supervisor.REQUEST, req, null);
        }
        Out.ok(Out.t("Eingestellt: ", "Set: ") + Supervisor.name(t.software) + " " + t.version
                + Out.t(" - wird beim naechsten Start aktiv", " - active on next start"));
        return 0;
    }

    private static int build(LauncherConfig cfg, List<String> a) throws IOException {
        if (!a.isEmpty()) {
            cfg.version = a.get(0);
        }
        if (a.size() > 1) {
            cfg.software = a.get(1);
        }
        Versions v = Versions.load(cfg, false);
        Supervisor.Target t = Supervisor.resolve(cfg, v);
        new Builder(cfg, v, false).build(t.software, t.version, Builder.jarPath(t.software, t.version));
        return 0;
    }

    private static int compress(List<String> worlds) {
        Path hb = SERVER_DIR.resolve("tachyon-libs").resolve("heartbeat");
        try {
            if (Files.isRegularFile(hb) && System.currentTimeMillis() - Files.getLastModifiedTime(hb).toMillis() < 15000
                    && !new String(Files.readAllBytes(hb), "UTF-8").trim().equals("stopping")) {
                Out.error(Out.t("Der Server laeuft - verdichten geht nur, wenn er gestoppt ist (oder im Spiel: /launcher compress)",
                        "The server is running - compacting only works while it is stopped (or in game: /launcher compress)"));
                return 1;
            }
        } catch (IOException ignored) {
            // weiter
        }
        StringBuilder which = new StringBuilder();
        for (String w : worlds) {
            which.append(which.length() == 0 ? "" : ",").append(w);
        }
        Supervisor.compress(which.length() == 0 ? "all" : which.toString());
        return 0;
    }

    private static void status() {
        Properties s = Props.load(Supervisor.STATUS);
        Properties st = state();
        Out.box("TACHYON LAUNCHER", "v" + VERSION, new String[][] {
                {"SERVER   ", Supervisor.name(st.getProperty("current.software", "?")) + " " + st.getProperty("current.version", "?"), Out.VALUE},
                {"JAVA     ", s.getProperty("java", "?"), Out.TEXT},
                {"UPDATE   ", s.getProperty("update", "").isEmpty() ? Out.t("aktuell", "up to date") : s.getProperty("update"), Out.TEXT},
                {Out.t("ABSTUERZE", "CRASHES  "), st.getProperty("crashes.total", "0") + (st.getProperty("crashes.last") == null ? "" : "  (" + st.getProperty("crashes.last") + ")"), Out.TEXT},
                {"HOSTING  ", Boolean.toString(HOSTING), Out.TEXT}});
    }

    /** Versionsliste: nach Hauptversion gruppiert, Tachyon markiert. */
    static void printVersions(Versions v, LauncherConfig cfg) {
        String current = state().getProperty("current.version", "");
        Map<String, List<String>> lines = new LinkedHashMap<String, List<String>>();
        for (String ver : v.all()) {
            String line = Versions.line(ver);
            if (!lines.containsKey(line)) {
                lines.put(line, new ArrayList<String>());
            }
            lines.get(line).add(ver);
        }
        List<String[]> rows = new ArrayList<String[]>();
        List<String> keys = new ArrayList<String>(lines.keySet());
        java.util.Collections.reverse(keys);
        for (String line : keys) {
            boolean hasTachyon = false;
            for (String ver : lines.get(line)) {
                hasTachyon |= v.tachyon.containsKey(ver);
            }
            StringBuilder sb = new StringBuilder();
            for (String ver : lines.get(line)) {
                String mark = v.tachyon.containsKey(ver) ? "★" : "";
                if (ver.equals(current)) {
                    mark += "●";
                }
                sb.append(ver).append(mark).append("  ");
            }
            String text = sb.toString().trim();
            // lange Zeilen umbrechen
            while (text.length() > 60) {
                int cut = text.lastIndexOf("  ", 60);
                if (cut <= 0) {
                    break;
                }
                rows.add(new String[] {pad(line, 6), text.substring(0, cut), hasTachyon ? Out.PURPLE : Out.TEXT});
                text = text.substring(cut + 2);
                line = "";
            }
            rows.add(new String[] {pad(line, 6), text, hasTachyon ? Out.PURPLE : Out.TEXT});
        }
        rows.add(new String[] {"", "", Out.TEXT});
        rows.add(new String[] {"", Out.t("★ = Tachyon   ● = aktuell   alle anderen: Paper (Download) / Spigot (BuildTools)",
                "★ = Tachyon   ● = current   all others: Paper (download) / Spigot (BuildTools)"), Out.MUTED});
        rows.add(new String[] {"", Out.t("Umstellen: /launcher set <version> [tachyon|paper|spigot]", "Switch: /launcher set <version> [tachyon|paper|spigot]"), Out.CYAN});
        Out.box(Out.t("MINECRAFT-VERSIONEN", "MINECRAFT VERSIONS"), v.all().size() + (v.offline ? " (offline)" : ""), rows.toArray(new String[0][]));
    }

    private static String pad(String s, int n) {
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < n) {
            sb.append(' ');
        }
        return sb.toString();
    }

    private static void help() {
        Out.box("TACHYON LAUNCHER", "v" + VERSION, new String[][] {
                {"java -jar tachyon.jar           ", Out.t("Server starten (mit Absturz-Schutz)", "start server (with crash guard)"), Out.TEXT},
                {"  versions [--refresh]          ", Out.t("alle Versionen ab 1.8", "all versions from 1.8"), Out.TEXT},
                {"  set <version|latest> [sw]     ", Out.t("umstellen (sw: auto/tachyon/paper/spigot)", "switch (sw: auto/tachyon/paper/spigot)"), Out.TEXT},
                {"      --confirm-downgrade       ", Out.t("Downgrade bestaetigen", "confirm a downgrade"), Out.TEXT},
                {"  build <version> [sw]          ", Out.t("nur bauen/laden", "only build/download"), Out.TEXT},
                {"  compress [welt ...]           ", Out.t("Welten verlustfrei verdichten", "compact worlds losslessly"), Out.TEXT},
                {"  status                        ", Out.t("Status", "status"), Out.TEXT},
                {"", "", Out.TEXT},
                {"", Out.t("Im Spiel / in der Server-Konsole: /launcher help", "In game / server console: /launcher help"), Out.CYAN}});
    }

    // ------------------------------------------------------------------ Hilfen

    static synchronized Properties state() {
        if (state == null) {
            state = Props.load(STATE);
        }
        return state;
    }

    static synchronized void saveState() {
        Props.save(STATE, state(), "Tachyon Launcher - interner Zustand");
    }

    static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        Files.walkFileTree(dir, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException exc) throws IOException {
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Hosting: Pterodactyl/Pelican, Docker, Kubernetes oder TACHYON_HOSTING=true. */
    private static boolean detectHosting() {
        String forced = System.getenv("TACHYON_HOSTING");
        if (forced != null) {
            return LauncherConfig.boolOf(forced, false);
        }
        return System.getenv("P_SERVER_UUID") != null || System.getenv("P_SERVER_LOCATION") != null
                || System.getenv("KUBERNETES_SERVICE_HOST") != null || Files.exists(Paths.get("/.dockerenv"))
                || "docker".equals(System.getenv("container")) || "podman".equals(System.getenv("container"));
    }

    private static Path jarDir() {
        try {
            Path p = Paths.get(Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return Files.isDirectory(p) ? p : p.getParent();
        } catch (Exception e) {
            return Paths.get("").toAbsolutePath();
        }
    }

    private static String readVersion() {
        try (InputStream in = Launcher.class.getResourceAsStream("/launcher-version.properties")) {
            Properties p = new Properties();
            if (in != null) {
                p.load(in);
            }
            return p.getProperty("version", "dev");
        } catch (IOException e) {
            return "dev";
        }
    }
}
