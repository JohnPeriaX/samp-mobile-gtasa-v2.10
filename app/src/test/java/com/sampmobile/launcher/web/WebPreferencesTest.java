package com.sampmobile.launcher.web;
import org.junit.Test;
import static org.junit.Assert.*;

public class WebPreferencesTest {
    @Test public void acceptsValidNickname() {
        assertTrue(WebPreferences.validNick("Player_123"));
        assertTrue(WebPreferences.validNick("abcdefghijklmnopqrstuvwx"));
    }
    @Test public void rejectsInvalidNickname() {
        assertFalse(WebPreferences.validNick(null));
        assertFalse(WebPreferences.validNick("   "));
        assertFalse(WebPreferences.validNick("abcdefghijklmnopqrstuvwxy"));
        assertFalse(WebPreferences.validNick("name"+((char)10)));
    }
    @Test public void versionIsAllowlisted() {
        assertTrue(WebPreferences.validVersion("0.3.7"));
        assertTrue(WebPreferences.validVersion("0.3.7-R5"));
        assertTrue(WebPreferences.validVersion("0.3.DL-R1"));
        assertFalse(WebPreferences.validVersion("0.3.7-R4"));
        assertFalse(WebPreferences.validVersion(null));
        assertFalse(WebPreferences.validVersion("unknown"));
    }
}
