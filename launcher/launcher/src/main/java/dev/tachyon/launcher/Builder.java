package dev.tachyon.launcher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Besorgt die Server-Jar fuer Software + Version:
 * Paper = offizieller Download, Spigot = BuildTools, Tachyon = BuildTools + Tachyon-Patches.
 * Es wird nichts von Mojang mitgeliefert - alles wird auf dem Server selbst geladen bzw. gebaut.
 */
final class Builder {

    static final Path JARS = Launcher.HOME.resolve("jars");
    static final Path BUILD = Launcher.HOME.resolve("buildtools");

    private final LauncherConfig cfg;
    private final Versions versions;
    /** Im Hintergrund: niedrige Prioritaet, keine Fortschrittsbalken. */
    private final boolean background;

    Builder(LauncherConfig cfg, Versions versions, boolean background) {
        this.cfg = cfg;
        this.versions = versions;
        this.background = background;
    }

    static Path jarPath(String software, String version) {
        return JARS.resolve(software + "-" + version + ".jar");
    }

    static String builtId(String software, String version) {
        return Launcher.state().getProperty("built." + software + "-" + version);
    }

    private static void setBuiltId(String software, String version, String id) {
        Properties s = Launcher.state();
        s.setProperty("built." + software + "-" + version, id);
        Launcher.saveState();
    }

    /** Aktuelle Kennung beim Hersteller (Paper-Build, Spigot-Build, Tachyon-Revision+Patch-Hash) oder null (offline). */
    String remoteId(String software, String version) {
        try {
            if ("paper".equals(software)) {
                Object b = Http.json("https://fill.papermc.io/v3/projects/paper/versions/" + version + "/builds/latest");
                return "build-" + ((Double) Json.obj(b).get("id")).intValue();
            }
            if ("spigot".equals(software)) {
                Object j = Http.json("https://hub.spigotmc.org/versions/" + version + ".json");
                return "build-" + Json.str(Json.obj(j).get("name"));
            }
            String entry = versions.tachyon.get(version);
            if (entry == null) {
                return null;
            }
            String[] p = entry.split("\\|", -1);
            String dir = p.length > 1 && !p[1].isEmpty() ? p[1] + "/" : "";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(Versions.readPatchFile(cfg, dir + "tachyon-api.patch").getBytes(StandardCharsets.UTF_8));
            md.update(Versions.readPatchFile(cfg, dir + "tachyon-server.patch").getBytes(StandardCharsets.UTF_8));
            return "rev-" + p[0] + "-" + Http.hex(md.digest()).substring(0, 12);
        } catch (Exception e) {
            return null;
        }
    }

    /** Jar vorhanden? Sonst herunterladen/bauen. */
    Path ensure(String software, String version) throws IOException {
        Path jar = jarPath(software, version);
        if (Files.isRegularFile(jar)) {
            return jar;
        }
        // Tachyon schon lokal gebaut (build-tachyon.bat/.sh)? Dann uebernehmen statt neu zu bauen.
        Path local = Launcher.SERVER_DIR.resolve("tachyon-" + version + ".jar");
        if ("tachyon".equals(software) && Files.isRegularFile(local)) {
            Files.createDirectories(JARS);
            Files.copy(local, jar, StandardCopyOption.REPLACE_EXISTING);
            setBuiltId(software, version, "local");
            Out.ok(Out.t("Vorhandene ", "Using existing ") + local.getFileName() + Out.t(" wird verwendet", ""));
            return jar;
        }
        build(software, version, jar);
        return jar;
    }

    /** Baut/laedt die Jar nach target (auch wenn schon vorhanden - fuer Updates). */
    void build(String software, String version, Path target) throws IOException {
        Files.createDirectories(JARS);
        String id = remoteId(software, version);
        if ("paper".equals(software)) {
            downloadPaper(version, target);
        } else {
            buildWithBuildTools(software, version, target);
        }
        setBuiltId(software, version, id == null ? "unknown" : id);
    }

    private void downloadPaper(String version, Path target) throws IOException {
        Object b = Http.json("https://fill.papermc.io/v3/projects/paper/versions/" + version + "/builds/latest");
        Map<String, Object> dl = Json.obj(Json.path(b, "downloads"));
        Map<String, Object> server = Json.obj(dl.get("server:default"));
        String url = Json.str(server.get("url"));
        String sha = Json.str(Json.path(server, "checksums.sha256"));
        if (url == null) {
            throw new IOException("Paper " + version + ": kein Download gefunden");
        }
        int build = ((Double) Json.obj(b).get("id")).intValue();
        if (!background) {
            Out.step(Out.t("Lade Paper " + version + " (Build " + build + ")...", "Downloading Paper " + version + " (build " + build + ")..."));
        }
        final String label = "Paper " + version;
        Http.download(url, target, sha, background ? null : new Http.Progress() {
            @Override
            public void update(long done, long total) {
                Out.progress(label, total > 0 ? done / (double) total : 0, Out.mb(done));
            }
        });
        Out.endProgress();
        if (!background) {
            Out.ok("Paper " + version + " (Build " + build + ") " + Out.t("bereit", "ready"));
        }
    }

    private void buildWithBuildTools(String software, String version, Path targetJar) throws IOException {
        boolean tachyon = "tachyon".equals(software);
        String rev = version;
        String patchDir = "";
        if (tachyon) {
            String entry = versions.tachyon.get(version);
            if (entry == null) {
                throw new IOException(Out.t("Fuer " + version + " gibt es (noch) keine Tachyon-Patches", "There are no Tachyon patches for " + version + " (yet)"));
            }
            String[] p = entry.split("\\|", -1);
            rev = p[0].trim();
            patchDir = p.length > 1 && !p[1].trim().isEmpty() ? p[1].trim() + "/" : "";
        }
        int[] range = Versions.javaRange(version);
        JavaRuntime java = JavaRuntime.find(cfg.java, range, true);
        Files.createDirectories(BUILD);
        Path bt = BUILD.resolve("BuildTools.jar");
        if (!Files.isRegularFile(bt) || System.currentTimeMillis() - Files.getLastModifiedTime(bt).toMillis() > 24L * 3600 * 1000) {
            Http.download("https://hub.spigotmc.org/jenkins/job/BuildTools/lastSuccessfulBuild/artifact/target/BuildTools.jar", bt, null, null);
        }
        String name = (tachyon ? "Tachyon " : "Spigot ") + version;
        Out.step(Out.t(name + " wird gebaut - das dauert beim ersten Mal 5-15 Minuten (Log: ", name + " is being built - the first time takes 5-15 minutes (log: ")
                + Launcher.SERVER_DIR.relativize(Launcher.HOME.resolve("build.log")) + ")");
        Path out = BUILD.resolve("out");
        Files.createDirectories(out);
        List<String> cmd = new ArrayList<String>();
        cmd.add(java.exe());
        cmd.add("-Xmx1536m");
        cmd.add("-jar");
        cmd.add(bt.toAbsolutePath().toString());
        cmd.add("--rev");
        cmd.add(rev);
        cmd.add("--compile");
        cmd.add("spigot");
        cmd.add("--disable-java-check");
        cmd.add("--nogui");
        cmd.add("-o");
        cmd.add(out.toAbsolutePath().toString());
        cmd.add("--final-name");
        cmd.add("spigot-" + version + ".jar");
        run(cmd, BUILD, java, name, 0.0, tachyon ? 0.6 : 1.0);
        if (!tachyon) {
            Files.move(out.resolve("spigot-" + version + ".jar"), targetJar, StandardCopyOption.REPLACE_EXISTING);
            Out.ok("Spigot " + version + Out.t(" gebaut", " built"));
            return;
        }
        // Tachyon-Patches einspielen und bauen (wie build-tachyon.sh)
        Path patches = BUILD.resolve("tachyon-patches");
        Files.createDirectories(patches);
        for (String f : new String[] {"tachyon-api.patch", "tachyon-server.patch"}) {
            Files.write(patches.resolve(f), Versions.readPatchFile(cfg, patchDir + f).getBytes(StandardCharsets.UTF_8));
        }
        String git = findGit();
        String[][] parts = {{"Spigot/Spigot-API", "tachyon-api.patch"}, {"Spigot/Spigot-Server", "tachyon-server.patch"}};
        for (String[] part : parts) {
            Path dir = BUILD.resolve(part[0]);
            exec(dir, git, "clean", "-fdq", "src");
            exec(dir, git, "checkout", "-q", "--", ".");
            exec(dir, git, "apply", "--ignore-whitespace", patches.resolve(part[1]).toAbsolutePath().toString());
        }
        String mvn = findMaven();
        List<String> api = new ArrayList<String>();
        api.add(mvn);
        api.add("-q");
        api.add("-DskipTests");
        api.add("install");
        run(api, BUILD.resolve("Spigot/Spigot-API"), java, name, 0.6, 0.7);
        List<String> server = new ArrayList<String>();
        server.add(mvn);
        server.add("-q");
        server.add("-DskipTests");
        server.add("package");
        run(server, BUILD.resolve("Spigot/Spigot-Server"), java, name, 0.7, 1.0);
        Path target = BUILD.resolve("Spigot/Spigot-Server/target");
        Path jar = null;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(target, "*-bootstrap.jar")) {
            for (Path p : ds) {
                jar = p;
            }
        }
        if (jar == null) {
            throw new IOException("Tachyon-Jar nicht gefunden in " + target);
        }
        Files.copy(jar, targetJar, StandardCopyOption.REPLACE_EXISTING);
        Out.ok("Tachyon " + version + Out.t(" gebaut", " built"));
    }

    private static String findGit() throws IOException {
        if (canRun("git", "--version")) {
            return "git";
        }
        // BuildTools bringt unter Windows ein eigenes PortableGit mit
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(BUILD, "PortableGit*")) {
            for (Path p : ds) {
                Path exe = p.resolve("bin").resolve("git.exe");
                if (Files.isRegularFile(exe)) {
                    return exe.toAbsolutePath().toString();
                }
            }
        }
        throw new IOException(Out.t("Git nicht gefunden - bitte installieren", "Git not found - please install it"));
    }

    private static String findMaven() throws IOException {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(BUILD, "apache-maven-*")) {
            for (Path p : ds) {
                Path exe = p.resolve("bin").resolve(JavaRuntime.WINDOWS ? "mvn.cmd" : "mvn");
                if (Files.isRegularFile(exe)) {
                    if (!JavaRuntime.WINDOWS) {
                        exe.toFile().setExecutable(true);
                    }
                    return exe.toAbsolutePath().toString();
                }
            }
        }
        throw new IOException("Maven (von BuildTools) nicht gefunden");
    }

    private static boolean canRun(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            JavaRuntime.drain(p.getInputStream());
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static void exec(Path dir, String... cmd) throws IOException {
        Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String l;
        while ((l = r.readLine()) != null) {
            sb.append(l).append('\n');
        }
        try {
            if (p.waitFor() != 0) {
                throw new IOException(String.join(" ", cmd) + ":\n" + sb);
            }
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }

    /** Fuehrt einen Bau-Schritt aus, schreibt ins build.log und zeigt Fortschritt (Zeit + letzte Zeile). */
    private void run(List<String> cmd, Path dir, JavaRuntime java, String label, double from, double to) throws IOException {
        List<String> full = new ArrayList<String>();
        if (background) {
            // niedrige Prioritaet, damit der laufende Server nicht leidet
            if (!JavaRuntime.WINDOWS && canRun("nice", "-n", "0", "true")) {
                full.add("nice");
                full.add("-n");
                full.add("19");
            }
        }
        if (JavaRuntime.WINDOWS && cmd.get(0).endsWith(".cmd")) {
            full.add("cmd");
            full.add("/c");
        }
        full.addAll(cmd);
        ProcessBuilder pb = new ProcessBuilder(full).directory(dir.toFile()).redirectErrorStream(true);
        pb.environment().put("JAVA_HOME", java.home.toAbsolutePath().toString());
        pb.environment().put("MAVEN_OPTS", "-Xmx1024m");
        Process p = pb.start();
        long start = System.currentTimeMillis();
        try (PrintWriter log = new PrintWriter(Files.newBufferedWriter(Launcher.HOME.resolve("build.log"),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND));
             BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            int lines = 0;
            while ((line = r.readLine()) != null) {
                log.println(line);
                lines++;
                if (!background) {
                    long s = (System.currentTimeMillis() - start) / 1000;
                    // grobe Schaetzung: BuildTools schreibt ca. 3000-6000 Zeilen
                    double f = from + (to - from) * Math.min(0.97, lines / 5000.0);
                    String shortLine = line.trim();
                    if (shortLine.length() > 38) {
                        shortLine = shortLine.substring(0, 37) + "\u2026";
                    }
                    Out.progress(label, f, String.format("%d:%02d  %s", s / 60, s % 60, shortLine));
                }
            }
        }
        try {
            int rc = p.waitFor();
            if (rc != 0) {
                Out.endProgress();
                throw new IOException(label + Out.t(": Bauen fehlgeschlagen (Code " + rc + ") - siehe ", ": build failed (code " + rc + ") - see ")
                        + Launcher.SERVER_DIR.relativize(Launcher.HOME.resolve("build.log")));
            }
        } catch (InterruptedException e) {
            p.destroy();
            throw new IOException(e);
        }
        if (!background) {
            Out.progress(label, to, null);
        }
    }
}
