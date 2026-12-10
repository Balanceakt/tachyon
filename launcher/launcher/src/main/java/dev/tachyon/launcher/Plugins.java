package dev.tachyon.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Plugins, die der Launcher selbst verwaltet:
 * <ul>
 * <li>Begleit-Plugin (/launcher-Befehl in der Server-Konsole)</li>
 * <li>ViaVersion/ViaBackwards/ViaRewind: Spieler aller Versionen ab 1.8 koennen joinen - passend zur Serverversion</li>
 * </ul>
 */
final class Plugins {

    static final Path DIR = Launcher.SERVER_DIR.resolve("plugins");

    private Plugins() {
    }

    static void installCompanion() {
        try (InputStream in = Plugins.class.getResourceAsStream("/embedded/TachyonLauncher-Companion.jar")) {
            if (in == null) {
                return;
            }
            Files.createDirectories(DIR);
            byte[] data = Http.readAll(in);
            Path target = DIR.resolve("TachyonLauncher-Companion.jar");
            if (!Files.isRegularFile(target) || !java.util.Arrays.equals(Files.readAllBytes(target), data)) {
                Files.write(target, data);
            }
        } catch (IOException e) {
            Out.warn("Companion: " + e.getMessage());
        }
    }

    /**
     * Via-Plugins passend zur Serverversion installieren/aktualisieren.
     * Java < 17 (Minecraft 1.8 - 1.16): letzte Java-8-Reihe (ViaVersion/ViaBackwards 4.x, ViaRewind 3.x).
     */
    static void updateVia(String serverVersion, int javaMajor, boolean enabled, boolean checkUpdates) {
        boolean old = javaMajor < 17;
        boolean below19 = Versions.compare(serverVersion, "1.9") < 0;
        manage("viaversion", "ViaVersion", enabled, old ? "4." : null, checkUpdates);
        // aeltere Clients auf neuerem Server: ViaBackwards (ab 1.10) + ViaRewind (1.8-Clients)
        boolean backwards = enabled && Versions.compare(serverVersion, "1.10") >= 0;
        manage("viabackwards", "ViaBackwards", backwards, old ? "4." : null, checkUpdates);
        manage("viarewind", "ViaRewind", backwards && !below19, old ? "3." : null, checkUpdates);
    }

    private static void manage(String slug, String name, boolean wanted, String majorPrefix, boolean checkUpdates) {
        Properties state = Launcher.state();
        String key = "via." + slug;
        Path target = DIR.resolve(name + ".jar");
        boolean managed = state.getProperty(key) != null;
        if (!wanted) {
            if (managed) {
                try {
                    Files.deleteIfExists(target);
                } catch (IOException ignored) {
                    // egal
                }
                state.remove(key);
                Launcher.saveState();
                Out.info(name + Out.t(" entfernt (fuer diese Version nicht noetig)", " removed (not needed for this version)"));
            }
            return;
        }
        String want = (majorPrefix == null ? "latest" : majorPrefix);
        if (managed && Files.isRegularFile(target) && !checkUpdates && state.getProperty(key).startsWith(want + "|")) {
            return;
        }
        try {
            String url = "https://api.modrinth.com/v2/project/" + slug + "/version?loaders=%5B%22spigot%22,%22paper%22,%22bukkit%22%5D";
            List<Object> list = Json.arr(Http.json(url));
            for (Object o : list) {
                Map<String, Object> v = Json.obj(o);
                String number = Json.str(v.get("version_number"));
                if (!"release".equals(v.get("version_type")) || (majorPrefix != null && !number.startsWith(majorPrefix))) {
                    continue;
                }
                String stored = want + "|" + number;
                if (stored.equals(state.getProperty(key)) && Files.isRegularFile(target)) {
                    return; // aktuell
                }
                Map<String, Object> file = Json.obj(Json.arr(v.get("files")).get(0));
                Files.createDirectories(DIR);
                removeForeignCopies(name);
                Http.download(Json.str(file.get("url")), target, null, null);
                String sha512 = Json.str(Json.path(file, "hashes.sha512"));
                if (sha512 != null && !sha512.equalsIgnoreCase(sha(target))) {
                    Files.deleteIfExists(target);
                    throw new IOException("Pruefsumme passt nicht");
                }
                state.setProperty(key, stored);
                Launcher.saveState();
                Out.ok(name + " " + number + Out.t(" installiert", " installed"));
                return;
            }
        } catch (IOException e) {
            Out.warn(name + ": " + e.getMessage() + (Files.isRegularFile(target) ? Out.t(" (alte Version bleibt)", " (keeping old version)") : ""));
        }
    }

    /** Selbst hineinkopierte ViaVersion-1.2.3.jar o.ae. entfernen, sonst laedt der Server das Plugin doppelt. */
    private static void removeForeignCopies(String name) throws IOException {
        Pattern p = Pattern.compile("(?i)^" + name + "([-_ ]?v?\\d.*)?\\.jar$");
        if (!Files.isDirectory(DIR)) {
            return;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DIR, "*.jar")) {
            for (Path f : ds) {
                String fn = f.getFileName().toString();
                if (p.matcher(fn).matches() && !fn.equals(name + ".jar")) {
                    Path old = Launcher.HOME.resolve("old-plugins").resolve(fn);
                    Files.createDirectories(old.getParent());
                    Files.move(f, old, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static String sha(Path f) throws IOException {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-512");
            return Http.hex(md.digest(Files.readAllBytes(f)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
