package com.sampmobile.launcher.web;
import org.junit.Test;
import static org.junit.Assert.*;
public class WebServerActionsTest {
    @Test public void normalizesValidAddress(){
        assertEquals("example.com:7777",WebServerActions.normalizeAddress(" Example.COM "));
        assertEquals("127.0.0.1:65535",WebServerActions.normalizeAddress("127.0.0.1:65535"));
        assertEquals("localhost:7777",WebServerActions.normalizeAddress("localhost"));
    }
    @Test public void rejectsInvalidAddress(){
        for(String bad:new String[]{"", "https://example.com", "a..b", "-bad.com", "a.com:0", "a.com:65536", "a.com:", "999.1.2.3", "a.com:1:2", "a.com/path"}){
            try { WebServerActions.normalizeAddress(bad); fail("Accepted invalid address: "+bad); }
            catch(IllegalArgumentException expected){}
        }
    }
}
