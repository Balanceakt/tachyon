package dev.tachyon.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Katalog aller Minecraft-Serverversionen ab 1.8: Spigot (BuildTools), Paper (Download) und Tachyon (Patches).
 * Wird zwischengespeichert, damit der Server auch ohne Internet startet.
 */
final class Versions {

    static final Comparator<String> ORDER = new Comparator<String>() {
        @Override
        public int compare(String a, String b) {
            return Versions.compare(a, b);
        }
    };

    /** Spigot-Versionen (aufsteigend). */
    final List<String> spigot = new ArrayList<String>();
    /** Paper-Versionen (aufsteigend, nur Releases). */
    final List<String> paper = new ArrayList<String>();
    /** Tachyon: Version -> BuildTools-Revision|Patch-Ordner. */
    final Map<String, String> tachyon = new LinkedHashMap<String, String>();
    boolean offline;

    private static final Path CACHE = Launcher.HOME.resolve("versions.properties");
    private static final Pattern RELEASE = Pattern.compile("^\\d+\\.\\d+(\\.\\d+)?$");

    static Versions load(LauncherConfig cfg, boolean refresh) {
        Versions v = new Versions();
        Properties cache = Props.load(CACHE);
        long age = System.currentTimeMillis() - Long.parseLong(cache.getProperty("time", "0"));
        if (!refresh && age < 6L * 3600 * 1000 && cache.getProperty("spigot") != null) {
            v.fromCache(cache);
            return v;
        }
        try {
            v.fetch(cfg);
            Properties p = new Properties();
            p.setProperty("time", Long.toString(System.currentTimeMillis()));
            p.setProperty("spigot", join(v.spigot));
            p.setProperty("paper", join(v.paper));
            StringBuilder t = new StringBuilder();
            for (Map.Entry<String, String> e : v.tachyon.entrySet()) {
                t.append(t.length() == 0 ? "" : ",").append(e.getKey()).append('=').append(e.getValue());
            }
            p.setProperty("tachyon", t.toString());
            Props.save(CACHE, p, "Tachyon Launcher - Versionsliste (Cache)");
        } catch (IOException e) {
            if (cache.getProperty("spigot") == null) {
                Out.warn(Out.t("Versionsliste nicht erreichbar: ", "Version list unreachable: ") + e.getMessage());
            }
            v.fromCache(cache);
            v.offline = true;
        }
        return v;
    }

    private void fromCache(Properties p) {
        split(p.getProperty("spigot", ""), spigot);
        split(p.getProperty("paper", ""), paper);
        Properties idx = new Properties();
        for (String part : p.getProperty("tachyon", "").split(",")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                idx.setProperty(part.substring(0, eq), part.substring(eq + 1));
            }
        }
        addLocalTachyon(idx);
        List<String> keys = new ArrayList<String>(idx.stringPropertyNames());
        Collections.sort(keys, ORDER);
        for (String k : keys) {
            tachyon.put(k, idx.getProperty(k));
        }
    }

    private void fetch(LauncherConfig cfg) throws IOException {
        // Spigot: Verzeichnisliste von hub.spigotmc.org/versions
        String html = Http.text("https://hub.spigotmc.org/versions/");
        Matcher m = Pattern.compile("href=\"([^\"]+)\\.json\"").matcher(html);
        TreeSet<String> set = new TreeSet<String>(ORDER);
        while (m.find()) {
            String name = m.group(1);
            if (RELEASE.matcher(name).matches() && compare(name, "1.8") >= 0) {
                set.add(name);
            }
        }
        spigot.addAll(set);
        // Paper
        try {
            Object root = Http.json("https://fill.papermc.io/v3/projects/paper");
            TreeSet<String> ps = new TreeSet<String>(ORDER);
            for (Object list : Json.obj(Json.path(root, "versions")).values()) {
                for (Object ver : Json.arr(list)) {
                    String s = Json.str(ver);
                    if (RELEASE.matcher(s).matches() && compare(s, "1.8") >= 0) {
                        ps.add(s);
                    }
                }
            }
            paper.addAll(ps);
        } catch (IOException e) {
            Out.warn("Paper: " + e.getMessage());
        }
        // Tachyon-Patches: index.properties im Patch-Verzeichnis (lokal oder GitHub)
        Properties idx = new Properties();
        try {
            idx.load(new java.io.StringReader(readPatchFile(cfg, "index.properties")));
        } catch (IOException e) {
            Out.warn(Out.t("Tachyon-Versionsliste nicht erreichbar: ", "Tachyon version list unreachable: ") + e.getMessage());
            Properties cached = Props.load(CACHE);
            for (String part : cached.getProperty("tachyon", "").split(",")) {
                int eq = part.indexOf('=');
                if (eq > 0) {
                    idx.setProperty(part.substring(0, eq), part.substring(eq + 1));
                }
            }
        }
        addLocalTachyon(idx);
        List<String> keys = new ArrayList<String>(idx.stringPropertyNames());
        Collections.sort(keys, ORDER);
        for (String k : keys) {
            tachyon.put(k, idx.getProperty(k).trim());
        }
    }

    /** Selbst gebaute tachyon-<version>.jar im Serverordner zaehlt immer als verfuegbar. */
    private static void addLocalTachyon(Properties idx) {
        try (java.nio.file.DirectoryStream<Path> ds = Files.newDirectoryStream(Launcher.SERVER_DIR, "tachyon-*.jar")) {
            for (Path p : ds) {
                String v = p.getFileName().toString().replaceAll("^tachyon-(.+)\\.jar$", "$1");
                if (RELEASE.matcher(v).matches() && idx.getProperty(v) == null) {
                    idx.setProperty(v, "local|");
                }
            }
        } catch (IOException ignored) {
            // keiner
        }
    }

    /** Patch-Datei lesen: zuerst neben dem Launcher (patches/), sonst aus der konfigurierten Quelle. */
    static String readPatchFile(LauncherConfig cfg, String name) throws IOException {
        Path local = Launcher.JAR_DIR.resolve("patches").resolve(name);
        if (Files.isRegularFile(local)) {
            return new String(Files.readAllBytes(local), StandardCharsets.UTF_8);
        }
        return Http.text(cfg.patches + (cfg.patches.endsWith("/") ? "" : "/") + name);
    }

    boolean exists(String version) {
        return spigot.contains(version) || paper.contains(version) || tachyon.containsKey(version);
    }

    String latest(String software) {
        List<String> list = "paper".equals(software) ? paper : "tachyon".equals(software) ? new ArrayList<String>(tachyon.keySet()) : spigot;
        if ("auto".equals(software)) {
            // neueste Version insgesamt (Spigot oder Paper)
            TreeSet<String> all = new TreeSet<String>(ORDER);
            all.addAll(spigot);
            all.addAll(paper);
            all.addAll(tachyon.keySet());
            return all.isEmpty() ? null : all.last();
        }
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    /** Welche Software fuer "auto": Tachyon wo es Patches gibt, sonst Paper (sofort, schnell), sonst Spigot. */
    String resolveSoftware(String software, String version) {
        if (!"auto".equals(software)) {
            return software;
        }
        if (tachyon.containsKey(version)) {
            return "tachyon";
        }
        if (paper.contains(version)) {
            return "paper";
        }
        return "spigot";
    }

    List<String> all() {
        TreeSet<String> all = new TreeSet<String>(ORDER);
        all.addAll(spigot);
        all.addAll(paper);
        all.addAll(tachyon.keySet());
        return new ArrayList<String>(all);
    }

    /** Java-Bereich [min, max] fuer eine Version (aus versions/<v>.json, Klassenversion - 44). */
    static int[] javaRange(String version) {
        Path cache = Launcher.HOME.resolve("java-ranges.properties");
        Properties p = Props.load(cache);
        String known = p.getProperty(version);
        if (known == null) {
            int[] r = fallbackRange(version);
            try {
                Object json = Http.json("https://hub.spigotmc.org/versions/" + version + ".json");
                List<Object> jv = Json.arr(Json.obj(json).get("javaVersions"));
                if (jv.size() == 2) {
                    r = new int[] {((Double) jv.get(0)).intValue() - 44, ((Double) jv.get(1)).intValue() - 44};
                }
            } catch (Exception e) {
                // offline: Faustregel
                return r;
            }
            p.setProperty(version, r[0] + "-" + r[1]);
            Props.save(cache, p, "Java-Bereich pro Minecraft-Version");
            return r;
        }
        String[] parts = known.split("-");
        return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
    }

    /** Faustregel, falls Spigot keine Angabe hat (z.B. 1.8.8: nur Java 8). */
    static int[] fallbackRange(String v) {
        if (compare(v, "1.17") < 0) {
            return compare(v, "1.12") < 0 ? new int[] {8, 8} : new int[] {8, 11};
        }
        if (compare(v, "1.18") < 0) {
            return new int[] {16, 17};
        }
        if (compare(v, "1.20.5") < 0) {
            return new int[] {17, 21};
        }
        if (compare(v, "26") < 0) {
            return new int[] {21, 24};
        }
        return new int[] {25, 26};
    }

    /** Bevorzugtes Java: hoechste LTS im Bereich (8, 11, 17, 21, 25), sonst das Maximum. */
    static int preferredJava(int[] range) {
        int[] lts = {25, 21, 17, 11, 8};
        for (int l : lts) {
            if (l >= range[0] && l <= range[1]) {
                return l;
            }
        }
        return range[1];
    }

    static int compare(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0;
            int q = i < y.length ? num(y[i]) : 0;
            if (p != q) {
                return p < q ? -1 : 1;
            }
        }
        return 0;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Hauptlinie einer Version: 1.21.4 -> 1.21, 26.3 -> 26 */
    static String line(String v) {
        String[] p = v.split("\\.");
        return Integer.parseInt(p[0]) >= 26 ? p[0] : p[0] + "." + p[1];
    }

    static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            sb.append(sb.length() == 0 ? "" : ",").append(s);
        }
        return sb.toString();
    }

    private static void split(String s, List<String> into) {
        for (String part : s.split(",")) {
            if (!part.trim().isEmpty()) {
                into.add(part.trim());
            }
        }
    }
}
