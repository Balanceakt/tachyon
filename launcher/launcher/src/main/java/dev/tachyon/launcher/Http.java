package dev.tachyon.launcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;

/** HTTP ohne Abhaengigkeiten (Java 8): Text laden und Dateien mit Fortschritt herunterladen. */
final class Http {

    static final String AGENT = "Tachyon-Launcher/" + Launcher.VERSION + " (+https://github.com/Balanceakt/tachyon)";

    private Http() {
    }

    interface Progress {
        void update(long done, long total);
    }

    private static HttpURLConnection open(String url) throws IOException {
        String current = url;
        for (int redirects = 0; redirects < 8; redirects++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setRequestProperty("User-Agent", AGENT);
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(false);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) {
                    throw new IOException("Redirect ohne Ziel: " + current);
                }
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code >= 400) {
                c.disconnect();
                throw new IOException("HTTP " + code + " - " + current);
            }
            return c;
        }
        throw new IOException("Zu viele Weiterleitungen: " + url);
    }

    static String text(String url) throws IOException {
        HttpURLConnection c = open(url);
        try (InputStream in = c.getInputStream()) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    static Object json(String url) throws IOException {
        return Json.parse(text(url));
    }

    /** Laedt nach target (atomar ueber .part); prueft optional SHA-256. */
    static void download(String url, Path target, String sha256, Progress progress) throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        Path part = target.resolveSibling(target.getFileName() + ".part");
        HttpURLConnection c = open(url);
        long total = c.getContentLengthLong();
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException(e);
        }
        try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(part)) {
            byte[] buf = new byte[65536];
            long done = 0;
            long lastReport = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                md.update(buf, 0, n);
                done += n;
                if (progress != null && System.currentTimeMillis() - lastReport > 150) {
                    lastReport = System.currentTimeMillis();
                    progress.update(done, total);
                }
            }
            if (progress != null) {
                progress.update(done, total);
            }
        } finally {
            c.disconnect();
        }
        if (sha256 != null && !sha256.isEmpty()) {
            String got = hex(md.digest());
            if (!got.equalsIgnoreCase(sha256)) {
                Files.deleteIfExists(part);
                throw new IOException("Pruefsumme passt nicht (" + target.getFileName() + ")");
            }
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        return bo.toByteArray();
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            sb.append(String.format("%02x", x));
        }
        return sb.toString();
    }
}
