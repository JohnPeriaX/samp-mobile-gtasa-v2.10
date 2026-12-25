package com.sampmobile.launcher.web;

import android.content.Context;
import com.sampmobile.launcher.utils.ClientSettings;
import com.sampmobile.launcher.utils.ServerJoinProfileStore;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.Arrays;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

final class WebPreferences {
    private static final List<String> VERSIONS=Arrays.asList(ClientSettings.SAMP_VER_037,ClientSettings.SAMP_VER_037_R5,ClientSettings.SAMP_VER_03DL_R1);
    static boolean validNick(String nick){return nick!=null&&!nick.trim().isEmpty()&&nick.length()<=24&&!nick.chars().anyMatch(Character::isISOControl);}
    static boolean validVersion(String version){return VERSIONS.contains(version);}
    static JSONObject profile(Context context,String serverKey) throws Exception {
        ClientSettings c=ClientSettings.loadLauncher(context);
        ServerJoinProfileStore store=ServerJoinProfileStore.get(context);
        String fallback=c.getString("nick_name");
        JSONObject out=new JSONObject();
        out.put("nickname",serverKey==null?store.getDefaultNickname(fallback):store.resolveNicknameForServer(serverKey,fallback));
        out.put("history",new JSONArray(store.getNicknameHistory(fallback)));
        String version=c.getString("samp_version");
        out.put("version",validVersion(version)?version:VERSIONS.get(0));
        out.put("versions",new JSONArray(VERSIONS));
        out.put("savedPassword",serverKey!=null&&!store.getSavedPassword(serverKey).isEmpty());
        return out;
    }
        static JSONObject settings(Context context) throws Exception {
        return WebSettingRules.describe(ClientSettings.loadLauncher(context));
    }
    static JSONObject save(Context context,JSONObject args) throws Exception {
        JSONObject updates=args.optJSONObject("values"),base=args.optJSONObject("base");
        if(updates==null||updates.length()==0||updates.length()>WebSettingRules.count()
                ||base==null||updates.length()!=base.length())throw new IllegalArgumentException("Invalid settings batch");
        Map<String,Object> checked=new LinkedHashMap<>();
        java.util.Iterator<String> it=updates.keys();
        while(it.hasNext()){
            String key=it.next();
            checked.put(key,WebSettingRules.checked(key,updates.get(key)));
        }
        // A changed setting must still match the value shown when the draft was opened.
        readSettingsFile(context);
        Map<String,Object> current=WebSettingRules.read(ClientSettings.reloadLauncher(context));
        for(String key:checked.keySet())
            if(!WebSettingRules.sameValue(current.get(key),base.opt(key)))
                throw new IllegalStateException("Settings changed on disk. Reload before saving.");
        // The in-game font follows the server encoding; keep both in one batch so a
        // client that only sends "charset" still lands on a matching font. A player who
        // picked the custom font keeps it.
        if(checked.containsKey("charset")&&!checked.containsKey("font_family")
                &&!com.sampmobile.launcher.utils.EncodingFontPolicy.isCustomFont(
                        current.get("font_family")==null?null:String.valueOf(current.get("font_family")))){
            Object mapped=WebSettingRules.checked("font_family",
                    com.sampmobile.launcher.utils.EncodingFontPolicy.fontForCharset((String)checked.get("charset")));
            checked.put("font_family",mapped);
        }
        ClientSettings.updateBatchSync(context,checked);
        try{
            JSONObject disk=readSettingsFile(context);
            ClientSettings saved=ClientSettings.readGameSnapshot(context);
            Map<String,Object> actual=WebSettingRules.read(saved);
            for(Map.Entry<String,Object> e:checked.entrySet()){
                if(!WebSettingRules.sameValue(e.getValue(),disk.opt(e.getKey()))||
                   !WebSettingRules.sameValue(e.getValue(),actual.get(e.getKey())))
                    throw new IllegalStateException("Settings could not be verified. Reload before retrying.");
            }
            return WebSettingRules.describe(saved);
        }catch(Exception e){
            ClientSettings.reloadLauncher(context);
            throw e;
        }
    }
private static JSONObject readSettingsFile(Context context) throws Exception {
        java.io.File file=ClientSettings.settingsFile(context);
        if(file==null||!file.isFile())throw new IllegalStateException("settings missing");
        return new JSONObject(com.sampmobile.launcher.utils.Utils.readJSONFromFile(file))
            .getJSONObject("client").getJSONObject("settings");
    }
    static JSONObject saveProfile(Context context,JSONObject args) throws Exception {
        Object raw=args.opt("nickname");
        if(!(raw instanceof String)||!validNick((String)raw))throw new IllegalArgumentException("nickname");
        String nick=((String)raw).trim();
        ClientSettings.setSync(context,"nick_name",nick);
        ServerJoinProfileStore.updateDefaultNickname(context,nick,true);
        if(!nick.equals(readSettingsFile(context).optString("nick_name"))
            || !nick.equals(ServerJoinProfileStore.loadFromFile(ServerJoinProfileStore.storeFile(context)).getDefaultNickname("")))
            throw new IllegalStateException("write not verified");
        return profile(context,null);
    }
}
