package com.sampmobile.launcher.web;

import com.sampmobile.launcher.utils.ClientSettings;
import com.sampmobile.launcher.utils.ClientSettings.IntOption;
import com.sampmobile.launcher.utils.ClientSettings.StringOption;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

/** The bridge only accepts settings that have a corresponding launcher control. */
final class WebSettingRules {
    static final Set<String> FLAGS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
        "system_keyboard","timestamp","display_fps","head_move","auto_climb","dl_custom_models",
        "show_gta_hud","show_radar","show_nametags","chat_shadow","gta_subtitles","show_screenshot_btn",
        "free_cam","invert_look","first_person_look","radio_autotune","voice_chat","voice_mic_enable",
        "fullscreen","frame_limiter","vibration","km_enabled","joypad_invert_x","joypad_invert_y",
        "voice_speaker_list","voice_balancer","voice_filter","radar_tap_map","show_nametag_weapon","show_death_window"
    )));
    private static final Map<String,int[]> ranges = new LinkedHashMap<>();
    private static final Map<String,IntOption[]> numbers = new LinkedHashMap<>();
    private static final Map<String,StringOption[]> strings = new LinkedHashMap<>();
    static {
        range(0,100,5,"sfx_volume","music_volume","voice_volume","voice_mic_volume");
        range(50,150,5,"voice_btn_size","nametag_size","textlabel_size");
        range(5,100,5,"cam_sens_x","cam_sens_y");
        range(20,200,5,"cam_sens_foot","cam_sens_veh","cam_sens_aim");
        range(40,100,5,"gta_resolution");
        range(20,100,5,"gta_draw_distance");
        range(10,100,5,"gta_brightness");
        range(14,40,1,"font_size");
        range(5,20,1,"chat_strings");
        range(5,600,5,"chat_posx");
        range(5,400,5,"chat_posy");
        range(150,800,5,"chat_sizex");
        range(50,400,5,"chat_sizey");

        numbers.put("fps_limit",ClientSettings.FPS_LIMITS);
        numbers.put("gta_visual_fx",ClientSettings.VISUAL_FX_OPTIONS);
        numbers.put("gta_shadows",ClientSettings.SHADOWS_OPTIONS);
        numbers.put("gta_car_reflections",ClientSettings.CAR_REFL_OPTIONS);
        numbers.put("gta_traffic_mode",ClientSettings.TRAFFIC_OPTIONS);
        numbers.put("veh_cam_height",ClientSettings.VEH_CAM_OPTIONS);
        numbers.put("ped_cam_zoom",ClientSettings.PED_ZOOM_OPTIONS);
        numbers.put("radio_station",ClientSettings.RADIO_STATION_OPTIONS);
        strings.put("aspect_ratio",ClientSettings.ASPECT_RATIOS);
        strings.put("voice_mic_mode",ClientSettings.VOICE_MIC_MODES);
        strings.put("crosshair_style",ClientSettings.CROSSHAIR_STYLES);
        strings.put("font_family",ClientSettings.FONT_FAMILIES);
        strings.put("screenshot_mode",ClientSettings.SCREENSHOT_MODES);
        strings.put("charset",ClientSettings.CHARSETS);
    }
    private static void range(int min,int max,int step,String... keys) {
        for(String key:keys)ranges.put(key,new int[]{min,max,step});
    }
    static int count(){return FLAGS.size()+ranges.size()+numbers.size()+strings.size();}

    static Object checked(String key,Object raw) {
        if(FLAGS.contains(key)&&raw instanceof Boolean)return raw;
        if(raw instanceof Integer) {
            int value=(Integer)raw;
            int[] r=ranges.get(key);
            if(r!=null&&value>=r[0]&&value<=r[1]&&(value-r[0])%r[2]==0){
                if("font_size".equals(key))return Float.valueOf(value);
                return raw;
            }
            IntOption[] choices=numbers.get(key);
            if(choices!=null)for(IntOption choice:choices)if(choice.value==value)return raw;
        }
        StringOption[] choices=strings.get(key);
        if(raw instanceof String&&choices!=null)
            for(StringOption choice:choices)if(choice.id.equals(raw))return raw;
        throw new IllegalArgumentException("Unsupported setting or value");
    }
    static boolean sameValue(Object expected,Object actual) {
        if(expected instanceof Number && actual instanceof Number)
            return ((Number)expected).doubleValue()==((Number)actual).doubleValue();
        return Objects.equals(expected,actual);
    }
    static Map<String,Object> read(ClientSettings c) {
        Map<String,Object> result=new LinkedHashMap<>();
        for(String k:FLAGS)result.put(k,c.getBoolean(k));
        for(String k:ranges.keySet())result.put(k,c.getInt(k));
        result.put("font_size",c.getFloat("font_size"));
        for(String k:numbers.keySet())result.put(k,c.getInt(k));
        for(String k:strings.keySet())result.put(k,c.getString(k));
        return result;
    }
    static JSONObject describe(ClientSettings c)throws Exception{
        JSONObject limits=new JSONObject(),options=new JSONObject();
        for(Map.Entry<String,int[]> entry:ranges.entrySet()){
            int[] r=entry.getValue();
            limits.put(entry.getKey(),new JSONObject().put("min",r[0]).put("max",r[1]).put("step",r[2]));
        }
        for(Map.Entry<String,IntOption[]> entry:numbers.entrySet()){
            JSONArray list=new JSONArray();
            for(IntOption o:entry.getValue())list.put(new JSONObject().put("value",o.value)
                .put("label",ClientSettings.labelForIntOption(entry.getValue(),o.value)));
            options.put(entry.getKey(),list);
        }
        for(Map.Entry<String,StringOption[]> entry:strings.entrySet()){
            JSONArray list=new JSONArray();
            for(StringOption o:entry.getValue())list.put(new JSONObject().put("value",o.id)
                .put("label",ClientSettings.labelForStringOption(entry.getValue(),o.id)));
            options.put(entry.getKey(),list);
        }
        return new JSONObject().put("values",new JSONObject(read(c))).put("ranges",limits).put("options",options);
    }
}
