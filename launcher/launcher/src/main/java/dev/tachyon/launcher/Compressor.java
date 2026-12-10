package dev.tachyon.launcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Verdichtet Region-Dateien (.mca) verlustfrei - nur wenn der Server NICHT laeuft:
 * <ul>
 * <li>Luecken entfernen: wird ein Chunk groesser gespeichert, zieht er in der Datei um und der alte Platz bleibt leer</li>
 * </ul>
 * Die Chunk-Daten selbst bleiben Byte fuer Byte gleich (staerkere Kompression brachte im Test unter 1 % und kostet viel Zeit).
 * Das Ergebnis ist eine ganz normale Region-Datei - jede Minecraft-Version ab 1.2 liest sie ohne Umwandlung.
 * Bereits verdichtete, seitdem unveraenderte Dateien werden uebersprungen.
 */
final class Compressor {

    private static final int SECTOR = 4096;
    private static final Path DONE = Launcher.HOME.resolve("compressed.properties");

    static final class Result {
        final AtomicLong before = new AtomicLong();
        final AtomicLong after = new AtomicLong();
        final AtomicLong files = new AtomicLong();
        final AtomicLong skipped = new AtomicLong();
    }

    private Compressor() {
    }

    /** @param worlds Welt-Ordner (leer = alle) */
    static Result run(List<Path> worlds, boolean quiet) throws IOException {
        final List<Path> files = new ArrayList<Path>();
        for (Path w : worlds) {
            Files.walkFileTree(w, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (file.getFileName().toString().endsWith(".mca") && attrs.size() > 2 * SECTOR) {
                        files.add(file);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        final Properties done = Props.load(DONE);
        final Result res = new Result();
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<Future<?>>();
        final AtomicLong processed = new AtomicLong();
        final int total = files.size();
        for (final Path f : files) {
            futures.add(pool.submit(new Runnable() {
                @Override
                public void run() {
                    try {
                        String key = Launcher.SERVER_DIR.toAbsolutePath().relativize(f.toAbsolutePath()).toString().replace('\\', '/');
                        long size = Files.size(f);
                        String sig = size + ":" + Files.getLastModifiedTime(f).toMillis();
                        if (sig.equals(done.getProperty(key))) {
                            res.skipped.incrementAndGet();
                        } else {
                            long after = compact(f);
                            res.before.addAndGet(size);
                            res.after.addAndGet(after);
                            res.files.incrementAndGet();
                            synchronized (done) {
                                done.setProperty(key, after + ":" + Files.getLastModifiedTime(f).toMillis());
                            }
                        }
                    } catch (Exception e) {
                        Out.warn(f.getFileName() + ": " + e.getMessage() + Out.t(" (unveraendert gelassen)", " (left unchanged)"));
                    }
                    long n = processed.incrementAndGet();
                    if (!quiet) {
                        long saved = res.before.get() - res.after.get();
                        Out.progress(Out.t("Verdichten", "Compacting"), n / (double) Math.max(1, total),
                                n + "/" + total + Out.t(" Dateien  \u2212", " files  \u2212") + Out.mb(saved));
                    }
                }
            }));
        }
        pool.shutdown();
        for (Future<?> fu : futures) {
            try {
                fu.get();
            } catch (Exception e) {
                // schon gemeldet
            }
        }
        Out.endProgress();
        Props.save(DONE, done, "Tachyon Launcher - bereits verdichtete Region-Dateien");
        return res;
    }

    /** Verdichtet eine Region-Datei, gibt die neue Groesse zurueck. Atomar: erst .tmp, dann Austausch. */
    static long compact(Path file) throws IOException {
        byte[] in = Files.readAllBytes(file);
        if (in.length < 2 * SECTOR) {
            return in.length;
        }
        ByteBuffer src = ByteBuffer.wrap(in);
        byte[][] chunks = new byte[1024][];
        for (int i = 0; i < 1024; i++) {
            int loc = src.getInt(i * 4);
            int offset = loc >>> 8;
            int sectors = loc & 0xFF;
            if (offset < 2 || sectors == 0 || (long) offset * SECTOR + 5 > in.length) {
                continue;
            }
            int pos = offset * SECTOR;
            int len = src.getInt(pos);
            if (len <= 0 || pos + 4 + len > in.length) {
                throw new IOException("Chunk " + i + " beschaedigt - Datei wird nicht angefasst");
            }
            // Chunk-Daten unveraendert uebernehmen (Laenge + Typ + Daten) - nur ihre Position aendert sich
            byte[] entry = new byte[4 + len];
            System.arraycopy(in, pos, entry, 0, 4 + len);
            chunks[i] = entry;
        }
        // neu schreiben: Kopf (Positionen + Zeitstempel) und alle Chunks lueckenlos hintereinander
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        byte[] header = new byte[2 * SECTOR];
        System.arraycopy(in, SECTOR, header, SECTOR, SECTOR); // Zeitstempel unveraendert
        ByteBuffer h = ByteBuffer.wrap(header);
        out.write(header, 0, header.length);
        int sector = 2;
        for (int i = 0; i < 1024; i++) {
            if (chunks[i] == null) {
                continue;
            }
            int sectors = (chunks[i].length + SECTOR - 1) / SECTOR;
            if (sectors > 255) {
                throw new IOException("Chunk " + i + " zu gross");
            }
            h.putInt(i * 4, (sector << 8) | sectors);
            out.write(chunks[i], 0, chunks[i].length);
            int pad = sectors * SECTOR - chunks[i].length;
            out.write(new byte[pad], 0, pad);
            sector += sectors;
        }
        byte[] result = out.toByteArray();
        System.arraycopy(header, 0, result, 0, SECTOR); // Positionen nachtraeglich eintragen
        if (result.length >= in.length) {
            return in.length; // nichts gewonnen - Original behalten
        }
        FileTime mtime = Files.getLastModifiedTime(file);
        Path tmp = file.resolveSibling(file.getFileName() + ".tachyon-tmp");
        Files.write(tmp, result);
        Files.setLastModifiedTime(tmp, mtime);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return result.length;
    }
}
