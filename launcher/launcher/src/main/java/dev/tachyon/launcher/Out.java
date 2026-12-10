package dev.tachyon.launcher;

import java.io.PrintStream;
import java.io.UnsupportedEncodingException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Konsolenausgabe des Launchers im Tachyon-Look (violetter Doppelrahmen, gleiche Farbpalette wie der Server).
 * Ohne echtes Terminal (Pipe, Hosting-Panel ohne Farben) automatisch schlicht.
 */
final class Out {

    static final String R = "\u001B[0m";
    static final String FRAME = "\u001B[38;5;61m";
    static final String TITLE = "\u001B[1;38;5;183m";
    static final String MUTED = "\u001B[38;5;244m";
    static final String DARK = "\u001B[38;5;239m";
    static final String TEXT = "\u001B[38;5;252m";
    static final String VALUE = "\u001B[1;38;5;255m";
    static final String GOOD = "\u001B[38;5;84m";
    static final String WARN = "\u001B[38;5;221m";
    static final String BAD = "\u001B[38;5;203m";
    static final String PURPLE = "\u001B[38;5;141m";
    static final String CYAN = "\u001B[38;5;87m";
    static final String PINK = "\u001B[38;5;213m";

    static final PrintStream OUT;
    static boolean color;
    static boolean interactive;
    static boolean english;
    private static boolean progressOpen;

    static {
        PrintStream ps;
        try {
            ps = new PrintStream(System.out, true, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            ps = System.out;
        }
        OUT = ps;
    }

    private Out() {
    }

    static void init(boolean hosting) {
        boolean tty = System.console() != null;
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        boolean ansi = !win || System.getenv("WT_SESSION") != null || System.getenv("TERM_PROGRAM") != null
                || "ON".equalsIgnoreCase(System.getenv("ConEmuANSI")) || System.getenv("ANSICON") != null;
        interactive = tty && ansi;
        color = (interactive || hosting || "true".equalsIgnoreCase(System.getenv("TACHYON_COLOR")))
                && System.getenv("NO_COLOR") == null && !"false".equalsIgnoreCase(System.getenv("TACHYON_COLOR"));
        try {
            String yml = new String(Files.readAllBytes(Paths.get("tachyon.yml")), "UTF-8");
            english = yml.contains("\nlanguage: en") || yml.startsWith("language: en");
        } catch (Exception e) {
            english = !Locale.getDefault().getLanguage().equals("de");
        }
    }

    /** Text auf Deutsch oder Englisch (Sprache aus tachyon.yml, sonst Systemsprache). */
    static String t(String de, String en) {
        return english ? en : de;
    }

    static String c(String code, String text) {
        return color ? code + text + R : text;
    }

    private static String time() {
        return new SimpleDateFormat("HH:mm:ss").format(new Date());
    }

    private static void line(String icon, String iconColor, String msg, String msgColor) {
        endProgress();
        OUT.println(c(MUTED, time()) + " " + c(FRAME, "\u2551") + " " + c(iconColor, icon) + " " + c(msgColor, msg));
    }

    static void info(String msg) {
        line("\u25C6", PURPLE, msg, TEXT);
    }

    static void ok(String msg) {
        line("\u2714", GOOD, msg, GOOD);
    }

    static void warn(String msg) {
        line("\u25B2", WARN, msg, WARN);
    }

    static void error(String msg) {
        line("\u2716", BAD, msg, BAD);
    }

    static void step(String msg) {
        line("\u25B6", CYAN, msg, VALUE);
    }

    /** Fortschrittszeile, die sich im Terminal selbst aktualisiert (sonst nur alle 10 %). */
    private static int lastPercent = -10;

    static void progress(String label, double fraction, String detail) {
        int pct = (int) Math.round(Math.max(0, Math.min(1, fraction)) * 100);
        int width = 26;
        int filled = (int) Math.round(width * pct / 100.0);
        String bar = c(PURPLE, repeat("\u2588", filled)) + c(DARK, repeat("\u2591", width - filled));
        String text = "         " + c(FRAME, "\u2551") + " " + bar + " " + c(VALUE, String.format("%3d%%", pct)) + "  " + c(TEXT, label)
                + (detail == null ? "" : "  " + c(MUTED, detail));
        if (interactive) {
            OUT.print("\r\u001B[2K" + text);
            OUT.flush();
            progressOpen = true;
        } else if (pct >= lastPercent + 10 || pct == 100) {
            lastPercent = pct;
            OUT.println(text);
        }
    }

    static void endProgress() {
        if (progressOpen) {
            OUT.println();
            progressOpen = false;
        }
        lastPercent = -10;
    }

    /** Kasten mit Titel und Zeilen (Schluessel/Wert). */
    static void box(String title, String right, String[][] rows) {
        endProgress();
        int width = 74;
        for (String[] row : rows) {
            int len = 1 + row[0].length() + (row[0].isEmpty() ? 0 : 1) + (row.length > 1 ? row[1].length() : 0);
            width = Math.max(width, len + 3);
        }
        width = Math.max(width, title.length() + (right == null ? 0 : right.length() + 2) + 10);
        String h = "\u2550";
        StringBuilder top = new StringBuilder();
        int fill = width - 6 - title.length() - (right == null ? 0 : right.length() + 2);
        top.append(c(FRAME, "\u2554\u2550 ")).append(c(TITLE, title)).append(c(FRAME, " " + repeat(h, Math.max(0, fill))));
        if (right != null) {
            top.append(' ').append(c(MUTED, right)).append(' ');
        }
        top.append(c(FRAME, "\u2550\u2557"));
        OUT.println("  " + top);
        for (String[] row : rows) {
            String key = row[0];
            String val = row.length > 1 ? row[1] : "";
            String valColor = row.length > 2 ? row[2] : VALUE;
            int len = 1 + key.length() + (key.isEmpty() ? 0 : 1) + val.length();
            String content = " " + (key.isEmpty() ? "" : c(MUTED, key) + " ") + c(valColor, val);
            OUT.println("  " + c(FRAME, "\u2551") + content + repeat(" ", Math.max(0, width - 2 - len)) + c(FRAME, "\u2551"));
        }
        OUT.println("  " + c(FRAME, "\u255A" + repeat(h, width - 2) + "\u255D"));
    }

    static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(s);
        }
        return sb.toString();
    }

    static String mb(long bytes) {
        return bytes >= 1024L * 1024 * 1024 ? String.format(Locale.GERMANY, "%.1f GB", bytes / 1073741824.0) : (bytes / 1048576) + " MB";
    }
}
