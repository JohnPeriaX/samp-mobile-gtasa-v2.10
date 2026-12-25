package com.sampmobile.launcher.utils;

import java.util.Locale;

/**
 * Links a server text encoding to the font family that can render it.
 *
 * <p>The launcher lets the player pick the server encoding (GBK, UTF-8, BIG5, CP1251,
 * CP874, TIS-620). Each encoding needs a font that actually contains its glyphs, so the
 * in-game font follows the encoding automatically. A player who supplies
 * {@code SAMP/fonts/custom.ttf} can still opt out with {@link #FONT_CUSTOM}.</p>
 */
public final class EncodingFontPolicy {
    public static final String FONT_CHINESE = "chinese";
    public static final String FONT_LATIN = "arial_bold";
    public static final String FONT_CUSTOM = "custom";
    public static final String FONT_THAI = "thai";
    public static final String FONT_CHINESE_TRADITIONAL = "chinese_traditional";

    private EncodingFontPolicy() {}

    /** Upper-cased encoding id, defaulting to GBK when missing. */
    public static String normalizeCharset(String charset) {
        if (charset == null) return "GBK";
        String cs = charset.trim().toUpperCase(Locale.ROOT);
        if (cs.isEmpty()) return "GBK";
        if ("GB2312".equals(cs)) return "GBK";
        if ("UTF8".equals(cs)) return "UTF-8";
        if ("WINDOWS-874".equals(cs)) return "CP874";
        if ("TIS620".equals(cs)) return "TIS-620";
        if ("WINDOWS-1251".equals(cs)) return "CP1251";
        if ("BIG-5".equals(cs)) return "BIG5";
        return cs;
    }

    /** Font family id that matches the selected server encoding. */
    public static String fontForCharset(String charset) {
        switch (normalizeCharset(charset)) {
            case "GBK":
                return FONT_CHINESE;
            case "BIG5":
                return FONT_CHINESE_TRADITIONAL;
            case "CP1251":
                return FONT_LATIN;
            case "CP874":
            case "TIS-620":
                return FONT_THAI;
            case "UTF-8":
                return FONT_LATIN;
            default:
                return FONT_CHINESE;
        }
    }

    public static boolean isCustomFont(String fontFamily) {
        return FONT_CUSTOM.equalsIgnoreCase(fontFamily == null ? "" : fontFamily.trim());
    }

    /**
     * Effective font family for a stored pair. Custom fonts are kept; every other
     * value is derived from the encoding so the two can never drift apart.
     */
    public static String effectiveFont(String charset, String fontFamily) {
        return isCustomFont(fontFamily) ? FONT_CUSTOM : fontForCharset(charset);
    }
}
