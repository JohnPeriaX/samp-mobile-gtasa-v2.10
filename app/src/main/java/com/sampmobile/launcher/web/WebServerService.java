package com.sampmobile.launcher.web;
import android.app.Activity;
import com.sampmobile.launcher.BuildConfig;
import com.sampmobile.launcher.utils.*;
import org.json.*;
import java.util.*;
/** Typed bridge API, independent of classic UI. */
final class WebServerService implements AutoCloseable {
    private final Activity activity;
    private final WebServerRepository repository;
    private String activeCharset;
    WebServerService(Activity activity){this.activity=activity;repository=new WebServerRepository(activity);repository.start();activeCharset=ClientSettings.getCharsetForLauncher(activity);}
    /**
     * Re-decodes the server list when Settings saved a different server encoding.
     * Runs on the main thread; returns true when an encoding change was applied.
     */
    public boolean webOnSettingsSaved(){
        String next=ClientSettings.getCharsetForLauncher(activity);
        if(next.equalsIgnoreCase(activeCharset))return false;
        activeCharset=next;
        repository.onEncodingChanged();
        return true;
    }
    private void favoritesChanged(){
        repository.invalidateLocalCache(WebServerRepository.MODE_FAVORITES);
        if(repository.getMode()==WebServerRepository.MODE_FAVORITES)repository.refresh();
    }
    @Override public void close(){repository.close();}
    private ServerModel findWebServer(String key) {
        return repository.find(key);
    }

    public boolean webHasServer(String key) { return findWebServer(key) != null; }
    /** Capture an immutable-enough row copy on the WebView UI thread before network detail work. */
    public ServerModel webServerSnapshot(String key) {
        ServerModel source=findWebServer(key);
        if(source==null)return null;
        ServerModel copy=new ServerModel(source.server_name,source.server_host,source.server_port,
                source.server_password,source.server_gamemode,source.server_players,
                source.server_maxplayers,source.server_language);
        copy.server_ping=source.server_ping;
        copy.server_country=source.server_country;
        copy.server_website=source.server_website;
        copy.server_discord=source.server_discord;
        copy.is_omp=source.is_omp;
        copy.ping_queried=source.ping_queried;
        return copy;
    }
    public boolean webPasswordRequired(String key, boolean saved) {
        ServerModel row=findWebServer(key);
        if(row==null)throw new IllegalArgumentException("Server no longer available");
        return com.sampmobile.launcher.web.WebServerActions.passwordRequired(row,saved);
    }

    public void webPrepareLaunch(String kind, org.json.JSONObject args) throws Exception {
        ServerModel row=null;
        if("join".equals(kind)){
            row=findWebServer(args.getString("key"));
            if(row==null)throw new IllegalArgumentException("Server no longer available");
        } else if(!"offline".equals(kind)) throw new IllegalArgumentException("Invalid launch");
        com.sampmobile.launcher.web.WebServerActions.prepare(activity,row,args);
    }


    /**
     * Query a selected server's public player list and rules for the desktop-style detail pane.
     * This runs on WebLauncherActivity's preferences worker, never on the UI thread.
     */
    public org.json.JSONObject webServerDetails(ServerModel row) throws Exception {
        if(row==null)throw new IllegalArgumentException("Server no longer available");
        int port;
        try{port=Integer.parseInt(row.server_port);}catch(NumberFormatException e){throw new IllegalArgumentException("Invalid server port");}
        SampQuery query=null;
        try{
            query=new SampQuery(row.server_host,port,ClientSettings.getCharsetForLauncher(activity),
                    1400,row.server_language,false);
            List<String[]> players=query.getPlayers();
            List<String[]> rules=query.getRules();
            JSONArray playerRows=new JSONArray(),ruleRows=new JSONArray();
            if(players!=null)for(int i=0;i<Math.min(players.size(),256);i++){
                String[] item=players.get(i);
                if(item==null||item.length<2)continue;
                playerRows.put(new JSONObject()
                        .put("id",webText(item[0],8))
                        .put("name",webText(item[1],48))
                        .put("score",webText(item.length>2?item[2]:"",16))
                        .put("ping",webText(item.length>3?item[3]:"",16)));
            }
            if(rules!=null)for(int i=0;i<Math.min(rules.size(),128);i++){
                String[] item=rules.get(i);
                if(item==null||item.length<2)continue;
                ruleRows.put(new JSONObject()
                        .put("name",webText(item[0],64))
                        .put("value",webText(item[1],256)));
            }
            return new JSONObject()
                    .put("key",row.normalizedKey())
                    .put("country",webText(row.server_country,8))
                    .put("website",webText(row.server_website,256))
                    .put("discord",webText(row.server_discord,256))
                    .put("players",playerRows)
                    .put("rules",ruleRows);
        }finally{if(query!=null)query.close();}
    }

    public org.json.JSONObject webRequest(String method, org.json.JSONObject args) throws Exception {
        int offset = 0;
        switch (method) {
            case "snapshot":
                offset = args.optInt("offset", 0);
                if (offset < 0 || offset > 1000000) throw new IllegalArgumentException("offset");
                break;
            case "mode":
                Object mode = args.opt("mode");
                if (!(mode instanceof Integer) || (Integer)mode < 0 || (Integer)mode > 3)
                    throw new IllegalArgumentException("mode");
                repository.selectMode((Integer)mode);
                break;
            case "search":
                Object query = args.opt("query");
                if (!(query instanceof String) || ((String)query).length() > 120)
                    throw new IllegalArgumentException("query");
                repository.filter((String)query);
                break;
            case "favorite.set": {
                ServerModel row=findWebServer(args.getString("key"));
                if(row==null||!(args.opt("enabled") instanceof Boolean))throw new IllegalArgumentException("Invalid favorite");
                boolean enable=args.getBoolean("enabled");
                String address=row.address();
                if(Utils.isServerInFavorites(activity,address)!=enable){
                    if(enable)Utils.addServerToFavorites(activity,address);
                    else Utils.deleteServerFromFavorites(activity,address);
                }
                if(Utils.isServerInFavorites(activity,address)!=enable)throw new IllegalStateException("Favorite change not verified");
                favoritesChanged();break;
            }
            case "server.add": {
                String address=com.sampmobile.launcher.web.WebServerActions.normalizeAddress(args.getString("address"));
                if(!Utils.isServerInFavorites(activity,address))Utils.addServerToFavorites(activity,address);
                if(!Utils.isServerInFavorites(activity,address))throw new IllegalStateException("Favorite change not verified");
                favoritesChanged();break;
            }
            case "filters.set": {
                boolean regional=repository.getMode()==WebServerRepository.MODE_REGIONAL;
                if(!regional&&repository.getMode()!=WebServerRepository.MODE_INTERNET)throw new IllegalArgumentException("Filter mode");
                JSONArray input=args.optJSONArray("ids");
                List<ServerFilterEngine.FilterOption> allowed=regional?ServerFilterEngine.COUNTRIES:ServerFilterEngine.LANGUAGES;
                if(input==null||input.length()>allowed.size())throw new IllegalArgumentException("Invalid filters");
                Set<String> ids=new LinkedHashSet<>();
                for(int i=0;i<input.length();i++){
                    Object raw=input.get(i);
                    if(!(raw instanceof String))throw new IllegalArgumentException("Invalid filter");
                    String id=(String)raw;
                    boolean found=false;
                    for(ServerFilterEngine.FilterOption option:allowed)if(option.id.equals(id)){found=true;break;}
                    if(!found)throw new IllegalArgumentException("Invalid filter");
                    ids.add(id);
                }
                if(regional&&ids.isEmpty())throw new IllegalArgumentException("Select a region");
                String setting=regional?"regional_countries":"internet_languages",csv=ServerFilterEngine.joinIds(ids);
                ClientSettings.setSync(activity,setting,csv);
                JSONObject disk=new JSONObject(Utils.readJSONFromFile(ClientSettings.settingsFile(activity)))
                    .getJSONObject("client").getJSONObject("settings");
                if(!csv.equals(disk.optString(setting,null)))throw new IllegalStateException("Filter change not verified");
                if(regional)repository.setRegionalCountries(ids);else repository.setInternetLanguages(ids);
                break;
            }
            case "refresh": repository.refresh(); break;
            default: throw new IllegalArgumentException("method");
        }
        List<ServerModel> serverModel=repository.rows();
        int total = serverModel.size();
        offset = WebServerRepository.pageOffset(offset,total);
        if (!repository.isLoading())
            repository.onViewportVisibleRange(offset, Math.min(total-1,offset+29));
        org.json.JSONArray rows = new org.json.JSONArray();
        for (int i=offset; i<Math.min(total,offset+30); i++) {
            ServerModel row = serverModel.get(i);
            org.json.JSONObject json = new org.json.JSONObject();
            json.put("key",row.normalizedKey());
            json.put("name",webText(row.server_name,256));
            json.put("address",webText(row.address(),512));
            json.put("mode",webText(row.server_gamemode,128));
            json.put("players",webText(row.server_players,16));
            json.put("capacity",webText(row.server_maxplayers,16));
            json.put("ping",webText(row.server_ping,16));
            json.put("language",webText(row.server_language,64));
            json.put("country",webText(row.server_country,8));
            json.put("website",webText(row.server_website,256));
            json.put("locked","1".equals(row.server_password));
            json.put("favorite",Utils.isServerInFavorites(activity,row.address()));
            json.put("isOmp",row.is_omp);
            json.put("queried",row.ping_queried);
            rows.put(json);
        }
        org.json.JSONObject data = new org.json.JSONObject();
        data.put("nickname",webText(ClientSettings.loadLauncher(activity).getString("nick_name"),24));
        data.put("version",BuildConfig.VERSION_NAME);
        data.put("language",LocaleManager.currentLanguage(activity));
        data.put("mode",repository.getMode());
        data.put("total",total);
        data.put("offset",offset);
        data.put("loading",repository.isLoading());
        data.put("query",repository.getQuery());
        data.put("rows",rows);
        JSONArray filters=new JSONArray(),selected=new JSONArray();
        boolean regional=repository.getMode()==WebServerRepository.MODE_REGIONAL;
        if(regional||repository.getMode()==WebServerRepository.MODE_INTERNET){
            for(ServerFilterEngine.FilterOption o:regional?ServerFilterEngine.COUNTRIES:ServerFilterEngine.LANGUAGES)
                filters.put(new JSONObject().put("id",o.id).put("en",o.enName).put("zh",o.zhName)
                    .put("count",regional?repository.countServersForCountry(o.id):repository.countServersForLanguage(o.id)));
            for(String id:regional?repository.getRegionalCountries():repository.getInternetLanguages())selected.put(id);
        }
        data.put("filters",filters);data.put("selectedFilters",selected);
        return data;
    }

    private static String webText(String value, int max) {
        if (value == null) return "";
        return value.length() > max ? value.substring(0,max) : value;
    }

}
