package dev.tachyon.launcher;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Sucht ein passendes Java fuer die Minecraft-Version oder laedt es (Eclipse Temurin / Adoptium) herunter. */
final class JavaRuntime {

    static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    final Path home;
    final int major;

    JavaRuntime(Path home, int major) {
        this.home = home;
        this.major = major;
    }

    String exe() {
        return home.resolve("bin").resolve(WINDOWS ? "java.exe" : "java").toString();
    }

    boolean isJdk() {
        return Files.isRegularFile(home.resolve("bin").resolve(WINDOWS ? "javac.exe" : "javac"));
    }

    /**
     * @param configured "auto" oder Pfad zu einer Java-Installation
     * @param needJdk    zum Bauen (BuildTools) wird ein JDK gebraucht
     */
    static JavaRuntime find(String configured, int[] range, boolean needJdk) throws IOException {
        if (configured != null && !configured.equalsIgnoreCase("auto") && !configured.isEmpty()) {
            Path p = Paths.get(configured);
            if (Files.isRegularFile(p)) {
                p = p.getParent().getParent(); // .../bin/java -> Home
            }
            int m = majorOf(p);
            if (m > 0) {
                if (m < range[0] || m > range[1]) {
                    Out.warn(Out.t("Eingestelltes Java " + m + " passt nicht (" + range[0] + "-" + range[1] + ") - versuche es trotzdem",
                            "Configured Java " + m + " does not fit (" + range[0] + "-" + range[1] + ") - trying anyway"));
                }
                return new JavaRuntime(p, m);
            }
            Out.warn(Out.t("Java nicht gefunden: ", "Java not found: ") + configured);
        }
        JavaRuntime best = null;
        for (Path home : candidates()) {
            int m = majorOf(home);
            if (m < range[0] || m > range[1]) {
                continue;
            }
            JavaRuntime r = new JavaRuntime(home, m);
            if (needJdk && !r.isJdk()) {
                continue;
            }
            if (best == null || m > best.major) {
                best = r;
            }
        }
        if (best != null) {
            return best;
        }
        int want = Versions.preferredJava(range);
        IOException last = null;
        for (int m = want; m >= range[0]; m--) {
            try {
                return download(m);
            } catch (IOException e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("Java " + range[0] + "-" + range[1]);
    }

    private static List<Path> candidates() {
        List<Path> out = new ArrayList<Path>();
        addTree(out, Launcher.HOME.resolve("java"), 3);
        String jh = System.getenv("JAVA_HOME");
        if (jh != null) {
            out.add(Paths.get(jh));
        }
        out.add(Paths.get(System.getProperty("java.home")));
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                Path java = Paths.get(dir.trim()).resolve(WINDOWS ? "java.exe" : "java");
                if (Files.isRegularFile(java)) {
                    try {
                        out.add(java.toRealPath().getParent().getParent());
                    } catch (IOException ignored) {
                        // kaputter Link
                    }
                }
            }
        }
        String user = System.getProperty("user.home");
        addTree(out, Paths.get(user, ".jdks"), 1);
        addTree(out, Paths.get(user, ".sdkman", "candidates", "java"), 1);
        addTree(out, Paths.get("/usr/lib/jvm"), 1);
        addTree(out, Paths.get("/opt/java"), 1);
        addTree(out, Paths.get("/Library/Java/JavaVirtualMachines"), 3);
        if (WINDOWS) {
            for (String base : new String[] {"C:/Program Files/Java", "C:/Program Files/Eclipse Adoptium", "C:/Program Files/Zulu",
                    "C:/Program Files/Microsoft", "C:/Program Files/Amazon Corretto", "C:/Program Files/BellSoft"}) {
                addTree(out, Paths.get(base), 1);
            }
        }
        return out;
    }

    /** Alle Ordner bis depth Ebenen tief, die bin/java enthalten. */
    private static void addTree(List<Path> out, Path dir, int depth) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        if (Files.isRegularFile(dir.resolve("bin").resolve(WINDOWS ? "java.exe" : "java"))) {
            out.add(dir);
            return;
        }
        if (depth <= 0) {
            return;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
            for (Path p : ds) {
                if (Files.isDirectory(p)) {
                    addTree(out, p, depth - 1);
                }
            }
        } catch (IOException ignored) {
            // kein Zugriff
        }
    }

    /** Java-Hauptversion aus der release-Datei (JAVA_VERSION="21.0.5" bzw. "1.8.0_392"). */
    static int majorOf(Path home) {
        try {
            for (String line : Files.readAllLines(home.resolve("release"), StandardCharsets.UTF_8)) {
                if (line.startsWith("JAVA_VERSION=")) {
                    String v = line.substring(13).replace("\"", "").trim();
                    if (v.startsWith("1.")) {
                        v = v.substring(2);
                    }
                    return Integer.parseInt(v.split("[^0-9]")[0]);
                }
            }
        } catch (Exception ignored) {
            // keine release-Datei
        }
        return -1;
    }

    private static JavaRuntime download(int major) throws IOException {
        String os = WINDOWS ? "windows" : MAC ? "mac" : "linux";
        String archProp = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String arch = archProp.contains("aarch64") || archProp.contains("arm64") ? "aarch64" : archProp.contains("64") ? "x64" : "x32";
        if (!WINDOWS && !MAC && Files.isRegularFile(Paths.get("/etc/alpine-release"))) {
            os = "alpine-linux";
        }
        String url = "https://api.adoptium.net/v3/binary/latest/" + major + "/ga/" + os + "/" + arch + "/jdk/hotspot/normal/eclipse";
        Path dir = Launcher.HOME.resolve("java").resolve("java-" + major);
        Path archive = Launcher.HOME.resolve("java").resolve("java-" + major + (WINDOWS ? ".zip" : ".tar.gz"));
        Out.step(Out.t("Lade Java " + major + " herunter (Eclipse Temurin)...", "Downloading Java " + major + " (Eclipse Temurin)..."));
        final String label = "Java " + major;
        Http.download(url, archive, null, new Http.Progress() {
            @Override
            public void update(long done, long total) {
                Out.progress(label, total > 0 ? done / (double) total : 0, Out.mb(done) + (total > 0 ? " / " + Out.mb(total) : ""));
            }
        });
        Out.endProgress();
        Launcher.deleteTree(dir);
        Files.createDirectories(dir);
        if (WINDOWS) {
            unzip(archive, dir);
        } else {
            Process p = new ProcessBuilder("tar", "-xzf", archive.toAbsolutePath().toString(), "-C", dir.toAbsolutePath().toString())
                    .inheritIO().start();
            try {
                if (p.waitFor() != 0) {
                    throw new IOException("tar -xzf fehlgeschlagen");
                }
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        }
        Files.deleteIfExists(archive);
        List<Path> found = new ArrayList<Path>();
        addTree(found, dir, 4);
        if (found.isEmpty()) {
            throw new IOException("Java " + major + ": bin/java fehlt im Archiv");
        }
        Out.ok(Out.t("Java " + major + " installiert", "Java " + major + " installed") + " \u2192 " + Launcher.HOME.relativize(found.get(0)));
        return new JavaRuntime(found.get(0), major);
    }

    private static void unzip(Path zip, Path into) throws IOException {
        Path root = into.toAbsolutePath().normalize();
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[65536];
            while ((e = zin.getNextEntry()) != null) {
                Path target = root.resolve(e.getName()).normalize();
                if (!target.startsWith(root)) {
                    throw new IOException("Ungueltiger Pfad im Archiv: " + e.getName());
                }
                if (e.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    try (java.io.OutputStream out = Files.newOutputStream(target)) {
                        int n;
                        while ((n = zin.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                    }
                }
            }
        }
    }

    /** Liest die Hauptversion eines laufenden Java-Prozesses (nur fuer Anzeige). */
    static String describe(JavaRuntime r) {
        return "Java " + r.major + (r.home.startsWith(Launcher.HOME.toAbsolutePath()) || r.home.startsWith(Launcher.HOME) ? " (Temurin, " + Out.t("eigenes", "managed") + ")" : "");
    }

    static void drain(InputStream in) throws IOException {
        byte[] b = new byte[4096];
        while (in.read(b) > 0) {
            // verwerfen
        }
    }
}
