package com.metavitae.linklab.stage;

import java.util.Locale;

/** Tiny JSON helpers (no library: the same code runs on the phone and on the laptop). */
final class J {
    private J() {}
    static String f(double v) { return String.format(Locale.US, "%.4f", v); }
    static String f2(double v) { return String.format(Locale.US, "%.2f", v); }
    static String s(String v) {
        if (v == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char c : v.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format(Locale.US, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
    static String hex(int rgb) { return String.format(Locale.US, "\"#%06x\"", rgb & 0xFFFFFF); }
}
