package com.sampmobile.launcher.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class EncodingFontPolicyTest {
    @Test public void mapsEveryCharsetToItsFont() {
        assertEquals("chinese", EncodingFontPolicy.fontForCharset("GBK"));
        assertEquals("arial_bold", EncodingFontPolicy.fontForCharset("UTF-8"));
        assertEquals("chinese_traditional", EncodingFontPolicy.fontForCharset("BIG5"));
        assertEquals("arial_bold", EncodingFontPolicy.fontForCharset("CP1251"));
        assertEquals("thai", EncodingFontPolicy.fontForCharset("CP874"));
        assertEquals("thai", EncodingFontPolicy.fontForCharset("TIS-620"));
        assertEquals("chinese", EncodingFontPolicy.fontForCharset("unknown"));
        assertEquals("chinese", EncodingFontPolicy.fontForCharset(null));
    }

    @Test public void normalizesAliasesAndCase() {
        assertEquals("GBK", EncodingFontPolicy.normalizeCharset(" gbk "));
        assertEquals("GBK", EncodingFontPolicy.normalizeCharset("gb2312"));
        assertEquals("UTF-8", EncodingFontPolicy.normalizeCharset("utf8"));
        assertEquals("CP874", EncodingFontPolicy.normalizeCharset("windows-874"));
        assertEquals("TIS-620", EncodingFontPolicy.normalizeCharset("tis620"));
        assertEquals("CP1251", EncodingFontPolicy.normalizeCharset("windows-1251"));
        assertEquals("BIG5", EncodingFontPolicy.normalizeCharset("big-5"));
        assertEquals("GBK", EncodingFontPolicy.normalizeCharset(""));
        assertTrue(EncodingFontPolicy.isCustomFont("CUSTOM"));
        assertFalse(EncodingFontPolicy.isCustomFont("thai"));
    }

    @Test public void customFontIsKeptOtherFontsFollowEncoding() {
        assertEquals("custom", EncodingFontPolicy.effectiveFont("CP874", "custom"));
        assertEquals("thai", EncodingFontPolicy.effectiveFont("CP874", "chinese"));
        assertEquals("chinese_traditional", EncodingFontPolicy.effectiveFont("BIG5", "arial_bold"));
        assertEquals("arial_bold", EncodingFontPolicy.effectiveFont("UTF-8", "thai"));
    }

    @Test public void storedMismatchIsReconciledOnLoad() {
        ClientSettings thai = ClientSettings.createDefaults();
        thai.put("charset", "CP874");
        thai.put("font_family", "chinese");
        ClientSettings.applyEncodingFontPolicy(thai);
        assertEquals("thai", thai.getString("font_family"));

        ClientSettings big5 = ClientSettings.createDefaults();
        big5.put("charset", "BIG5");
        big5.put("font_family", "arial_bold");
        ClientSettings.applyEncodingFontPolicy(big5);
        assertEquals("chinese_traditional", big5.getString("font_family"));

        ClientSettings custom = ClientSettings.createDefaults();
        custom.put("charset", "TIS-620");
        custom.put("font_family", "custom");
        ClientSettings.applyEncodingFontPolicy(custom);
        assertEquals("custom", custom.getString("font_family"));
    }

    @Test public void newFontIdsAreAcceptedOptions() {
        ClientSettings s = ClientSettings.createDefaults();
        assertTrue(s.put("font_family", "thai"));
        assertEquals("thai", s.getString("font_family"));
        assertTrue(s.put("font_family", "chinese_traditional"));
        assertEquals("chinese_traditional", s.getString("font_family"));
        assertTrue(s.put("font_family", 3));
        assertEquals("thai", s.getString("font_family"));
        assertTrue(s.put("font_family", 4));
        assertEquals("chinese_traditional", s.getString("font_family"));
    }
}
