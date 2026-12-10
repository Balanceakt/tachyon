package dev.tachyon.launcher;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Properties;

/**
 * Startet den Server und passt auf ihn auf:
 * Absturz (Exit-Code, neuer Crash-Report) oder Haenger (Herzschlag bleibt aus) -> automatisch neu starten,
 * mit Schutz vor Absturz-Schleifen. Versionswechsel, Schlafmodus (Tachyon) und Welt-Verdichtung beim Stoppen.
 */
final class Supervisor {

    static final Path REQUEST = Launcher.HOME.resolve("request.properties");
    static final Path STATUS = Launcher.HOME.resolve("status.properties");
    private static final Path HEARTBEAT = Launcher.SERVER_DIR.resolve("tachyon-libs").resolve("heartbeat");

    private final LauncherConfig cfg;
    private final boolean confirmDowngradeArg;
    private volatile Process child;
    private volatile boolean shuttingDown;
    private volatile boolean hangDetected;
    private final LinkedList<Long> crashes = new LinkedList<Long>();
    private int restarts;
    private volatile String updateInfo = "";

    Supervisor(LauncherConfig cfg, boolean confirmDowngrade) {
        this.cfg = cfg;
        this.confirmDowngradeArg = confirmDowngrade;
    }

    int run() {
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                onSignal();
            }
        }, "tachyon-launcher-shutdown"));
        boolean firstStart = true;
        while (!shuttingDown) {
            Properties req = Props.load(REQUEST);
            try {
                Files.deleteIfExists(REQUEST);
            } catch (IOException ignored) {
                // naechstes Mal
            }
            if (req.getProperty("compress") != null) {
                compress(req.getProperty("compress"));
            }
            Target t;
            try {
                t = prepare(req, firstStart);
            } catch (IOException e) {
                Out.error(e.getMessage());
                return 1;
            }
            firstStart = false;
            long started = System.currentTimeMillis();
            int rc;
            try {
                rc = startServer(t);
            } catch (IOException e) {
                Out.error(Out.t("Server konnte nicht gestartet werden: ", "Could not start server: ") + e.getMessage());
                return 1;
            }
            if (shuttingDown) {
                return 0;
            }
            // Tachyon-Schlafmodus: Waechter starten, beim Join wieder hochfahren
            if (rc == 75 && "tachyon".equals(t.software)) {
                Out.info(Out.t("Server schlaeft - wacht auf, sobald jemand joint", "Server is sleeping - wakes up when someone joins"));
                int w = runSleepWatcher(t);
                if (w == 10 && !shuttingDown) {
                    continue;
                }
                return 0;
            }
            String crash = crashReason(rc, started);
            if (crash != null) {
                if (!handleCrash(crash)) {
                    return 1;
                }
                continue;
            }
            // normal beendet: neu starten, wenn das Begleit-Plugin das angefordert hat
            Properties next = Props.load(REQUEST);
            if ("restart".equals(next.getProperty("action", ""))) {
                Out.step(Out.t("Neustart angefordert", "Restart requested"));
                continue;
            }
            if (cfg.compressOnStop && next.getProperty("compress") == null) {
                compress(cfg.compressWorlds);
            } else if (next.getProperty("compress") != null) {
                compress(next.getProperty("compress"));
                next.remove("compress");
                if (next.isEmpty()) {
                    try {
                        Files.deleteIfExists(REQUEST);
                    } catch (IOException ignored) {
                        // egal
                    }
                } else {
                    Props.save(REQUEST, next, null);
                }
            }
            Out.ok(Out.t("Server beendet", "Server stopped"));
            return rc;
        }
        return 0;
    }

    /** Ziel-Version bestimmen, ggf. bauen/laden, Welten sichern, Plugins und Java vorbereiten. */
    private Target prepare(Properties req, boolean firstStart) throws IOException {
        if (req.getProperty("version") != null) {
            cfg.version = req.getProperty("version").trim();
            LauncherConfig.setValue("version", cfg.version);
        }
        if (req.getProperty("software") != null) {
            cfg.software = req.getProperty("software").trim();
            LauncherConfig.setValue("software", cfg.software);
        }
        boolean confirm = confirmDowngradeArg || LauncherConfig.boolOf(req.getProperty("confirm-downgrade"), false)
                || LauncherConfig.boolOf(System.getenv("TACHYON_CONFIRM_DOWNGRADE"), false);
        Versions versions = Versions.load(cfg, false);
        Target t = resolve(cfg, versions);
        Properties state = Launcher.state();
        String current = state.getProperty("current.version");
        if (current == null) {
            current = Worlds.detectVersion();
        }
        if (current != null && !current.equals(t.version) && !Worlds.find().isEmpty()) {
            int cmp = Versions.compare(t.version, current);
            if (cmp < 0 && !confirm) {
                Out.box(Out.t("DOWNGRADE BLOCKIERT", "DOWNGRADE BLOCKED"), current + " → " + t.version, new String[][] {
                        {"", Out.t("Welten aus " + current + " lassen sich nicht in " + t.version + " laden.",
                                "Worlds from " + current + " cannot be loaded in " + t.version + "."), Out.WARN},
                        {"", Out.t("Bestaetigen: /launcher set " + t.version + " confirm", "Confirm: /launcher set " + t.version + " confirm"), Out.TEXT},
                        {"", Out.t("oder: java -jar tachyon.jar set " + t.version + " --confirm-downgrade",
                                "or: java -jar tachyon.jar set " + t.version + " --confirm-downgrade"), Out.TEXT},
                        {"", Out.t("Die Welten werden dann gesichert und beiseitegelegt.", "Worlds will then be backed up and moved aside."), Out.MUTED},
                        {"", Out.t("Es startet weiter " + current + ".", "Continuing with " + current + "."), Out.GOOD}});
                String sw = state.getProperty("current.software", versions.resolveSoftware("auto", current));
                t = new Target(current, sw);
            } else if (cmp < 0) {
                if (cfg.backupWorlds) {
                    Worlds.backup(current + "-before-downgrade", cfg.keepBackups);
                }
                Worlds.moveAside(current);
            } else if (cfg.backupWorlds) {
                Worlds.backup(current + "-to-" + t.version, cfg.keepBackups);
            }
        }
        Builder builder = new Builder(cfg, versions, false);
        promoteNext(t);
        t.jar = builder.ensure(t.software, t.version);
        t.java = JavaRuntime.find(cfg.java, Versions.javaRange(t.version), false);
        if (!t.version.equals(state.getProperty("current.version")) || !t.software.equals(state.getProperty("current.software"))) {
            boolean switched = state.getProperty("current.version") != null;
            state.setProperty("current.version", t.version);
            state.setProperty("current.software", t.software);
            Launcher.saveState();
            if (switched) {
                Out.ok(Out.t("Umgestellt auf ", "Switched to ") + name(t.software) + " " + t.version);
            }
        }
        Plugins.installCompanion();
        Plugins.updateVia(t.version, t.java.major, cfg.allClientVersions, !"off".equals(cfg.updates));
        hostingSetup();
        checkEula(t);
        writeStatus(t, versions);
        if (firstStart) {
            banner(t);
        }
        startUpdateCheck(t, versions);
        return t;
    }

    static Target resolve(LauncherConfig cfg, Versions versions) throws IOException {
        String software = cfg.software;
        String version = cfg.version;
        if (version.equalsIgnoreCase("latest")) {
            if ("auto".equals(software) || "tachyon".equals(software)) {
                version = versions.latest("tachyon");
                if (version == null) {
                    version = versions.latest("auto");
                }
            } else {
                version = versions.latest(software);
            }
            if (version == null) {
                throw new IOException(Out.t("Keine Versionsliste verfuegbar (offline?)", "No version list available (offline?)"));
            }
        }
        if (!versions.exists(version) && !versions.offline) {
            throw new IOException(Out.t("Unbekannte Version: ", "Unknown version: ") + version
                    + Out.t(" - Liste: java -jar tachyon.jar versions", " - list: java -jar tachyon.jar versions"));
        }
        String sw = versions.resolveSoftware(software, version);
        if ("tachyon".equals(sw) && !versions.tachyon.containsKey(version)) {
            Out.warn(Out.t("Tachyon gibt es fuer " + version + " noch nicht - nehme Paper",
                    "Tachyon is not available for " + version + " yet - using Paper"));
            sw = versions.paper.contains(version) ? "paper" : "spigot";
        }
        if ("paper".equals(sw) && !versions.paper.contains(version) && !versions.offline) {
            throw new IOException("Paper " + Out.t("gibt es nicht fuer ", "is not available for ") + version);
        }
        return new Target(version, sw);
    }

    /** Im Hintergrund gebautes Update (.next) uebernehmen - der Server laeuft gerade nicht. */
    private static void promoteNext(Target t) {
        Path jar = Builder.jarPath(t.software, t.version);
        Path next = jar.resolveSibling(jar.getFileName() + ".next");
        if (Files.isRegularFile(next)) {
            try {
                Files.move(next, jar, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Out.ok(Out.t("Update installiert: ", "Update installed: ") + name(t.software) + " " + t.version);
            } catch (IOException e) {
                Out.warn(e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------ Server starten

    private int startServer(Target t) throws IOException {
        List<String> flags = jvmFlags(t);
        List<String> cmd = new ArrayList<String>();
        cmd.add(t.java.exe());
        cmd.addAll(flags);
        if ("tachyon".equals(t.software)) {
            unpackTachyon(t);
            String sig = Files.size(t.jar) + " " + Files.getLastModifiedTime(t.jar).toMillis() + " " + join(flags);
            Path aot = Launcher.SERVER_DIR.resolve("tachyon.aot");
            Path aotSig = Launcher.SERVER_DIR.resolve("tachyon.aot.sig");
            boolean aotOk = t.java.major >= 25 && Files.isRegularFile(aot) && Files.size(aot) > 0 && Files.isRegularFile(aotSig)
                    && new String(Files.readAllBytes(aotSig), StandardCharsets.UTF_8).trim().equals(sig.trim());
            cmd.add("-Dtachyon.sleepLauncher=true");
            if (aotOk) {
                cmd.add("-XX:AOTCache=tachyon.aot");
            } else if (t.java.major >= 25) {
                Files.write(Launcher.SERVER_DIR.resolve("tachyon-libs").resolve("aot.wanted"), (sig + "\n").getBytes(StandardCharsets.UTF_8));
                cmd.add("-Dtachyon.aotTrain=true");
            }
            cmd.add("@tachyon-libs/tachyon-launch.args");
        } else {
            cmd.add("-jar");
            cmd.add(t.jar.toAbsolutePath().toString());
        }
        cmd.add("nogui");
        Files.deleteIfExists(HEARTBEAT);
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(Launcher.SERVER_DIR.toFile()).inheritIO();
        hangDetected = false;
        final long start = System.currentTimeMillis();
        final Process p = pb.start();
        child = p;
        if ("tachyon".equals(t.software) && cfg.hangTimeoutSeconds > 0) {
            Thread watch = new Thread(new Runnable() {
                @Override
                public void run() {
                    watchHeartbeat(p, start);
                }
            }, "tachyon-launcher-heartbeat");
            watch.setDaemon(true);
            watch.start();
        }
        int rc;
        while (true) {
            try {
                rc = p.waitFor();
                break;
            } catch (InterruptedException ignored) {
                // weiter warten
            }
        }
        child = null;
        return rc;
    }

    /** Herzschlag von Tachyon (alle 5 s): bleibt er aus, haengt der Server -> beenden, der Launcher startet neu. */
    private void watchHeartbeat(Process p, long start) {
        while (isAlive(p)) {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
            try {
                if (!Files.isRegularFile(HEARTBEAT)) {
                    continue;
                }
                long mtime = Files.getLastModifiedTime(HEARTBEAT).toMillis();
                String content = new String(Files.readAllBytes(HEARTBEAT), StandardCharsets.UTF_8).trim();
                if (mtime < start || content.equals("stopping") || shuttingDown) {
                    continue;
                }
                long silent = (System.currentTimeMillis() - mtime) / 1000;
                if (silent > cfg.hangTimeoutSeconds && isAlive(p)) {
                    hangDetected = true;
                    Out.error(Out.t("Server reagiert seit " + silent + " s nicht mehr - wird beendet und neu gestartet",
                            "Server unresponsive for " + silent + " s - killing and restarting"));
                    p.destroy();
                    for (int i = 0; i < 30 && isAlive(p); i++) {
                        Thread.sleep(1000);
                    }
                    if (isAlive(p)) {
                        p.destroyForcibly();
                    }
                    return;
                }
            } catch (Exception ignored) {
                // naechster Versuch
            }
        }
    }

    private static boolean isAlive(Process p) {
        try {
            p.exitValue();
            return false;
        } catch (IllegalThreadStateException e) {
            return true;
        }
    }

    private List<String> jvmFlags(Target t) {
        int j = t.java.major;
        List<String> f = new ArrayList<String>();
        f.add("-Xms" + cfg.ramMin);
        f.add("-Xmx" + cfg.ramMax);
        if (j >= 12) {
            // dynamischer RAM: freien Speicher im Leerlauf ans System zurueckgeben
            f.addAll(Arrays.asList("-XX:G1PeriodicGCInterval=30000", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=30"));
        }
        f.addAll(Arrays.asList("-XX:+UseG1GC", "-XX:MaxGCPauseMillis=200", "-XX:+UnlockExperimentalVMOptions", "-XX:+DisableExplicitGC",
                "-XX:G1NewSizePercent=30", "-XX:G1MaxNewSizePercent=40", "-XX:G1HeapRegionSize=8M", "-XX:G1ReservePercent=20",
                "-XX:G1HeapWastePercent=5", "-XX:G1MixedGCCountTarget=4", "-XX:InitiatingHeapOccupancyPercent=15",
                "-XX:G1MixedGCLiveThresholdPercent=90", "-XX:G1RSetUpdatingPauseTimePercent=5", "-XX:SurvivorRatio=32",
                "-XX:+PerfDisableSharedMem", "-XX:MaxTenuringThreshold=1"));
        if (j >= 25) {
            f.add("-XX:+UseCompactObjectHeaders");
        }
        if (j >= 22) {
            f.add("--enable-native-access=ALL-UNNAMED");
        }
        if (j >= 23) {
            f.add("--sun-misc-unsafe-memory-access=allow");
        }
        if (cfg.cpuMax > 0) {
            f.add("-XX:ActiveProcessorCount=" + cfg.cpuMax);
        }
        if (Versions.compare(t.version, "1.18.1") < 0) {
            f.add("-Dlog4j2.formatMsgNoLookups=true"); // Log4Shell-Schutz fuer alte Versionen
        }
        f.add("-Dtachyon.launcher=" + Launcher.VERSION);
        if (Launcher.HOSTING) {
            f.add("-Dtachyon.hosting=true");
        }
        if (Out.color && !Out.interactive) {
            f.add("-Dtachyon.forceColor=true");
        }
        if (!cfg.extraJvmArgs.isEmpty()) {
            f.addAll(Arrays.asList(cfg.extraJvmArgs.split("\\s+")));
        }
        return f;
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            sb.append(sb.length() == 0 ? "" : " ").append(s);
        }
        return sb.toString();
    }

    /** Tachyon-Bibliotheken entpacken, wenn sich die Jar geaendert hat (Versionswechsel, Update). */
    private static void unpackTachyon(Target t) throws IOException {
        Path libs = Launcher.SERVER_DIR.resolve("tachyon-libs");
        Path sigFile = libs.resolve("launcher.jarsig");
        String sig = t.jar.toAbsolutePath() + " " + Files.size(t.jar) + " " + Files.getLastModifiedTime(t.jar).toMillis();
        if (Files.isRegularFile(libs.resolve("tachyon-launch.args")) && Files.isRegularFile(sigFile)
                && new String(Files.readAllBytes(sigFile), StandardCharsets.UTF_8).trim().equals(sig)) {
            return;
        }
        Out.step(Out.t("Entpacke Bibliotheken...", "Unpacking libraries..."));
        Process p = new ProcessBuilder(t.java.exe(), "-Xmx512m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-DbundlerMainClass=",
                "-jar", t.jar.toAbsolutePath().toString()).directory(Launcher.SERVER_DIR.toFile()).inheritIO().start();
        try {
            p.waitFor();
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
        if (!Files.isRegularFile(libs.resolve("tachyon-launch.args"))) {
            throw new IOException("tachyon-libs/tachyon-launch.args fehlt");
        }
        Files.write(sigFile, sig.getBytes(StandardCharsets.UTF_8));
    }

    private int runSleepWatcher(Target t) {
        try {
            Process p = new ProcessBuilder(t.java.exe(), "-Xms4m", "-Xmx16m", "-XX:+UseSerialGC", "-Xint", "-XX:-UsePerfData", "-Xss256k",
                    "-XX:MaxMetaspaceSize=24m", "-jar", t.jar.toAbsolutePath().toString(), "--tachyon-sleep")
                    .directory(Launcher.SERVER_DIR.toFile()).inheritIO().start();
            child = p;
            int rc = p.waitFor();
            child = null;
            return rc;
        } catch (Exception e) {
            Out.error(String.valueOf(e.getMessage()));
            return 1;
        }
    }

    // ------------------------------------------------------------------ Abstuerze

    /** @return Grund oder null, wenn der Server normal beendet wurde */
    private String crashReason(int rc, long started) {
        if (hangDetected) {
            return Out.t("Haenger (kein Herzschlag seit " + cfg.hangTimeoutSeconds + " s)", "Hang (no heartbeat for " + cfg.hangTimeoutSeconds + " s)");
        }
        Path report = newestCrashReport(started);
        if (report != null) {
            return Out.t("Crash-Report ", "Crash report ") + report.getFileName() + describe(report);
        }
        if (rc == 70) {
            return Out.t("Absturz (Watchdog/Exit-Code 70)", "Crash (watchdog/exit code 70)");
        }
        if (rc != 0 && rc != 75 && rc != 130 && rc != 143) {
            return Out.t("Exit-Code ", "Exit code ") + rc;
        }
        return null;
    }

    private static Path newestCrashReport(long since) {
        Path dir = Launcher.SERVER_DIR.resolve("crash-reports");
        Path best = null;
        long bestTime = 0;
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.txt")) {
            for (Path p : ds) {
                long m = Files.getLastModifiedTime(p).toMillis();
                if (m >= since && m > bestTime) {
                    best = p;
                    bestTime = m;
                }
            }
        } catch (IOException ignored) {
            // keiner
        }
        return best;
    }

    private static String describe(Path report) {
        try (BufferedReader r = Files.newBufferedReader(report, StandardCharsets.UTF_8)) {
            String l;
            while ((l = r.readLine()) != null) {
                if (l.startsWith("Description:")) {
                    return " - " + l.substring(12).trim();
                }
            }
        } catch (IOException ignored) {
            // egal
        }
        return "";
    }

    /** @return true = neu starten */
    private boolean handleCrash(String reason) {
        long now = System.currentTimeMillis();
        crashes.add(now);
        while (!crashes.isEmpty() && now - crashes.getFirst() > cfg.crashWindowMinutes * 60000L) {
            crashes.removeFirst();
        }
        String lastCrash = new SimpleDateFormat("dd.MM. HH:mm:ss").format(new Date(now)) + " - " + reason;
        Properties s = Launcher.state();
        s.setProperty("crashes.total", Integer.toString(LauncherConfig.intOf(s.getProperty("crashes.total"), 0) + 1));
        s.setProperty("crashes.last", lastCrash);
        Launcher.saveState();
        if (!cfg.restartOnCrash) {
            Out.box(Out.t("ABSTURZ", "CRASH"), null, new String[][] {{Out.t("GRUND", "REASON"), reason, Out.BAD},
                    {"", Out.t("Automatischer Neustart ist aus (restart-on-crash=false)", "Auto restart is off (restart-on-crash=false)"), Out.MUTED}});
            return false;
        }
        if (crashes.size() > cfg.maxCrashes) {
            Out.box(Out.t("ABSTURZ-SCHLEIFE", "CRASH LOOP"), crashes.size() + "x / " + cfg.crashWindowMinutes + " min", new String[][] {
                    {Out.t("GRUND", "REASON"), reason, Out.BAD},
                    {"", Out.t("Der Server stuerzt immer wieder ab - kein weiterer Neustart.", "The server keeps crashing - no further restarts."), Out.WARN},
                    {"", Out.t("Pruefe crash-reports/ und logs/latest.log, dann neu starten.", "Check crash-reports/ and logs/latest.log, then start again."), Out.TEXT}});
            return false;
        }
        restarts++;
        Out.box(Out.t("ABSTURZ ERKANNT", "CRASH DETECTED"), Out.t("Neustart ", "restart ") + crashes.size() + "/" + cfg.maxCrashes, new String[][] {
                {Out.t("GRUND", "REASON"), reason, Out.BAD},
                {"", Out.t("Server startet in 5 s neu. Welten, Pregen und Lazy-Welten machen", "Restarting in 5 s. Worlds, pregen and lazy worlds continue"), Out.TEXT},
                {"", Out.t("dort weiter, wo sie aufgehoert haben.", "where they left off."), Out.TEXT}});
        try {
            Thread.sleep(5000);
        } catch (InterruptedException ignored) {
            // sofort
        }
        return !shuttingDown;
    }

    /** Strg+C / SIGTERM (Docker, systemd, Panel): Server sauber stoppen lassen, dann beenden. */
    private void onSignal() {
        shuttingDown = true;
        Process p = child;
        if (p == null) {
            return;
        }
        if (!JavaRuntime.WINDOWS) {
            p.destroy(); // SIGTERM -> Server speichert und stoppt
        }
        // Windows: Strg+C erreicht den Server selbst
        for (int i = 0; i < 240 && isAlive(p); i++) {
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    // ------------------------------------------------------------------ Verdichten

    static void compress(String which) {
        List<Path> worlds = selectWorlds(which);
        if (worlds.isEmpty()) {
            return;
        }
        try {
            long t0 = System.currentTimeMillis();
            Compressor.Result r = Compressor.run(worlds, false);
            if (r.files.get() == 0) {
                return;
            }
            long saved = r.before.get() - r.after.get();
            Out.ok(Out.t("Welten verdichtet: ", "Worlds compacted: ") + r.files.get() + Out.t(" Dateien, ", " files, ")
                    + Out.mb(r.before.get()) + " → " + Out.mb(r.after.get()) + "  (−" + Out.mb(saved)
                    + String.format(", %.0f%%", r.before.get() > 0 ? saved * 100.0 / r.before.get() : 0) + ")  "
                    + String.format("%.1f s", (System.currentTimeMillis() - t0) / 1000.0));
        } catch (IOException e) {
            Out.warn(Out.t("Verdichten: ", "Compacting: ") + e.getMessage());
        }
    }

    static List<Path> selectWorlds(String which) {
        List<Path> all = Worlds.find();
        if (which == null || which.trim().isEmpty() || which.trim().equalsIgnoreCase("all")) {
            return all;
        }
        List<Path> out = new ArrayList<Path>();
        for (String name : which.split("[,\\s]+")) {
            boolean found = false;
            for (Path w : all) {
                if (w.getFileName().toString().equalsIgnoreCase(name.trim())) {
                    out.add(w);
                    found = true;
                }
            }
            if (!found && !name.trim().isEmpty()) {
                Out.warn(Out.t("Welt nicht gefunden: ", "World not found: ") + name);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ Hosting, EULA, Status

    private static void hostingSetup() {
        String port = System.getenv("SERVER_PORT");
        if (!Launcher.HOSTING || port == null || !port.matches("\\d+")) {
            return;
        }
        setServerProperty("server-port", port);
    }

    static void setServerProperty(String key, String value) {
        Path file = Launcher.SERVER_DIR.resolve("server.properties");
        try {
            List<String> lines = Files.isRegularFile(file) ? Files.readAllLines(file, StandardCharsets.ISO_8859_1) : new ArrayList<String>();
            boolean found = false;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith(key + "=")) {
                    if (lines.get(i).equals(key + "=" + value)) {
                        return;
                    }
                    lines.set(i, key + "=" + value);
                    found = true;
                }
            }
            if (!found) {
                lines.add(key + "=" + value);
            }
            Files.write(file, lines, StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            Out.warn("server.properties: " + e.getMessage());
        }
    }

    /** Spigot/Paper beenden sich ohne EULA sofort - Tachyon fragt selbst. */
    private static void checkEula(Target t) throws IOException {
        if ("tachyon".equals(t.software)) {
            return;
        }
        Path eula = Launcher.SERVER_DIR.resolve("eula.txt");
        if (Files.isRegularFile(eula) && new String(Files.readAllBytes(eula), StandardCharsets.UTF_8).contains("eula=true")) {
            return;
        }
        boolean accepted = LauncherConfig.boolOf(System.getenv("EULA"), false) || LauncherConfig.boolOf(System.getenv("TACHYON_EULA"), false);
        if (!accepted && System.console() != null) {
            Out.OUT.print("  " + Out.c(Out.WARN, Out.t("Minecraft-EULA akzeptieren? (https://aka.ms/MinecraftEULA) [j/N]: ",
                    "Accept the Minecraft EULA? (https://aka.ms/MinecraftEULA) [y/N]: ")));
            Out.OUT.flush();
            String answer = System.console().readLine();
            String a = answer == null ? "" : answer.trim().toLowerCase(java.util.Locale.ROOT);
            accepted = a.equals("j") || a.equals("y") || a.equals("ja") || a.equals("yes");
        }
        if (accepted) {
            Files.write(eula, "# https://aka.ms/MinecraftEULA\neula=true\n".getBytes(StandardCharsets.UTF_8));
        } else {
            Out.warn(Out.t("EULA nicht akzeptiert - eula.txt auf eula=true setzen (oder Umgebungsvariable EULA=true)",
                    "EULA not accepted - set eula=true in eula.txt (or environment variable EULA=true)"));
        }
    }

    private void writeStatus(Target t, Versions v) {
        Properties s = new Properties();
        s.setProperty("launcher", Launcher.VERSION);
        s.setProperty("version", t.version);
        s.setProperty("software", t.software);
        s.setProperty("java", Integer.toString(t.java.major));
        s.setProperty("configured.version", cfg.version);
        s.setProperty("configured.software", cfg.software);
        s.setProperty("hosting", Boolean.toString(Launcher.HOSTING));
        s.setProperty("versions.spigot", Versions.join(v.spigot));
        s.setProperty("versions.paper", Versions.join(v.paper));
        s.setProperty("versions.tachyon", Versions.join(new ArrayList<String>(v.tachyon.keySet())));
        String latest = v.latest("auto");
        s.setProperty("latest", latest == null ? "" : latest);
        String lt = v.latest("tachyon");
        s.setProperty("latest.tachyon", lt == null ? "" : lt);
        s.setProperty("restarts", Integer.toString(restarts));
        s.setProperty("crashes.total", Launcher.state().getProperty("crashes.total", "0"));
        s.setProperty("crashes.last", Launcher.state().getProperty("crashes.last", ""));
        s.setProperty("restart-on-crash", Boolean.toString(cfg.restartOnCrash));
        s.setProperty("compress-on-stop", Boolean.toString(cfg.compressOnStop));
        s.setProperty("compress-worlds", cfg.compressWorlds);
        s.setProperty("update", updateInfo);
        Props.save(STATUS, s, "Tachyon Launcher - Status (wird vom Begleit-Plugin gelesen)");
    }

    /** Im Hintergrund: gibt es ein Update? Bei updates=auto wird es gleich gebaut und beim naechsten Neustart aktiv. */
    private void startUpdateCheck(final Target t, final Versions versions) {
        if ("off".equals(cfg.updates) || versions.offline) {
            return;
        }
        Thread th = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(60000); // erst wenn der Server laeuft
                    Builder bg = new Builder(cfg, versions, true);
                    Target latest = cfg.version.equalsIgnoreCase("latest") ? resolve(cfg, Versions.load(cfg, true)) : null;
                    String info = "";
                    if (latest != null && !latest.version.equals(t.version)) {
                        info = name(latest.software) + " " + latest.version;
                        if ("auto".equals(cfg.updates) && !Files.isRegularFile(Builder.jarPath(latest.software, latest.version))) {
                            bg.build(latest.software, latest.version, Builder.jarPath(latest.software, latest.version));
                            info += Out.t(" (bereit - aktiv nach Neustart)", " (ready - active after restart)");
                        }
                    } else {
                        String remote = bg.remoteId(t.software, t.version);
                        String local = Builder.builtId(t.software, t.version);
                        if (remote != null && local != null && !local.equals("local") && !remote.equals(local)) {
                            info = name(t.software) + " " + t.version + " (" + remote + ")";
                            if ("auto".equals(cfg.updates)) {
                                // laufende Jar nicht ueberschreiben: als .next bauen, beim naechsten Start uebernehmen
                                Path jar = Builder.jarPath(t.software, t.version);
                                bg.build(t.software, t.version, jar.resolveSibling(jar.getFileName() + ".next"));
                                info += Out.t(" (bereit - aktiv nach Neustart)", " (ready - active after restart)");
                            }
                        }
                    }
                    if (!info.isEmpty()) {
                        updateInfo = info;
                        writeStatus(t, versions);
                    }
                } catch (Exception e) {
                    // beim naechsten Start erneut
                }
            }
        }, "tachyon-launcher-updates");
        th.setDaemon(true);
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    private void banner(Target t) {
        Out.box("TACHYON LAUNCHER", "v" + Launcher.VERSION, new String[][] {
                {"SERVER  ", name(t.software) + " " + t.version, Out.VALUE},
                {"JAVA    ", JavaRuntime.describe(t.java), Out.TEXT},
                {"RAM     ", cfg.ramMin + " – " + cfg.ramMax, Out.TEXT},
                {"MODUS   ", Launcher.HOSTING ? "Hosting (Container/Panel)" : Out.t("Eigener Server", "Self-hosted"), Out.TEXT},
                {Out.t("SCHUTZ  ", "GUARD   "), cfg.restartOnCrash
                        ? Out.t("Absturz-/Haenger-Erkennung an (max. " + cfg.maxCrashes + " in " + cfg.crashWindowMinutes + " min)",
                        "Crash/hang detection on (max. " + cfg.maxCrashes + " in " + cfg.crashWindowMinutes + " min)")
                        : Out.t("aus", "off"), cfg.restartOnCrash ? Out.GOOD : Out.WARN},
                {"CLIENTS ", cfg.allClientVersions ? Out.t("alle Versionen ab 1.8 (ViaVersion)", "all versions from 1.8 (ViaVersion)")
                        : Out.t("nur ", "only ") + t.version, Out.TEXT},
                {Out.t("WELTEN  ", "WORLDS  "), cfg.compressOnStop ? Out.t("werden beim Stoppen verdichtet", "compacted on stop")
                        : Out.t("Verdichten aus", "compacting off"), Out.TEXT},
                {Out.t("BEFEHL  ", "COMMAND "), "/launcher help", Out.CYAN}});
    }

    static String name(String software) {
        return "tachyon".equals(software) ? "Tachyon" : "paper".equals(software) ? "Paper" : "Spigot";
    }

    static final class Target {
        final String version;
        final String software;
        Path jar;
        JavaRuntime java;

        Target(String version, String software) {
            this.version = version;
            this.software = software;
        }
    }
}
