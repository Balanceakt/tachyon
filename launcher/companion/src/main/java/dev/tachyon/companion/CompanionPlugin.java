package dev.tachyon.companion;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Begleit-Plugin des Tachyon-Launchers (Bukkit-API 1.8 - neueste Version, Java 8):
 * /launcher in Konsole und Spiel - Version umstellen, Updates, Neustart, Welten verdichten.
 * Kommuniziert ueber Dateien in tachyon-launcher/ (status.properties lesen, request.properties schreiben).
 */
public final class CompanionPlugin extends JavaPlugin implements Listener {

    private static final ChatColor P = ChatColor.LIGHT_PURPLE;
    private static final ChatColor M = ChatColor.GRAY;
    private static final ChatColor V = ChatColor.WHITE;
    private static final ChatColor G = ChatColor.GREEN;
    private static final ChatColor W = ChatColor.YELLOW;
    private static final ChatColor B = ChatColor.RED;
    private static final List<String> SOFTWARE = Arrays.asList("auto", "tachyon", "paper", "spigot");

    private File home;
    private boolean english;

    @Override
    public void onEnable() {
        home = new File("tachyon-launcher");
        english = !Locale.getDefault().getLanguage().equals("de");
        File yml = new File("tachyon.yml");
        if (yml.isFile()) {
            try {
                String s = new String(java.nio.file.Files.readAllBytes(yml.toPath()), StandardCharsets.UTF_8);
                english = s.contains("\nlanguage: en") || s.startsWith("language: en");
            } catch (IOException ignored) {
                // Systemsprache
            }
        }
        getServer().getPluginManager().registerEvents(this, this);
    }

    private String t(String de, String en) {
        return english ? en : de;
    }

    private boolean launcherPresent() {
        return new File(home, "status.properties").isFile();
    }

    private Properties status() {
        return load(new File(home, "status.properties"));
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (!launcherPresent()) {
            s.sendMessage(B + t("Der Server wurde nicht mit dem Tachyon-Launcher gestartet (java -jar tachyon.jar).",
                    "The server was not started with the Tachyon launcher (java -jar tachyon.jar)."));
            return true;
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        List<String> rest = new ArrayList<String>(Arrays.asList(args).subList(Math.min(1, args.length), args.length));
        switch (sub) {
            case "status":
                status(s);
                break;
            case "versions":
            case "list":
                versions(s, rest.isEmpty() ? null : rest.get(0));
                break;
            case "set":
                set(s, rest);
                break;
            case "update":
                update(s, rest.contains("now"));
                break;
            case "apply":
            case "restart":
                restart(s, t("Neustart", "Restart"));
                break;
            case "cancel":
                new File(home, "request.properties").delete();
                s.sendMessage(G + t("Geplante Aenderungen verworfen.", "Pending changes discarded."));
                break;
            case "compress":
                compress(s, rest);
                break;
            default:
                help(s, label);
        }
        return true;
    }

    private void help(CommandSender s, String label) {
        s.sendMessage(P + "╔═ TACHYON LAUNCHER " + M + "══════════");
        line(s, "/" + label + " status", t("Version, Java, Abstuerze, Updates", "version, Java, crashes, updates"));
        line(s, "/" + label + " versions [1.20]", t("alle Versionen ab 1.8", "all versions from 1.8"));
        line(s, "/" + label + " set <version|latest> [tachyon|paper|spigot] [confirm] [now]",
                t("umstellen (beim Neustart, 'now' = sofort)", "switch (on restart, 'now' = immediately)"));
        line(s, "/" + label + " update [now]", t("auf die neueste Version", "to the newest version"));
        line(s, "/" + label + " restart", t("sauber neu starten", "restart cleanly"));
        line(s, "/" + label + " compress [all|welt ...] [now]", t("Welten verlustfrei verdichten", "compact worlds losslessly"));
        line(s, "/" + label + " cancel", t("geplante Aenderung verwerfen", "discard pending change"));
        s.sendMessage(P + "╚════════════════════");
    }

    private void line(CommandSender s, String cmd, String text) {
        s.sendMessage(P + "║ " + ChatColor.AQUA + cmd + M + "  " + text);
    }

    private void status(CommandSender s) {
        Properties st = status();
        Properties req = load(new File(home, "request.properties"));
        s.sendMessage(P + "╔═ TACHYON LAUNCHER " + M + "v" + st.getProperty("launcher", "?"));
        kv(s, "SERVER", name(st.getProperty("software")) + " " + st.getProperty("version", "?")
                + M + "  (" + t("eingestellt: ", "configured: ") + st.getProperty("configured.version") + " / " + st.getProperty("configured.software") + ")");
        kv(s, "JAVA", st.getProperty("java", "?"));
        kv(s, t("NEUESTE", "LATEST"), st.getProperty("latest", "?") + M + "  (Tachyon: " + st.getProperty("latest.tachyon", "-") + ")");
        String update = st.getProperty("update", "");
        kv(s, "UPDATE", update.isEmpty() ? G + t("aktuell", "up to date") : W + update);
        kv(s, t("SCHUTZ", "GUARD"), "true".equals(st.getProperty("restart-on-crash")) ? G + t("Absturz-Neustart an", "crash restart on") : W + t("aus", "off"));
        kv(s, t("ABSTUERZE", "CRASHES"), st.getProperty("crashes.total", "0") + M + "  " + st.getProperty("crashes.last", ""));
        kv(s, t("WELTEN", "WORLDS"), "true".equals(st.getProperty("compress-on-stop"))
                ? t("werden beim Stoppen verdichtet (", "compacted on stop (") + st.getProperty("compress-worlds", "all") + ")" : t("Verdichten aus", "compacting off"));
        if (!req.isEmpty()) {
            kv(s, t("GEPLANT", "PENDING"), W + describe(req));
        }
        s.sendMessage(P + "╚════════════════════");
    }

    private void kv(CommandSender s, String k, String v) {
        s.sendMessage(P + "║ " + M + k + " " + V + v);
    }

    private String describe(Properties req) {
        StringBuilder sb = new StringBuilder();
        if (req.getProperty("version") != null) {
            sb.append(t("Version ", "version ")).append(req.getProperty("version"));
        }
        if (req.getProperty("software") != null) {
            sb.append(" (").append(req.getProperty("software")).append(")");
        }
        if (req.getProperty("compress") != null) {
            sb.append(sb.length() > 0 ? ", " : "").append(t("verdichten: ", "compact: ")).append(req.getProperty("compress"));
        }
        if ("restart".equals(req.getProperty("action"))) {
            sb.append(sb.length() > 0 ? ", " : "").append(t("Neustart", "restart"));
        }
        return sb.toString();
    }

    private void versions(CommandSender s, String filter) {
        Properties st = status();
        List<String> tachyon = split(st.getProperty("versions.tachyon", ""));
        List<String> all = new ArrayList<String>();
        for (String key : new String[] {"versions.spigot", "versions.paper", "versions.tachyon"}) {
            for (String v : split(st.getProperty(key, ""))) {
                if (!all.contains(v)) {
                    all.add(v);
                }
            }
        }
        Collections.sort(all, new java.util.Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return CompanionPlugin.compare(a, b);
            }
        });
        Map<String, List<String>> lines = new LinkedHashMap<String, List<String>>();
        for (String v : all) {
            if (filter != null && !v.startsWith(filter)) {
                continue;
            }
            String[] p = v.split("\\.");
            String line = Integer.parseInt(p[0]) >= 26 ? p[0] : p[0] + "." + p[1];
            if (!lines.containsKey(line)) {
                lines.put(line, new ArrayList<String>());
            }
            lines.get(line).add(v);
        }
        String current = st.getProperty("version", "");
        s.sendMessage(P + "╔═ " + t("MINECRAFT-VERSIONEN", "MINECRAFT VERSIONS") + " " + M + "(" + all.size() + ")");
        List<String> keys = new ArrayList<String>(lines.keySet());
        Collections.reverse(keys);
        for (String line : keys) {
            StringBuilder sb = new StringBuilder();
            for (String v : lines.get(line)) {
                ChatColor c = v.equals(current) ? G : tachyon.contains(v) ? P : V;
                sb.append(c).append(v).append(tachyon.contains(v) ? "★" : "").append(v.equals(current) ? "●" : "").append(' ');
            }
            s.sendMessage(P + "║ " + M + line + "  " + sb.toString().trim());
        }
        s.sendMessage(P + "║ " + M + t("★ Tachyon  ● aktuell  - sonst Paper/Spigot", "★ Tachyon  ● current  - otherwise Paper/Spigot"));
        s.sendMessage(P + "╚═ " + ChatColor.AQUA + "/launcher set <version> [tachyon|paper|spigot]");
    }

    private void set(CommandSender s, List<String> args) {
        if (args.isEmpty()) {
            s.sendMessage(W + "/launcher set <version|latest> [tachyon|paper|spigot|auto] [confirm] [now]");
            return;
        }
        Properties st = status();
        String version = args.get(0).toLowerCase(Locale.ROOT);
        String software = null;
        boolean confirm = false;
        boolean now = false;
        for (String a : args.subList(1, args.size())) {
            String x = a.toLowerCase(Locale.ROOT);
            if (SOFTWARE.contains(x)) {
                software = x;
            } else if (x.equals("confirm")) {
                confirm = true;
            } else if (x.equals("now")) {
                now = true;
            }
        }
        if (!version.equals("latest")) {
            List<String> all = new ArrayList<String>();
            all.addAll(split(st.getProperty("versions.spigot", "")));
            all.addAll(split(st.getProperty("versions.paper", "")));
            all.addAll(split(st.getProperty("versions.tachyon", "")));
            if (!all.contains(version)) {
                s.sendMessage(B + t("Unbekannte Version: ", "Unknown version: ") + version + M + "  (/launcher versions)");
                return;
            }
            String current = st.getProperty("version", "");
            if (!current.isEmpty() && compare(version, current) < 0 && !confirm) {
                s.sendMessage(W + "▲ " + t("Downgrade " + current + " → " + version + ": Welten aus " + current + " laufen nicht in " + version + ".",
                        "Downgrade " + current + " → " + version + ": worlds from " + current + " do not work in " + version + "."));
                s.sendMessage(W + "  " + t("Sie werden gesichert und beiseitegelegt, " + version + " startet mit neuen Welten.",
                        "They will be backed up and moved aside, " + version + " starts with new worlds."));
                s.sendMessage(ChatColor.AQUA + "  /launcher set " + version + (software == null ? "" : " " + software) + " confirm" + (now ? " now" : ""));
                return;
            }
        }
        Properties req = load(new File(home, "request.properties"));
        req.setProperty("version", version);
        if (software != null) {
            req.setProperty("software", software);
        }
        if (confirm) {
            req.setProperty("confirm-downgrade", "true");
        }
        save(req);
        s.sendMessage(G + "✔ " + t("Umstellung auf ", "Switching to ") + version + (software == null ? "" : " (" + software + ")")
                + t(" geplant - Welten werden vorher gesichert.", " scheduled - worlds are backed up first."));
        if (now) {
            restart(s, t("Versionswechsel", "Version switch"));
        } else {
            s.sendMessage(M + t("Aktiv beim naechsten Neustart - sofort: ", "Active on next restart - now: ") + ChatColor.AQUA + "/launcher restart");
        }
    }

    private void update(CommandSender s, boolean now) {
        List<String> a = new ArrayList<String>();
        a.add("latest");
        if (now) {
            a.add("now");
        }
        set(s, a);
    }

    private void compress(CommandSender s, List<String> args) {
        boolean now = args.remove("now");
        List<String> names = new ArrayList<String>();
        for (String a : args) {
            if (!a.equalsIgnoreCase("all")) {
                names.add(a);
            }
        }
        List<String> known = new ArrayList<String>();
        for (World w : Bukkit.getWorlds()) {
            known.add(w.getName());
        }
        for (String n : names) {
            if (!known.contains(n) && !new File(n, "level.dat").isFile()) {
                s.sendMessage(B + t("Welt nicht gefunden: ", "World not found: ") + n);
                return;
            }
        }
        StringBuilder which = new StringBuilder();
        for (String n : names) {
            which.append(which.length() == 0 ? "" : ",").append(n);
        }
        Properties req = load(new File(home, "request.properties"));
        req.setProperty("compress", which.length() == 0 ? "all" : which.toString());
        save(req);
        s.sendMessage(G + "✔ " + t("Verdichten geplant: ", "Compacting scheduled: ") + (which.length() == 0 ? t("alle Welten", "all worlds") : which)
                + M + t(" - passiert beim Stoppen/Neustart (Dateien duerfen nicht offen sein)", " - runs on stop/restart (files must not be open)"));
        if (now) {
            restart(s, t("Welten verdichten", "Compacting worlds"));
        } else {
            s.sendMessage(M + t("Sofort: ", "Now: ") + ChatColor.AQUA + "/launcher compress " + (which.length() == 0 ? "all" : which.toString().replace(',', ' ')) + " now");
        }
    }

    /** Neustart: Launcher-Anforderung setzen und sauber stoppen - der Launcher startet sofort wieder. */
    private void restart(CommandSender s, String reason) {
        Properties req = load(new File(home, "request.properties"));
        req.setProperty("action", "restart");
        save(req);
        String msg = t("Server startet neu (" + reason + ") - gleich wieder da!", "Server is restarting (" + reason + ") - back in a moment!");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.kickPlayer(ChatColor.LIGHT_PURPLE + "⚡ " + msg);
        }
        getLogger().info(msg);
        Bukkit.getScheduler().runTaskLater(this, new Runnable() {
            @Override
            public void run() {
                Bukkit.shutdown();
            }
        }, 10L);
    }

    // /restart (Spigot) ohne Startskript wuerde den Server nur stoppen - mit Launcher wirklich neu starten
    @EventHandler(ignoreCancelled = true)
    public void onConsoleCommand(ServerCommandEvent e) {
        if (isRestart(e.getCommand()) && launcherPresent()) {
            e.setCommand("launcher restart");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent e) {
        if (isRestart(e.getMessage().substring(1)) && launcherPresent() && e.getPlayer().hasPermission("bukkit.command.restart")) {
            e.setMessage("/launcher restart");
        }
    }

    private static boolean isRestart(String cmd) {
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        return c.equals("restart") || c.equals("spigot:restart") || c.equals("bukkit:restart");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!e.getPlayer().hasPermission("tachyon.launcher") || !launcherPresent()) {
            return;
        }
        String update = status().getProperty("update", "");
        if (!update.isEmpty()) {
            e.getPlayer().sendMessage(P + "⚡ " + V + t("Update verfuegbar: ", "Update available: ") + W + update + M + "  /launcher update");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<String>();
        if (args.length == 1) {
            for (String o : new String[] {"status", "versions", "set", "update", "restart", "compress", "cancel", "help"}) {
                if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(o);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            Properties st = status();
            List<String> all = new ArrayList<String>(split(st.getProperty("versions.spigot", "")));
            all.add("latest");
            for (String v : all) {
                if (v.startsWith(args[1])) {
                    out.add(v);
                }
            }
        } else if (args.length >= 3 && args[0].equalsIgnoreCase("set")) {
            for (String o : new String[] {"tachyon", "paper", "spigot", "auto", "confirm", "now"}) {
                if (o.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))) {
                    out.add(o);
                }
            }
        } else if (args.length >= 2 && args[0].equalsIgnoreCase("compress")) {
            List<String> opts = new ArrayList<String>();
            opts.add("all");
            opts.add("now");
            for (World w : Bukkit.getWorlds()) {
                opts.add(w.getName());
            }
            for (String o : opts) {
                if (o.toLowerCase(Locale.ROOT).startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))) {
                    out.add(o);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ Dateien

    private static Properties load(File f) {
        Properties p = new Properties();
        if (f.isFile()) {
            try (InputStreamReader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                p.load(r);
            } catch (IOException ignored) {
                // leer
            }
        }
        return p;
    }

    private void save(Properties p) {
        File f = new File(home, "request.properties");
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            p.store(w, "Tachyon Launcher - Anforderung vom Begleit-Plugin");
        } catch (IOException e) {
            getLogger().warning(f + ": " + e.getMessage());
        }
    }

    private static List<String> split(String s) {
        List<String> out = new ArrayList<String>();
        for (String x : s.split(",")) {
            if (!x.trim().isEmpty()) {
                out.add(x.trim());
            }
        }
        return out;
    }

    private static String name(String sw) {
        return "tachyon".equals(sw) ? "Tachyon" : "paper".equals(sw) ? "Paper" : "spigot".equals(sw) ? "Spigot" : "?";
    }

    static int compare(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? Integer.parseInt(x[i].replaceAll("\\D.*$", "0")) : 0;
            int q = i < y.length ? Integer.parseInt(y[i].replaceAll("\\D.*$", "0")) : 0;
            if (p != q) {
                return p < q ? -1 : 1;
            }
        }
        return 0;
    }
}
