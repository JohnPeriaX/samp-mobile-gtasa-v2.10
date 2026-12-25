package com.sampmobile.launcher.web;

import android.content.Context;
import com.sampmobile.launcher.utils.*;
import org.json.JSONObject;
import java.util.Locale;
import java.util.List;

/** Web-owned launch forms, with authoritative Android validation and existing storage. */
public final class WebServerActions {
    private WebServerActions() {}
    public static String normalizeAddress(String raw) {
        if(raw==null||raw.length()>260)throw new IllegalArgumentException("Invalid server address");
        String value=raw.trim().toLowerCase(Locale.US);
        String[] parts=value.split(":",-1);
        if(parts.length>2||parts[0].length()>253||parts[0].isEmpty())
            throw new IllegalArgumentException("Invalid server address");
        String host=parts[0];
        for(String label:host.split("[.]",-1))
            if(!label.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"))
                throw new IllegalArgumentException("Invalid server address");
        if(host.matches("[0-9.]+")){
            String[] octets=host.split("[.]",-1);
            if(octets.length!=4)throw new IllegalArgumentException("Invalid IPv4 address");
            for(String octet:octets)if(octet.length()>3||Integer.parseInt(octet)>255)throw new IllegalArgumentException("Invalid IPv4 address");
        }
        if(parts.length==2&&!parts[1].matches("[0-9]{1,5}"))throw new IllegalArgumentException("Invalid port");
        int port=parts.length==2?Integer.parseInt(parts[1]):7777;
        if(port<1||port>65535)throw new IllegalArgumentException("Invalid port");
        return host+":"+port;
    }
    public static boolean passwordRequired(ServerModel row,boolean saved){
        return "1".equals(row.server_password)||(!row.ping_queried&&saved);
    }
    public static void checkData(Context c){
        List<String> missing=GameDataImporter.findMissingCoreFiles(c.getExternalFilesDir(null));
        if(!missing.isEmpty())throw new IllegalStateException("Game files missing. Open Game files to install data.");
    }
    private static JSONObject diskClient(Context c) throws Exception {
        java.io.File file=ClientSettings.settingsFile(c);
        if(file==null||!file.isFile())throw new IllegalStateException("Launch settings not verified");
        return new JSONObject(Utils.readJSONFromFile(file)).getJSONObject("client");
    }
    public static void prepare(android.app.Activity c,ServerModel row,JSONObject args) throws Exception {
        if(!Boolean.TRUE.equals(args.opt("confirmed")))throw new IllegalArgumentException("Confirmation required");
        checkData(c);
        if(row==null){ClientSettings.prepareOfflineLaunch(c);
            if(!Boolean.TRUE.equals(diskClient(c).getJSONObject("settings").opt("offline_mode")))throw new IllegalStateException("Launch settings not verified");
            return;}
        if(!Utils.isOnline(c))throw new IllegalStateException("No internet connection");
        Object nickArg=args.opt("nickname"),versionArg=args.opt("version"),passArg=args.opt("password");
        if(!(nickArg instanceof String)||!(versionArg instanceof String)||!WebPreferences.validNick((String)nickArg)||!WebPreferences.validVersion((String)versionArg))
            throw new IllegalArgumentException("Invalid nickname or version");
        String nick=((String)nickArg).trim(),version=(String)versionArg;
        if(passArg!=null&&(!(passArg instanceof String)||((String)passArg).length()>256))throw new IllegalArgumentException("Invalid password");
        String address=normalizeAddress(row.address());
        int port=Integer.parseInt(address.substring(address.lastIndexOf(':')+1));
        ServerJoinProfileStore store=ServerJoinProfileStore.get(c);
        String key=ServerJoinProfileStore.normalizeServerKey(row.server_host,row.server_port);
        String saved=store.getSavedPassword(key);
        boolean required=passwordRequired(row,!saved.isEmpty());
        boolean useSaved=Boolean.TRUE.equals(args.opt("useSavedPassword"));
        String password=required?(useSaved?saved:passArg==null?"":(String)passArg):"";
        if(required&&password.isEmpty())throw new IllegalArgumentException("Server password required");
        ClientSettings.prepareOnlineLaunch(c,row.server_host,port,password,nick,version);
        JSONObject disk=diskClient(c),settings=disk.getJSONObject("settings"),target=disk.getJSONObject("server");
        if(!Boolean.FALSE.equals(settings.opt("offline_mode"))||!row.server_host.equals(target.opt("host"))||port!=target.getInt("port")||
            !nick.equals(settings.opt("nick_name"))||!version.equals(settings.opt("samp_version"))||!password.equals(target.opt("password")))
            throw new IllegalStateException("Launch settings not verified");
        ServerJoinProfileStore.recordJoinAndSave(c,row.server_host,port,nick,required,password);
        Utils.addServerToRecent(c,row.address());
    }
}
