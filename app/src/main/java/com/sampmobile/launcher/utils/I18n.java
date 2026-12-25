package com.sampmobile.launcher.utils;

import java.util.Locale;

/**
 * Runtime bridge for legacy Chinese literals in code paths that cannot reasonably receive a Context
 * (download engines, mod importers, diagnostics and other non-UI utility layers).
 * Declarative XML layouts still use normal Android string resources.
 */
public final class I18n {
    private static volatile String language = LocaleManager.LANG_ZH;

    private I18n() {}

    public static void setLanguage(String language) {
        I18n.language = language;
    }

    public static boolean isEnglish() {
        return LocaleManager.LANG_EN.equals(language);
    }

    public static boolean isThai() {
        return LocaleManager.LANG_TH.equals(language);
    }

    public static boolean isRussian() {
        return LocaleManager.LANG_RU.equals(language);
    }

    public static String language() { return language; }

    public static String tr(String zh) {
        if (LocaleManager.LANG_ZH.equals(language) || zh == null) return zh;
        if (isRussian()) {
            String russian = I18nZhRu.lookup(zh);
            if (russian != null) return russian;
        }
        if (isThai()) {
            String thai = I18nZhTh.lookup(zh);
            if (thai != null) return thai;
        }
        String translated = I18nZhEn.lookup(zh);
        return translated != null ? translated : zh;
    }

    public static String trf(String zhFormat, Object... args) {
        return String.format(Locale.US, tr(zhFormat), args);
    }
}
