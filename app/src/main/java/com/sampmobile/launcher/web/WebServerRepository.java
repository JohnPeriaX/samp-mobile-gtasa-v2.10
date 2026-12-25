package com.sampmobile.launcher.web;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.sampmobile.launcher.R;
import com.sampmobile.launcher.utils.*;
import org.json.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** Headless server directory for the Web launcher. Main-thread state; worker network I/O.
 * Ported from the existing ServerAdapter; classic build retains its original adapter.
 */
final class WebServerRepository implements AutoCloseable {
    public static final int MODE_FAVORITES = 0;
    public static final int MODE_REGIONAL = 1;
    public static final int MODE_INTERNET = 2;
    public static final int MODE_RECENT = 3;

    private static final int QUERY_POOL_SIZE = 8;
    private static final int LOCAL_QUERY_ATTEMPTS = 2;
    private static final int INITIAL_VIEWPORT_PING_BATCH = 32;
    private static final int MAX_ENCODING_RECOVERY_PROBES = 36;
    private static final long DIRECTORY_UI_CACHE_TTL_MS = 60_000L;
    private static final long UI_PING_BATCH_MS = 96L;
    private final List<ServerModel> allServers = new ArrayList<>();
    private final Map<Integer, List<ServerModel>> listCache = new HashMap<>();
    private final Set<String> regionalCountries = new LinkedHashSet<>();
    private final Set<String> internetLanguages = new LinkedHashSet<>();
    private final Set<String> queuedPings = Collections.synchronizedSet(new HashSet<>());

    private int activeCountryMask = 0;
    private int activeLangMask = 0;
    private final int[] countryCounts = new int[ServerFilterEngine.COUNTRIES.size()];
    private final int[] langCounts = new int[ServerFilterEngine.LANGUAGES.size()];
    private int verifiedDirectoryCount = 0;
    private long directoryLoadedAtMs = 0L;
    private boolean favoritesLoaded = false;
    private boolean recentLoaded = false;

    private final Context context;
    private final List<ServerModel> serverModel=new ArrayList<>();
    private final Handler uiHandler=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor ioExecutor=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>(1));
    private final ThreadPoolExecutor queryPool=new ThreadPoolExecutor(QUERY_POOL_SIZE,QUERY_POOL_SIZE,0L,
        TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>(256));
    private volatile int generation;
    private volatile boolean closed;
    private int mode=MODE_FAVORITES;
    private String filterQuery="";
    private boolean loading=true;
    private boolean pendingStructureRefresh;
    private final Runnable flushPendingPingsRunnable=()->{
        if(closed)return;
        if(pendingStructureRefresh){if(isDirectoryMode(mode))recomputeDirectoryStats();applyFilters();}
        pendingStructureRefresh=false;
    };
    WebServerRepository(Context context){
        this.context=context.getApplicationContext();
        ClientSettings settings=ClientSettings.loadLauncher(context);
        Set<String> regions=ServerFilterEngine.parseCsvIds(settings.getString("regional_countries"),ServerFilterEngine.COUNTRIES,true);
        if(regions.isEmpty())regions.add(LocaleManager.detectDeviceCountry(context));
        setRegionalCountries(regions);
        setInternetLanguages(ServerFilterEngine.parseCsvIds(settings.getString("internet_languages"),ServerFilterEngine.LANGUAGES,false));
    }
    void start(){refresh();}
    boolean isLoading(){return loading;}
    String getQuery(){return filterQuery;}
    List<ServerModel> rows(){return serverModel;}
    static int pageOffset(int requested,int total){
        if(requested<0||requested>1000000)throw new IllegalArgumentException("offset");
        return Math.min(requested/30,Math.max(0,total-1)/30)*30;
    }
    ServerModel find(String key){
        if(loading||key==null||key.length()>512)return null;
        for(ServerModel row:serverModel)if(key.equals(row.normalizedKey()))return row;
        return null;
    }
    private static boolean isDirectoryMode(int m){return m==MODE_REGIONAL||m==MODE_INTERNET;}
    private static String searchText(String s){return s==null?"":s.toLowerCase(Locale.US);}
    private void invalidateWork(){
        generation++;ioExecutor.getQueue().clear();queryPool.getQueue().clear();queuedPings.clear();
        uiHandler.removeCallbacks(flushPendingPingsRunnable);pendingStructureRefresh=false;
    }
    private boolean submitQuery(ServerModel model,boolean dir,int gen){
        if(closed||gen!=generation)return false;
        try{queryPool.execute(()->queryServer(model,dir,gen));return true;}
        catch(RejectedExecutionException e){return false;}
    }
    private void scheduleLocalViewportQueries(int from,int to,int gen){
        for(int i=Math.max(0,from);i<=Math.min(to,serverModel.size()-1);i++){
            ServerModel row=serverModel.get(i);if(row.ping_queried)continue;
            String key=row.normalizedKey();if(!queuedPings.add(key))continue;
            if(!submitQuery(row,false,gen))queuedPings.remove(key);
        }
    }
    private void schedulePingUiUpdate(ServerModel model,boolean structureChanged){
        if((structureChanged||!filterQuery.isEmpty())&&!pendingStructureRefresh){
            pendingStructureRefresh=true;
            uiHandler.postDelayed(flushPendingPingsRunnable,UI_PING_BATCH_MS);
        }
    }
    void refresh(){
        if(closed)return;
        invalidateWork();
        for(ServerModel s:allServers)s.ping_queried=false;
        loadAndQuery(true);
    }
    /**
     * The server encoding changed in Settings: every decoded name/gamemode/language is now
     * stale. Re-query the rows already on screen with the new charset instead of refetching
     * the whole directory or waiting for an app restart.
     */
    void onEncodingChanged(){
        if(closed)return;
        ServerListFetcher.invalidateDirectoryCache();
        if(allServers.isEmpty()){
            // Nothing loaded yet (directory still fetching): a normal refresh decodes with the new charset.
            refresh();
            return;
        }
        invalidateWork();
        listCache.clear();
        favoritesLoaded=false;
        recentLoaded=false;
        directoryLoadedAtMs=0L;
        boolean dirMode=isDirectoryMode(mode);
        String placeholder=context.getString(R.string.loading);
        for(ServerModel s:allServers){
            s.ping_queried=false;
            s.unverified_candidate=false;
            s.needs_encoding_refresh=false;
            s.server_ping="-";
            if(!dirMode){
                // Local rows only carry placeholders until queried; clear stale decodes right away.
                s.server_name=placeholder;
                s.server_gamemode="-";
                s.server_players="0";
                s.server_maxplayers="0";
                s.server_language="";
            }
        }
        loading=false;
        applyFilters();
        if(dirMode){
            scheduleDirectoryViewportQueries(0, INITIAL_VIEWPORT_PING_BATCH - 1, generation);
            scheduleDiscovery(generation);
        }else{
            scheduleLocalViewportQueries(0, INITIAL_VIEWPORT_PING_BATCH - 1, generation);
        }
    }
    @Override public void close(){
        if(closed)return;closed=true;invalidateWork();
        uiHandler.removeCallbacksAndMessages(null);
        ioExecutor.shutdownNow();queryPool.shutdownNow();
        allServers.clear();serverModel.clear();listCache.clear();
    }
    public int getMode() {
        return mode;
    }

    public boolean hasCachedDataForMode(int targetMode) {
        if (targetMode == MODE_FAVORITES && favoritesLoaded) return true;
        if (targetMode == MODE_RECENT && recentLoaded) return true;
        if (isDirectoryMode(mode) && isDirectoryMode(targetMode) && !allServers.isEmpty()) {
            return true;
        }
        int key = isDirectoryMode(targetMode) ? MODE_INTERNET : targetMode;
        List<ServerModel> c = listCache.get(key);
        return c != null && !c.isEmpty();
    }

    public void invalidateLocalCache(int targetMode) {
        if (targetMode == MODE_FAVORITES) {
            favoritesLoaded = false;
            listCache.remove(MODE_FAVORITES);
        } else if (targetMode == MODE_RECENT) {
            recentLoaded = false;
            listCache.remove(MODE_RECENT);
        }
    }

    public Set<String> getRegionalCountries() {
        return new LinkedHashSet<>(regionalCountries);
    }

    public void setRegionalCountries(Set<String> countries) {
        regionalCountries.clear();
        if (countries != null) regionalCountries.addAll(countries);
        activeCountryMask = ServerFilterEngine.buildCountryMaskForSet(regionalCountries);
        if (mode == MODE_REGIONAL) {
            applyFilters();
            scheduleDirectoryViewportQueries(0, INITIAL_VIEWPORT_PING_BATCH - 1, generation);
        }
    }

    public Set<String> getInternetLanguages() {
        return new LinkedHashSet<>(internetLanguages);
    }

    public void setInternetLanguages(Set<String> languages) {
        internetLanguages.clear();
        if (languages != null) internetLanguages.addAll(languages);
        activeLangMask = ServerFilterEngine.buildLanguageMaskForSet(internetLanguages);
        if (mode == MODE_INTERNET) {
            applyFilters();
            scheduleDirectoryViewportQueries(0, INITIAL_VIEWPORT_PING_BATCH - 1, generation);
        }
    }

    public int countVerifiedDirectoryServers() {
        return verifiedDirectoryCount;
    }

    public int countServersForCountry(String countryCode) {
        int idx = ServerFilterEngine.countryIndex(countryCode);
        return idx >= 0 ? countryCounts[idx] : 0;
    }

    public int countServersForLanguage(String langId) {
        int idx = ServerFilterEngine.languageIndex(langId);
        return idx >= 0 ? langCounts[idx] : 0;
    }

    /** Single O(N) integer bitmask pass (~0.05 ms for 1,500 servers, zero allocations). */
    private void recomputeDirectoryStats() {
        Arrays.fill(countryCounts, 0);
        Arrays.fill(langCounts, 0);
        int verified = 0;
        int nCountries = countryCounts.length;
        int nLangs = langCounts.length;
        for (int sIdx = 0, size = allServers.size(); sIdx < size; sIdx++) {
            ServerModel s = allServers.get(sIdx);
            if (s.unverified_candidate) continue;
            verified++;
            int cm = s.country_mask;
            while (cm != 0) {
                int bit = Integer.numberOfTrailingZeros(cm);
                if (bit < nCountries) countryCounts[bit]++;
                cm &= (cm - 1);
            }
            int lm = s.lang_mask;
            while (lm != 0) {
                int bit = Integer.numberOfTrailingZeros(lm);
                if (bit < nLangs) langCounts[bit]++;
                lm &= (lm - 1);
            }
        }
        verifiedDirectoryCount = verified;
    }

    public void filter(String query) {
        filterQuery = query == null ? "" : query.trim().toLowerCase(Locale.US);
        applyFilters();
        onViewportVisibleRange(0,INITIAL_VIEWPORT_PING_BATCH-1);
    }

    private void applyFilters() {
        boolean dirMode = isDirectoryMode(mode);
        boolean checkQuery = !filterQuery.isEmpty();
        serverModel.clear();
        for (int i = 0, n = allServers.size(); i < n; i++) {
            ServerModel s = allServers.get(i);
            if (dirMode && s.unverified_candidate) {
                continue;
            }
            if (mode == MODE_REGIONAL && activeCountryMask != 0 && (s.country_mask & activeCountryMask) == 0) {
                continue;
            }
            if (mode == MODE_INTERNET && activeLangMask != 0 && (s.lang_mask & activeLangMask) == 0) {
                continue;
            }
            if (checkQuery && !matchesSearchQuery(s, filterQuery)) {
                continue;
            }
            serverModel.add(s);
        }

    }

    static boolean matchesSearchQuery(ServerModel s, String q) {
        return searchText(s.server_name).contains(q)
                || searchText(s.server_host).contains(q)
                || searchText(s.server_gamemode).contains(q)
                || searchText(s.server_language).contains(q)
                || searchText(s.server_mapname).contains(q);
    }

    public void selectMode(int newMode) {
        if (newMode == mode) {
            refresh();
            return;
        }

        boolean wasDir = isDirectoryMode(mode);
        boolean nowDir = isDirectoryMode(newMode);

        // Fast path 1: Regional <-> Internet share the exact same in-memory server pool
        if (wasDir && nowDir && !allServers.isEmpty()) {
            mode = newMode;
            applyFilters();
            loading=false;
            scheduleDirectoryViewportQueries(0, INITIAL_VIEWPORT_PING_BATCH - 1, generation);
            return;
        }

        invalidateWork();
        int prevCacheKey = wasDir ? MODE_INTERNET : mode;
        listCache.put(prevCacheKey, new ArrayList<>(allServers));
        mode = newMode;

        allServers.clear();
        int cacheKey = nowDir ? MODE_INTERNET : mode;
        List<ServerModel> cached = listCache.get(cacheKey);
        if (cached != null) allServers.addAll(cached);
        if (nowDir) {
            recomputeDirectoryStats();
        }
        applyFilters();

        // Fast path 2: Directory pool was already fetched recently — render instantly without re-fetching
        if (nowDir && !allServers.isEmpty()
                && (System.currentTimeMillis() - directoryLoadedAtMs) < DIRECTORY_UI_CACHE_TTL_MS) {
            loading=false;
            scheduleDirectoryViewportQueries(0, INITIAL_VIEWPORT_PING_BATCH - 1, generation);
            return;
        }

        // Fast path 3: Local Favorites / Recent already loaded and unchanged — instant 0ms switch
        if ((mode == MODE_FAVORITES && favoritesLoaded && cached != null)
                || (mode == MODE_RECENT && recentLoaded && cached != null)) {
            loading=false;
            scheduleLocalViewportQueries(0,INITIAL_VIEWPORT_PING_BATCH-1,generation);
            return;
        }

        loadAndQuery(false);
    }

    /** Enqueues UDP info/ping queries for visible rows as the user scrolls through large lists. */
    public void onViewportVisibleRange(int firstVisible, int lastVisible) {
        if (closed) return;
        if(serverModel.isEmpty()){if(isDirectoryMode(mode))scheduleDiscovery(generation);return;}
        int from = Math.max(0, firstVisible - 4);
        int to = Math.min(serverModel.size() - 1, Math.max(firstVisible, lastVisible) + 10);
        if(isDirectoryMode(mode)){
            scheduleDirectoryViewportQueries(from,to,generation);
            scheduleDiscovery(generation);
        }else scheduleLocalViewportQueries(from,to,generation);
    }

    private void scheduleDiscovery(int gen){
        if(closed||gen!=generation||loading)return;
        int recovery=0;
        for(ServerModel model:allServers){
            if(queryPool.getQueue().size()>=128)break;
            if(model.unverified_candidate)enqueueDirectoryQuery(model,gen);
            else if(model.needs_encoding_refresh&&recovery<MAX_ENCODING_RECOVERY_PROBES){
                recovery++;enqueueDirectoryQuery(model,gen);
            }
        }
    }
    private void scheduleDirectoryViewportQueries(int fromIdx, int toIdx, int gen) {
        if (closed || gen != generation) return;
        int end = Math.min(serverModel.size() - 1, toIdx);
        for (int i = Math.max(0, fromIdx); i <= end; i++) {
            enqueueDirectoryQuery(serverModel.get(i), gen);
        }
    }

    private void enqueueDirectoryQuery(ServerModel model, int gen) {
        if (closed || model == null || model.ping_queried) return;
        String key = model.normalizedKey();
        if (!queuedPings.add(key)) return;
        if(!submitQuery(model,true,gen))queuedPings.remove(key);
    }

    private void loadAndQuery(boolean forceNetwork) {
        final int gen = generation;
        final int listMode = mode;
        final boolean dirMode = isDirectoryMode(listMode);
        loading=true;
        ioExecutor.execute(() -> {
            if(closed||gen!=generation)return;
            List<ServerModel> parsed = dirMode
                    ? ServerListFetcher.fetchDirectory(context, forceNetwork)
                    : loadLocal(listMode);
            if (closed || gen != generation) return;

            uiHandler.post(() -> {
                if (closed) return;
                if (closed || gen != generation) return;

                int cacheKey = dirMode ? MODE_INTERNET : listMode;
                Map<String, ServerModel> oldByKey = new HashMap<>();
                for (ServerModel s : allServers) oldByKey.put(s.normalizedKey(), s);
                List<ServerModel> cached = listCache.get(cacheKey);
                if (cached != null) {
                    for (ServerModel s : cached) oldByKey.putIfAbsent(s.normalizedKey(), s);
                }

                allServers.clear();
                for (ServerModel s : parsed) {
                    ServerModel old = oldByKey.get(s.normalizedKey());
                    if (old != null && !forceNetwork) {
                        allServers.add(old);
                    } else {
                        if (old != null && !"-".equals(old.server_ping) && !dirMode) {
                            s.server_ping = old.server_ping;
                        }
                        allServers.add(s);
                    }
                }
                listCache.put(cacheKey, new ArrayList<>(allServers));
                if (dirMode) {
                    directoryLoadedAtMs = System.currentTimeMillis();
                    recomputeDirectoryStats();
                } else if (listMode == MODE_FAVORITES) {
                    favoritesLoaded = true;
                } else if (listMode == MODE_RECENT) {
                    recentLoaded = true;
                }
                applyFilters();

                loading=false;

                if (!dirMode) {
                    scheduleLocalViewportQueries(0,INITIAL_VIEWPORT_PING_BATCH-1,gen);
                } else {
                    scheduleDirectoryViewportQueries(0, INITIAL_VIEWPORT_PING_BATCH - 1, gen);
                    scheduleDiscovery(gen);
                }
            });
        });
    }

    private List<ServerModel> loadLocal(int listMode) {
        List<ServerModel> parsed = new ArrayList<>();
        try {
            File extDir = context.getExternalFilesDir(null);
            if (extDir == null) return parsed;
            File serversFile = new File(extDir,
                    listMode == MODE_RECENT ? "recent.json" : "servers.json");
            String jsonString = (serversFile.exists() && serversFile.length() > 0)
                    ? Utils.readJSONFromFile(serversFile) : "{\"servers\":[]}";
            JSONObject json = new JSONObject(jsonString);
            JSONArray serversArray = json.getJSONArray("servers");

            for (int i = 0; i < serversArray.length(); i++) {
                JSONObject serverJson = serversArray.getJSONObject(i);
                String host = serverJson.getString("host");
                String port = serverJson.getString("port");

                ServerModel model = new ServerModel(context.getString(R.string.loading), host, port, "0", "-", "0", "0", "-");
                model.server_discord = optStr(serverJson, "discord");
                model.server_website = optStr(serverJson, "website");
                parsed.add(model);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return parsed;
    }

    private static String optStr(JSONObject j, String key) {
        String s = j.optString(key, "");
        return "null".equals(s) ? "" : s;
    }

    private void queryServer(ServerModel model, boolean directoryMode, int gen) {
        int attempts = directoryMode ? 1 : LOCAL_QUERY_ATTEMPTS;
        int timeoutMs = directoryMode ? 1200 : 2000;
        boolean done = false;
        for (int a = 0; a < attempts && !done; a++) {
            if (closed || gen != generation) return;
            done = fetchServerInfo(model, directoryMode, timeoutMs, gen);
            if (!done && a + 1 < attempts) {
                try {
                    Thread.sleep(700);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        if (!done && gen == generation) {
            uiHandler.post(() -> {
                if (closed || gen != generation) return;
                model.ping_queried = true;
                if (!directoryMode) {
                    model.server_name = context.getString(R.string.server_unreachable);
                    model.server_players = "0";
                    model.server_maxplayers = "0";
                    model.server_gamemode = "-";
                }
                model.server_ping = "-";
                schedulePingUiUpdate(model, false);
            });
        }
    }

    private boolean fetchServerInfo(ServerModel model, boolean directoryMode, int timeoutMs, int gen) {
        if (closed || gen != generation) return true;
        SampQuery sampQuery = null;
        try {
            String charset = ClientSettings.getCharsetForLauncher(context);
            sampQuery = new SampQuery(model.server_host, Integer.parseInt(model.server_port),
                    charset, timeoutMs, model.server_language, directoryMode);

            String[] infos = sampQuery.getInfo();
            if (infos == null) {
                return false;
            }

            String hostname = infos[3];
            if (hostname == null || hostname.replace(" ", "").isEmpty()) {
                return false;
            }

            long ping = sampQuery.getPing();
            String resolvedCountry = model.server_country;
            if (directoryMode && (resolvedCountry == null || resolvedCountry.isEmpty())) {
                resolvedCountry = GeoIpDatabase.get(context).lookupHost(model.server_host, true);
            }

            // Precompute updated bitmasks off the UI thread
            int nextCountryMask = model.country_mask;
            int nextLangMask = model.lang_mask;
            if (directoryMode) {
                ServerModel scratch = new ServerModel(hostname, model.server_host, model.server_port,
                        infos[0], infos[4], infos[1], infos[2], infos[5]);
                scratch.server_country = resolvedCountry != null ? resolvedCountry : "";
                scratch.server_website = model.server_website;
                scratch.server_mapname = model.server_mapname;
                ServerFilterEngine.updateMasks(scratch);
                nextCountryMask = scratch.country_mask;
                nextLangMask = scratch.lang_mask;
            }

            if (closed || gen != generation) return true;

            final String fPass = infos[0];
            final String fPlayers = infos[1];
            final String fMaxPlayers = infos[2];
            final String fName = hostname;
            final String fMode = infos[4];
            final String fLang = infos[5];
            final String fPing = ping >= 0 ? String.valueOf(ping) : "-";
            final String fCountry = resolvedCountry;
            final int fCountryMask = nextCountryMask;
            final int fLangMask = nextLangMask;

            uiHandler.post(() -> {
                if (closed || gen != generation) return;
                boolean maskOrVisibilityChanged = model.unverified_candidate
                        || model.needs_encoding_refresh
                        || model.country_mask != fCountryMask
                        || model.lang_mask != fLangMask;

                model.server_name = fName;
                model.server_password = fPass;
                model.server_gamemode = fMode;
                model.server_players = fPlayers;
                model.server_maxplayers = fMaxPlayers;
                model.server_language = fLang;
                model.server_ping = fPing;
                if (fCountry != null && !fCountry.isEmpty()) {
                    model.server_country = fCountry;
                }
                model.country_mask = fCountryMask;
                model.lang_mask = fLangMask;
                model.unverified_candidate = false;
                model.needs_encoding_refresh = false;
                model.ping_queried = true;

                schedulePingUiUpdate(model, maskOrVisibilityChanged && isDirectoryMode(mode));
            });
        } catch (Exception e) {
            return false;
        } finally {
            if (sampQuery != null) {
                sampQuery.close();
            }
        }
        return true;
    }

}
