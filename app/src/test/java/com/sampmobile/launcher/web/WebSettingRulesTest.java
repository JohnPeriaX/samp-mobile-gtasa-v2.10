package com.sampmobile.launcher.web;

import com.sampmobile.launcher.utils.ClientSettings;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class WebSettingRulesTest {
    private static void reject(String key,Object value){
        try{WebSettingRules.checked(key,value);fail(key+" accepted "+value);}
        catch(IllegalArgumentException expected){}
    }
    @Test public void allDefaultsAreRepresentable(){
        Map<String,Object> values=WebSettingRules.read(ClientSettings.createDefaults());
        assertEquals(65,values.size());
        assertEquals(WebSettingRules.count(),values.size());
        for(Map.Entry<String,Object> entry:values.entrySet()){
            Object value=entry.getValue();
            if(value instanceof Float)value=((Float)value).intValue();
            assertTrue(entry.getKey(),WebSettingRules.sameValue(value,WebSettingRules.checked(entry.getKey(),value)));
        }
    }
    @Test public void disallowsOtherStorageKeys(){
        for(String key:new String[]{"nick_name","offline_mode","aml_scripts","password","server","app_language","samp_version","open_hud_edit_on_start","__proto__"})
            reject(key,true);
    }
    @Test public void enforcesTypesAndSteps(){
        reject("chat_strings",4);reject("chat_strings",21);reject("voice_btn_size",155);
        reject("gta_resolution",39);reject("gta_resolution",44);reject("gta_resolution","60");
        reject("cam_sens_foot",201);reject("cam_sens_x",0);reject("sfx_volume",99);
        reject("frame_limiter",1);reject("vibration","false");reject("voice_filter",null);
        reject("chat_posx",600.5);reject("gta_brightness",Long.MAX_VALUE);
    }
    @Test public void nativeOptionListsAreAuthoritative(){
        for(ClientSettings.IntOption opt:ClientSettings.FPS_LIMITS)
            assertEquals(opt.value,WebSettingRules.checked("fps_limit",opt.value));
        for(ClientSettings.StringOption opt:ClientSettings.CHARSETS)
            assertEquals(opt.id,WebSettingRules.checked("charset",opt.id));
        reject("fps_limit",61);reject("gta_shadows",3);reject("voice_mic_mode","always");
        reject("charset","utf7");reject("aspect_ratio",0);reject("screenshot_mode","raw");
    }
    @Test public void applyToIsolatedClientSettings(){
        ClientSettings original=ClientSettings.createDefaults(),draft=original.copy();
        draft.put("font_size",WebSettingRules.checked("font_size",32));
        draft.put("charset",WebSettingRules.checked("charset","CP874"));
        draft.put("gta_draw_distance",WebSettingRules.checked("gta_draw_distance",75));
        assertEquals(25f,original.getFloat("font_size"),0);
        assertEquals(32f,draft.getFloat("font_size"),0);
        assertEquals("CP874",draft.getCharset());
        assertEquals(75,draft.getInt("gta_draw_distance"));
        assertEquals(original.getServerHost(),draft.getServerHost());
    }
    @Test public void numericReadbackHandlesJsonWithoutCoercingStrings(){
        assertTrue(WebSettingRules.sameValue(25f,25));assertTrue(WebSettingRules.sameValue(25,25d));
        assertFalse(WebSettingRules.sameValue(25,"25"));assertFalse(WebSettingRules.sameValue(false,0));
        assertFalse(WebSettingRules.sameValue(25,25.5));
    }
}
