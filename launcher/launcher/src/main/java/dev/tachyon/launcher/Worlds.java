package dev.tachyon.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Welten finden, sichern (Zip) und bei einem Downgrade beiseitelegen. */
final class Worlds {

    static final Path BACKUPS = Launcher.SERVER_DIR.resolve("tachyon-backups");

    private Worlds() {
    }

    /** Alle Welt-Ordner im Serververzeichnis (enthalten level.dat). */
    static List<Path> find() {
        List<Path> out = new ArrayList<Path>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(Launcher.SERVER_DIR)) {
            for (Path p : ds) {
                if (Files.isDirectory(p) && Files.isRegularFile(p.resolve("level.dat")) && !p.getFileName().toString().startsWith("tachyon-")) {
                    out.add(p);
                }
            }
        } catch (IOException ignored) {
            // leer
        }
        Collections.sort(out);
        return out;
    }

    /** Version, mit der die Welten zuletzt gespeichert wurden (version_history.json von Spigot/Paper). */
    static String detectVersion() {
        try {
            String s = new String(Files.readAllBytes(Launcher.SERVER_DIR.resolve("version_history.json")), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"currentVersion\"\\s*:\\s*\"[^\"]*MC: ([0-9.]+)").matcher(s);
            if (m.find()) {
                return m.group(1);
            }
        } catch (IOException ignored) {
            // unbekannt
        }
        return null;
    }

    /** Sichert alle Welten als Zip, behaelt die letzten keep Backups. */
    static Path backup(String reason, int keep) throws IOException {
        List<Path> worlds = find();
        if (worlds.isEmpty()) {
            return null;
        }
        Files.createDirectories(BACKUPS);
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm").format(new Date());
        Path zip = BACKUPS.resolve(stamp + "_" + reason.replaceAll("[^A-Za-z0-9._-]", "_") + ".zip");
        final long total = size(worlds);
        final long[] done = {0};
        Out.step(Out.t("Sichere " + worlds.size() + " Welt(en) (" + Out.mb(total) + ")...", "Backing up " + worlds.size() + " world(s) (" + Out.mb(total) + ")..."));
        try (final ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            final byte[] buf = new byte[65536];
            for (final Path w : worlds) {
                final Path base = Launcher.SERVER_DIR;
                Files.walkFileTree(w, new SimpleFileVisitor<Path>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                        if (file.getFileName().toString().equals("session.lock")) {
                            return FileVisitResult.CONTINUE;
                        }
                        out.putNextEntry(new ZipEntry(base.relativize(file).toString().replace('\\', '/')));
                        try (java.io.InputStream in = Files.newInputStream(file)) {
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                out.write(buf, 0, n);
                                done[0] += n;
                            }
                        }
                        out.closeEntry();
                        Out.progress("Backup", total > 0 ? done[0] / (double) total : 1, Out.mb(done[0]) + " / " + Out.mb(total));
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
        }
        Out.endProgress();
        Out.ok(Out.t("Backup erstellt: ", "Backup created: ") + Launcher.SERVER_DIR.relativize(zip));
        prune(keep);
        return zip;
    }

    /** Downgrade: Welten koennen nicht in eine aeltere Version geladen werden - sie werden beiseitegelegt. */
    static Path moveAside(String fromVersion) throws IOException {
        List<Path> worlds = find();
        if (worlds.isEmpty()) {
            return null;
        }
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm").format(new Date());
        Path dir = BACKUPS.resolve(stamp + "_worlds-" + fromVersion);
        Files.createDirectories(dir);
        for (Path w : worlds) {
            Files.move(w, dir.resolve(w.getFileName()));
        }
        Out.ok(Out.t("Welten von " + fromVersion + " verschoben nach ", "Worlds of " + fromVersion + " moved to ") + Launcher.SERVER_DIR.relativize(dir));
        return dir;
    }

    private static void prune(int keep) {
        List<Path> zips = new ArrayList<Path>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(BACKUPS, "*.zip")) {
            for (Path p : ds) {
                zips.add(p);
            }
        } catch (IOException e) {
            return;
        }
        Collections.sort(zips);
        while (keep > 0 && zips.size() > keep) {
            try {
                Files.deleteIfExists(zips.remove(0));
            } catch (IOException ignored) {
                // naechstes Mal
            }
        }
    }

    private static long size(List<Path> dirs) throws IOException {
        final long[] total = {0};
        for (Path d : dirs) {
            Files.walkFileTree(d, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    total[0] += attrs.size();
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        return total[0];
    }

}
