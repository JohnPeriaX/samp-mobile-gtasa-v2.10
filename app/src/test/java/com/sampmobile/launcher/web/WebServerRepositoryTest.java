package com.sampmobile.launcher.web;
import com.sampmobile.launcher.utils.ServerModel;
import org.junit.Test;
import static org.junit.Assert.*;
public class WebServerRepositoryTest {
    @Test public void clampsPageOffsets(){
        assertEquals(0,WebServerRepository.pageOffset(90,0));
        assertEquals(0,WebServerRepository.pageOffset(29,70));
        assertEquals(30,WebServerRepository.pageOffset(59,70));
        assertEquals(60,WebServerRepository.pageOffset(99999,70));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsNegativePage(){
        WebServerRepository.pageOffset(-1,30);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsOversizedPage(){
        WebServerRepository.pageOffset(1000001,30);
    }
    @Test public void searchMatchesServerFields(){
        ServerModel row=new ServerModel("Test Server","example.org","7777","0","Roleplay","1","50","Thai");
        row.server_mapname="Los Santos";
        assertTrue(WebServerRepository.matchesSearchQuery(row,"example"));
        assertTrue(WebServerRepository.matchesSearchQuery(row,"roleplay"));
        assertTrue(WebServerRepository.matchesSearchQuery(row,"los santos"));
        assertFalse(WebServerRepository.matchesSearchQuery(row,"unrelated"));
        row.server_name=null;
        assertTrue(WebServerRepository.matchesSearchQuery(row,"thai"));
    }
}
