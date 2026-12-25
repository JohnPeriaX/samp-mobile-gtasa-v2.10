package com.sampmobile.launcher.web;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceError;
import android.widget.FrameLayout;
import com.sampmobile.launcher.utils.LocaleManager;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import android.util.Base64;

/** Offline, same-origin launcher. No remote page, unrestricted file API or arbitrary commands. */
public final class WebLauncherActivity extends Activity {
    private static final String ORIGIN = "https://launcher.local";
    private static final String ENTRY = ORIGIN + "/index.html";
    private WebView web;
    private WebServerService servers;
    private boolean gameRunning,gamePaused;
    @Override protected void attachBaseContext(android.content.Context base){
        super.attachBaseContext(LocaleManager.wrap(base));
    }
    private void releaseServers(){if(servers!=null){servers.close();servers=null;}}
    private void requireGameStopped(){
        android.app.ActivityManager manager=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
        java.util.List<android.app.ActivityManager.RunningAppProcessInfo> processes=manager==null?null:manager.getRunningAppProcesses();
        if(processes==null)throw new IllegalStateException("Game process state unavailable");
        for(android.app.ActivityManager.RunningAppProcessInfo process:processes)
            if((getPackageName()+":game").equals(process.processName))throw new IllegalStateException("Close the running game before starting another session");
    }
    private boolean active, closing;
    private int lastRequest;
    private boolean readyRequested;
    private final java.util.concurrent.ExecutorService preferences = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService serverDetailsExecutor = java.util.concurrent.Executors.newFixedThreadPool(2);
    private boolean saving;
    private final WebMods mods=new WebMods();
    private final WebGallery gallery=new WebGallery();
    private static final int PICK_GAME_ZIP=711,PICK_MOD_FILE=712,PICK_MUSIC=713,PICK_SAVE=714;
    private int pendingMusicId,pendingSaveId,pendingSaveSlot;
    private String modPickGroup;
    private String modState="idle",modMessage="";
    private JSONObject modStatus()throws Exception{
        return new JSONObject().put("state",modState).put("message",modMessage);
    }
    private void receiveMod(int resultCode,Intent data){
        String group=modPickGroup;modPickGroup=null;
        if(closing||group==null||resultCode!=RESULT_OK||data==null||data.getData()==null||
            !"content".equals(data.getData().getScheme())){
            saving=false;modState="cancelled";modMessage="No document selected";return;
        }
        Uri uri=data.getData();modState="running";modMessage="";
        preferences.execute(()->{
            String state="complete",message="Imported. Review loader status before starting the game.";
            try{requireGameStopped();WebModFiles.install(getApplicationContext(),group,uri,this::requireGameStopped);}
            catch(Exception e){state="error";message="Import failed: "+(e instanceof java.io.IOException||e instanceof IllegalStateException?e.getMessage():"File not verified");}
            final String result=state,info=message;
            runOnUiThread(()->{saving=false;modState=result;modMessage=info;});
        });
    }
    private volatile String importState="idle";
    private volatile int importPercent=-1, importFiles=0;
    private volatile String importMessage="";
    private final java.util.concurrent.atomic.AtomicBoolean importCancelled=new java.util.concurrent.atomic.AtomicBoolean();
    private JSONObject importStatus() throws Exception{
        return new JSONObject().put("state",importState).put("percent",importPercent).put("files",importFiles)
            .put("message",importMessage).put("bundled",com.sampmobile.launcher.utils.BundledGamedata.isPresent(this));
    }
    private void startImport(Uri uri){
        saving=true;importState="running";importPercent=-1;importFiles=0;importMessage="";importCancelled.set(false);
        preferences.execute(()->{
            try{
                java.io.File dir=getExternalFilesDir(null);
                if(dir==null)throw new java.io.IOException("Storage unavailable");
                com.sampmobile.launcher.utils.GameDataImporter.ProgressListener progress=(percent,files,path)->{importPercent=percent;importFiles=files;};
                com.sampmobile.launcher.utils.GameDataImporter.ImportResult r;
                if(uri!=null)r=com.sampmobile.launcher.utils.GameDataImporter.importFromUri(getApplicationContext(),uri,dir,progress,importCancelled);
                else{
                    com.sampmobile.launcher.utils.BundledGamedata.Info info=com.sampmobile.launcher.utils.BundledGamedata.inspect(this);
                    if(!info.present)throw new java.io.IOException("No bundled game data");
                    java.io.File probe=dir.exists()?dir:dir.getParentFile();
                    if(info.uncompressedBytes>0 && (probe==null||probe.getUsableSpace()<info.uncompressedBytes+200L*1024*1024))
                        throw new java.io.IOException("Insufficient storage");
                    try(java.io.InputStream input=com.sampmobile.launcher.utils.BundledGamedata.openBundle(this)){
                        r=com.sampmobile.launcher.utils.GameDataImporter.importFromStream(input,info.zipBytes,dir,progress,importCancelled);
                    }
                }
                importFiles=r.extractedFiles;
                importMessage=r.cancelled?"Import cancelled; verify files before playing":r.ready?"Import finished; verify files":"Import finished; core files still missing";
                importState=r.cancelled?"cancelled":r.ready?"complete":"incomplete";
                if(r.ready)importPercent=100;
            }catch(Exception e){importMessage="Import failed; verify files before retrying";importState="error";}
            finally{runOnUiThread(()->saving=false);}
        });
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==PICK_MOD_FILE){receiveMod(resultCode,data);return;}
        if(requestCode==PICK_MUSIC){receiveMusic(resultCode,data);return;}
        if(requestCode==PICK_SAVE){receiveSave(resultCode,data);return;}
        if(requestCode!=PICK_GAME_ZIP)return;
        if(closing){saving=false;importState="cancelled";return;}
        if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null&&"content".equals(data.getData().getScheme())){
            startImport(data.getData());
        }else{saving=false;importMessage="No ZIP selected";importState="cancelled";}
    }
    private void receiveMusic(int resultCode,Intent data){
        final int requestId=pendingMusicId;pendingMusicId=0;
        final JSONObject emptyTracks=new JSONObject();
        try{emptyTracks.put("tracks",new org.json.JSONArray());}catch(Exception ignored){}
        if(closing||resultCode!=RESULT_OK||data==null){
            saving=false;reply(requestId,true,emptyTracks,"");return;
        }
        final java.util.List<Uri> uris=new java.util.ArrayList<>();
        if(data.getClipData()!=null){
            for(int i=0;i<data.getClipData().getItemCount();i++){
                Uri uri=data.getClipData().getItemAt(i).getUri();
                if(uri!=null&&"content".equals(uri.getScheme()))uris.add(uri);
            }
        } else if(data.getData()!=null&&"content".equals(data.getData().getScheme())){
            uris.add(data.getData());
        }
        if(uris.isEmpty()){
            saving=false;reply(requestId,true,emptyTracks,"");return;
        }
        preferences.execute(()->{
            try{
                org.json.JSONArray tracks=new org.json.JSONArray();
                for(Uri uri:uris)tracks.put(WebShell.musicRead(getApplicationContext(),uri));
                final JSONObject payload=new JSONObject();
                payload.put("tracks",tracks);
                runOnUiThread(()->{saving=false;if(!closing)reply(requestId,true,payload,"");});
            }catch(Exception error){
                runOnUiThread(()->{saving=false;if(!closing)reply(requestId,false,JSONObject.NULL,"Could not read audio file");});
            }
        });
    }
    private void receiveSave(int resultCode,Intent data){
        final int requestId=pendingSaveId;pendingSaveId=0;
        final int slot=pendingSaveSlot;pendingSaveSlot=0;
        if(closing||resultCode!=RESULT_OK||data==null||data.getData()==null||
            !"content".equals(data.getData().getScheme())){
            final JSONObject cancelled=new JSONObject();
            try{cancelled.put("ok",false);}catch(Exception ignored){}
            saving=false;reply(requestId,true,cancelled,"");
            return;
        }
        final Uri uri=data.getData();
        preferences.execute(()->{
            try{
                JSONObject result=WebShell.savesImport(getApplicationContext(),slot,uri);
                runOnUiThread(()->{saving=false;if(!closing)reply(requestId,true,result,"");});
            }catch(Exception error){
                runOnUiThread(()->{saving=false;if(!closing)reply(requestId,false,JSONObject.NULL,"Could not import save");});
            }
        });
    }
    private FrameLayout container;
    private android.widget.LinearLayout loading;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable loadTimeout = () -> fallback("Web launcher took too long to load");

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        initializeWeb();
    }
    private void initializeWeb(){
        closing=false;readyRequested=false;lastRequest=0;
        com.sampmobile.launcher.utils.ClientSettings.ensureExists(this);
        servers=new WebServerService(this);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(),true);
        androidx.core.view.WindowInsetsControllerCompat bars =
                new androidx.core.view.WindowInsetsControllerCompat(getWindow(),getWindow().getDecorView());
        bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        bars.setSystemBarsBehavior(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        web = new WebView(this);
        web.setBackgroundColor(0xff0b0d10);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) { return true; }
            @Override public boolean shouldOverrideUrlLoading(WebView view,String url) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request) {
                return local(request.getUrl(),request.getMethod());
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest request,WebResourceError error) {
                if(request.isForMainFrame()) fallback("Web page unavailable");
            }
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail) {
                android.util.Log.w("WebLauncher","Renderer gone; crashed="+detail.didCrash());
                fallback("Web renderer unavailable");
                return true;
            }
        });
        web.setDownloadListener((url,agent,disposition,mime,length)->{});
        web.addJavascriptInterface(new Bridge(),"NativeLauncher");
        container = new FrameLayout(this);
        container.addView(web,new FrameLayout.LayoutParams(-1,-1));
        loading = new android.widget.LinearLayout(this);
        loading.setOrientation(android.widget.LinearLayout.VERTICAL);
        loading.setGravity(android.view.Gravity.CENTER);
        loading.setBackgroundColor(0xff0b0d10);
        android.widget.TextView title = new android.widget.TextView(this);
        title.setText("SA-MP MOBILE");
        title.setTextColor(0xfff2f0eb);
        title.setTextSize(24);
        title.setTypeface(null,android.graphics.Typeface.BOLD);
        loading.addView(title);
        android.widget.ProgressBar spinner=new android.widget.ProgressBar(this);
        loading.addView(spinner);
        android.widget.TextView message=new android.widget.TextView(this);
        message.setText("Opening launcher...");
        message.setTextColor(0xffaeb2bb);
        loading.addView(message);
        android.widget.Button nativeButton=new android.widget.Button(this);
        nativeButton.setText("Retry");
        nativeButton.setOnClickListener(v->fallback("Restart Web launcher"));
        loading.addView(nativeButton);
        container.addView(loading,new FrameLayout.LayoutParams(-1,-1));
        setContentView(container);
        ui.postDelayed(loadTimeout,15000);
        web.loadUrl(ENTRY);
    }

    private WebResourceResponse local(Uri uri,String method) {
        String path=uri.getEncodedPath();
        if (!"GET".equals(method) || !"https".equals(uri.getScheme())
                || !"launcher.local".equals(uri.getHost()) || uri.getPort()!=-1
                || uri.getUserInfo()!=null || uri.getQuery()!=null || path==null
                || !path.matches("/(?:index[.]html|assets/[A-Za-z0-9_-]+[.](?:js|css|webp))")) return denied();
        String mime=path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":path.endsWith(".webp")?"image/webp":"text/html";
        try {
            Map<String,String> headers=new HashMap<>();
            headers.put("Cache-Control","no-store");
            headers.put("X-Content-Type-Options","nosniff");
            headers.put("Content-Security-Policy","default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; media-src 'self' data:; font-src 'self'; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'");
            return new WebResourceResponse(mime,path.endsWith(".webp")?null:"UTF-8",200,"OK",headers,getAssets().open("launcher_web"+path));
        } catch(IOException error) { return denied(); }
    }

    private static WebResourceResponse denied() {
        return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
    }

    public final class Bridge {
        @JavascriptInterface public void post(String raw) {
            if (raw==null || raw.length()>4096) return;
            runOnUiThread(()->dispatch(raw));
        }
    }

    private void dispatch(String raw) {
        if(!active || closing || web==null || !ENTRY.equals(web.getUrl())) return;
        int id=0;
        try {
            JSONObject request=new JSONObject(raw);
            Object n=request.opt("id");
            if(!(n instanceof Integer) || (Integer)n<=lastRequest) return;
            id=(Integer)n;lastRequest=id;
            WebServerService host=servers;
            if(host==null)throw new IllegalStateException("Server service unavailable");
            String method=request.getString("method");
            JSONObject args=request.optJSONObject("args");
            if(args==null) throw new IllegalArgumentException("args");
            if("ui.ready".equals(method)){
                if(!readyRequested&&loading!=null){
                    readyRequested=true;
                    web.postVisualStateCallback(id,new WebView.VisualStateCallback(){
                        @Override public void onComplete(long requestId){
                            if(web==null||closing||loading==null)return;
                            ui.removeCallbacks(loadTimeout);
                            container.removeView(loading);loading=null;
                            android.util.Log.i("WebLauncher","Visual state ready");
                        }
                    });
                }
                reply(id,true,new JSONObject(),"");
            } else if("ui.minimize".equals(method)){
                if(saving)throw new IllegalStateException("Operation pending");
                reply(id,true,new JSONObject(),"");moveTaskToBack(true);
            } else if("mods.import.status".equals(method)){
                reply(id,true,modStatus(),"");
            } else if("mods.import.pick".equals(method)){
                if(saving||!Boolean.TRUE.equals(args.opt("confirmed")))throw new IllegalStateException("Confirm import first");
                requireGameStopped();
                String group=WebMods.group(args);
                if("jpatch".equals(group))throw new IllegalArgumentException("Import JPatch in AML");
                Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                saving=true;modPickGroup=group;modState="picking";modMessage="";
                reply(id,true,modStatus(),"");
                ui.postDelayed(()->{
                    if(isFinishing()||isDestroyed()||closing){saving=false;modPickGroup=null;modState="cancelled";return;}
                    try{startActivityForResult(picker,PICK_MOD_FILE);}
                    catch(RuntimeException e){saving=false;modPickGroup=null;modState="error";modMessage="File picker unavailable";}
                },150);
            } else if("data.import.status".equals(method)){
                reply(id,true,importStatus(),"");
            } else if("data.import.cancel".equals(method)){
                if("running".equals(importState))importCancelled.set(true);
                reply(id,true,importStatus(),"");
            } else if("data.import.pick".equals(method)||"data.import.bundle".equals(method)){
                if(saving||!Boolean.TRUE.equals(args.opt("confirmed")))throw new IllegalStateException("Confirm import first");
                android.app.ActivityManager manager=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
                java.util.List<android.app.ActivityManager.RunningAppProcessInfo> processes=manager==null?null:manager.getRunningAppProcesses();
                if(processes==null)throw new IllegalStateException("Game process state unavailable");
                for(android.app.ActivityManager.RunningAppProcessInfo process:processes)
                    if((getPackageName()+":game").equals(process.processName))throw new IllegalStateException("Close the game before importing");
                if("data.import.pick".equals(method)){
                    Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/octet-stream"})
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    saving=true;importState="picking";importMessage="";importPercent=-1;importFiles=0;
                    reply(id,true,importStatus(),"");
                    ui.postDelayed(()->{
                        if(isFinishing()||isDestroyed()||closing){saving=false;importState="cancelled";return;}
                        try{startActivityForResult(picker,PICK_GAME_ZIP);}
                        catch(RuntimeException e){saving=false;importState="error";importMessage="File picker unavailable";}
                    },150);
                    return;
                }else{
                    if(!com.sampmobile.launcher.utils.BundledGamedata.isPresent(this))throw new IllegalStateException("No bundled data");
                    startImport(null);
                }
                reply(id,true,importStatus(),"");
            } else if("launch".equals(method)) {
                if(saving)throw new IllegalStateException("Operation pending");
                requireGameStopped();
                host.webPrepareLaunch(args.getString("kind"),args);
                Intent game=new Intent(this,com.sampmobile.game.SAMP.class);
                game.putExtra("extra_check","sampmobile1337");
                closing=true;gameRunning=true;gamePaused=false;
                releaseServers();closeWeb();
                try{startActivity(game);}
                catch(RuntimeException error){gameRunning=false;fallback("Unable to launch game");}
            } else if("store.get".equals(method)||"store.set".equals(method)||"store.remove".equals(method)
                    ||"blob.get".equals(method)||"blob.set".equals(method)||"blob.remove".equals(method)) {
                final int requestId=id;
                final String storeMethod=method;
                preferences.execute(()->{
                    try{
                        JSONObject data;
                        switch(storeMethod){
                            case "store.get": data=WebShell.storeGet(getApplicationContext(),args);break;
                            case "store.set": data=WebShell.storeSet(getApplicationContext(),args);break;
                            case "store.remove": data=WebShell.storeRemove(getApplicationContext(),args);break;
                            case "blob.get": data=WebShell.blobGet(getApplicationContext(),args);break;
                            case "blob.set": data=WebShell.blobSet(getApplicationContext(),args);break;
                            default: data=WebShell.blobRemove(getApplicationContext(),args);break;
                        }
                        runOnUiThread(()->{if(!closing)reply(requestId,true,data,"");});
                    }catch(Exception error){
                        runOnUiThread(()->{if(!closing)reply(requestId,false,JSONObject.NULL,"Store unavailable");});
                    }
                });
            } else if("music.pick".equals(method)) {
                if(saving)throw new IllegalStateException("Operation pending");
                final int requestId=id;
                Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                saving=true;pendingMusicId=requestId;
                ui.postDelayed(()->{
                    if(isFinishing()||isDestroyed()||closing){saving=false;pendingMusicId=0;return;}
                    try{startActivityForResult(picker,PICK_MUSIC);}
                    catch(RuntimeException e){saving=false;pendingMusicId=0;reply(requestId,false,JSONObject.NULL,"File picker unavailable");}
                },150);
            } else if("saves.list".equals(method)||"saves.delete".equals(method)) {
                final int requestId=id;
                final String saveMethod=method;
                preferences.execute(()->{
                    try{
                        JSONObject data="saves.list".equals(saveMethod)?WebShell.savesList(getApplicationContext())
                            :WebShell.savesDelete(getApplicationContext(),args);
                        runOnUiThread(()->{if(!closing)reply(requestId,true,data,"");});
                    }catch(Exception error){
                        runOnUiThread(()->{if(!closing)reply(requestId,false,JSONObject.NULL,"Saves unavailable");});
                    }
                });
            } else if("saves.import".equals(method)) {
                if(saving)throw new IllegalStateException("Operation pending");
                final int requestId=id;
                int slot=args.optInt("slot",0);
                if(slot<1||slot>9)throw new IllegalArgumentException("slot");
                Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                saving=true;pendingSaveId=requestId;pendingSaveSlot=slot;
                ui.postDelayed(()->{
                    if(isFinishing()||isDestroyed()||closing){saving=false;pendingSaveId=0;pendingSaveSlot=0;return;}
                    try{startActivityForResult(picker,PICK_SAVE);}
                    catch(RuntimeException e){saving=false;pendingSaveId=0;pendingSaveSlot=0;reply(requestId,false,JSONObject.NULL,"File picker unavailable");}
                },150);
            } else if("saves.export".equals(method)) {
                reply(id,true,WebShell.savesShare(getApplicationContext(),args),"");
            } else if("url.open".equals(method)) {
                String rawUrl=args.getString("url");
                if(rawUrl.length()>1024)throw new IllegalArgumentException("Invalid URL");
                Uri uri=Uri.parse(rawUrl);
                String scheme=uri.getScheme(),hostName=uri.getHost();
                if(!("http".equalsIgnoreCase(scheme)||"https".equalsIgnoreCase(scheme))
                        ||hostName==null||hostName.isEmpty()||uri.getUserInfo()!=null)
                    throw new IllegalArgumentException("Only HTTP and HTTPS links are supported");
                Intent external=new Intent(Intent.ACTION_VIEW,uri);
                if(external.resolveActivity(getPackageManager())==null)
                    throw new IllegalStateException("No browser available");
                startActivity(external);
                reply(id,true,new JSONObject(),"");
                return;
            } else if("gallery.snapshot".equals(method)||"gallery.image".equals(method)||"diagnostics.report".equals(method)) {
                final int requestId=id;
                serverDetailsExecutor.execute(()->{
                    try{
                        JSONObject data;
                        if("gallery.snapshot".equals(method))data=gallery.snapshot(getApplicationContext(),args);
                        else if("gallery.image".equals(method)){
                            byte[] image=gallery.image(args.getString("id"),args.optBoolean("preview",false));
                            if(image.length>2*1024*1024)throw new IOException("Preview too large");
                            data=new JSONObject().put("mime","image/jpeg").put("data",Base64.encodeToString(image,Base64.NO_WRAP));
                        }else data=WebDiagnostics.report(getApplicationContext(),args);
                        runOnUiThread(()->{if(!closing)reply(requestId,true,data,"");});
                    }catch(Exception error){
                        String message="gallery.image".equals(method)?"Screenshot unavailable":
                            "diagnostics.report".equals(method)?"Diagnostics unavailable":"Gallery unavailable";
                        runOnUiThread(()->{if(!closing)reply(requestId,false,JSONObject.NULL,message);});
                    }
                });
                return;
            } else if("gallery.share".equals(method)) {
                if(saving)throw new IllegalStateException("Operation pending");
                Intent chooser=gallery.share(this,args);
                startActivity(chooser);
                reply(id,true,new JSONObject().put("shared",true),"");
                return;
            } else if("gallery.export".equals(method)) {
                if(saving)throw new IllegalStateException("Operation pending");
                saving=true;
                final int requestId=id;
                preferences.execute(()->{
                    try{
                        JSONObject data=gallery.export(getApplicationContext(),args);
                        runOnUiThread(()->{saving=false;if(!closing)reply(requestId,true,data,"");});
                    }catch(Exception error){
                        String message=error instanceof IllegalArgumentException||error instanceof IllegalStateException
                            ?String.valueOf(error.getMessage()):"Screenshot export failed";
                        runOnUiThread(()->{saving=false;if(!closing)reply(requestId,false,JSONObject.NULL,message);});
                    }
                });
                return;
            } else if("server.details".equals(method)) {
                String key=args.getString("key");
                final com.sampmobile.launcher.utils.ServerModel row=host.webServerSnapshot(key);
                if(row==null)throw new IllegalArgumentException("Server no longer available");
                final int requestId=id;
                serverDetailsExecutor.execute(()->{
                    try{
                        JSONObject data=host.webServerDetails(row);
                        runOnUiThread(()->{if(!closing)reply(requestId,true,data,"");});
                    }catch(Exception error){
                        runOnUiThread(()->{if(!closing)reply(requestId,false,JSONObject.NULL,"Server details unavailable");});
                    }
                });
                return;
            } else if(java.util.Arrays.asList("profile","profile.save","join.profile","language.set","settings","settings.save","data.report","mods.snapshot","mods.save","mods.change","mods.jpatch","mods.aml.save").contains(method)) {
                if(saving)throw new IllegalStateException("busy");
                if(("settings.save".equals(method))||(method.startsWith("mods.")&&!"mods.snapshot".equals(method)))requireGameStopped();
                String key=null;
                if("join.profile".equals(method)){
                    key=args.getString("key");
                    if(!host.webHasServer(key))throw new IllegalArgumentException("stale");
                }
                final String serverKey=key;
                final boolean lockedNow="join.profile".equals(method)&&key!=null && host.webPasswordRequired(key,false);
                final boolean requiresIfSaved="join.profile".equals(method)&&key!=null && host.webPasswordRequired(key,true);
                final int requestId=id;
                saving=true;
                preferences.execute(()->{
                    try {
                        JSONObject data;
                        switch(method){
                            case "profile.save": data=WebPreferences.saveProfile(getApplicationContext(),args);break;
                            case "language.set": {
                                String language=args.getString("language");
                                if(!"en".equals(language)&&!"th".equals(language)&&!"zh".equals(language))
                                    throw new IllegalArgumentException("Unsupported language");
                                LocaleManager.setLanguage(getApplicationContext(),language);
                                data=new JSONObject().put("language",LocaleManager.currentLanguage(getApplicationContext()));
                                break;
                            }
                            case "settings.save": requireGameStopped();data=WebPreferences.save(getApplicationContext(),args);break;
                            case "settings": data=WebPreferences.settings(getApplicationContext());break;
                            case "data.report": data=WebGameData.report(getApplicationContext(),args);break;
                            case "mods.snapshot": data=mods.snapshot(getApplicationContext(),args);break;
                            case "mods.save": requireGameStopped();data=mods.save(getApplicationContext(),args);break;
                            case "mods.change": requireGameStopped();data=mods.change(getApplicationContext(),args);break;
                            case "mods.jpatch": requireGameStopped();data=mods.jpatch(getApplicationContext(),args);break;
                            case "mods.aml.save": requireGameStopped();data=mods.saveAmlCore(getApplicationContext(),args);break;
                            default: data=WebPreferences.profile(getApplicationContext(),serverKey);break;
                        }
                        if("join.profile".equals(method))
                            data.put("passwordRequired",lockedNow || (requiresIfSaved && data.optBoolean("savedPassword")));
                        final boolean savedSettings="settings.save".equals(method);
                        runOnUiThread(()->{
                            saving=false;
                            if(closing)return;
                            if(savedSettings)host.webOnSettingsSaved();
                            reply(requestId,true,data,"");
                        });
                    }catch(Exception error){
                        String message=((method.startsWith("mods.")||"settings.save".equals(method))&&(error instanceof IllegalArgumentException||error instanceof IllegalStateException))
                            ? String.valueOf(error.getMessage()):"Read/write not verified";
                        runOnUiThread(()->{saving=false;if(!closing)reply(requestId,false,JSONObject.NULL,message);});
                    }
                });
            } else {
                JSONObject data=host.webRequest(method,args);
                reply(id,true,data,"");
                if ("snapshot".equals(method) && loading!=null)
                    android.util.Log.i("WebLauncher","Snapshot ready");
            }
        } catch(Exception error) {
            if(id>0)reply(id,false,JSONObject.NULL,error instanceof IllegalArgumentException||error instanceof IllegalStateException
                    ? String.valueOf(error.getMessage()) : "Request unavailable. Please retry.");
        }
    }

    private void reply(int id,boolean ok,Object data,String error) {
        if(web==null)return;
        try {
            JSONObject response=new JSONObject();
            response.put("id",id);response.put("ok",ok);response.put("data",data);response.put("error",error);
            String safe=JSONObject.quote(response.toString())
                    .replace(String.valueOf((char)0x2028), String.valueOf((char)92)+"u2028")
                    .replace(String.valueOf((char)0x2029), String.valueOf((char)92)+"u2029");
            web.evaluateJavascript("window.__launcherReply && window.__launcherReply("+safe+")",null);
        } catch(Exception ignored) {}
    }

    @Override protected void onResume() {
        super.onResume();
        if(gameRunning&&gamePaused){
            gameRunning=false;gamePaused=false;
            com.sampmobile.launcher.utils.ClientSettings.reloadLauncher(this);
            recreate();return;
        }
        active=!closing;
        if(web!=null)web.onResume();
    }
    @Override protected void onPause() {
        active=false;if(gameRunning)gamePaused=true;
        if(web!=null)web.onPause();super.onPause();
    }
    private void fallback(String message) {
        if(isFinishing())return;
        closing=true;
        releaseServers();closeWeb();
        android.widget.LinearLayout recovery=new android.widget.LinearLayout(this);
        recovery.setOrientation(android.widget.LinearLayout.VERTICAL);
        recovery.setGravity(android.view.Gravity.CENTER);
        recovery.setBackgroundColor(0xff0b0d10);
        android.widget.TextView title=new android.widget.TextView(this);
        title.setText("SA-MP MOBILE");
        title.setTextSize(24);title.setTextColor(0xffe8b66b);
        recovery.addView(title);
        android.widget.TextView detail=new android.widget.TextView(this);
        detail.setText(message==null?"Web launcher unavailable":message);
        detail.setTextColor(0xfff2f0eb);detail.setPadding(24,12,24,12);
        recovery.addView(detail);
        android.widget.Button retry=new android.widget.Button(this);
        retry.setText("Retry Web launcher");
        retry.setOnClickListener(v->{
            if(saving){android.widget.Toast.makeText(this,"Wait for the current operation to finish",android.widget.Toast.LENGTH_SHORT).show();return;}
            recreate();
        });
        recovery.addView(retry);
        android.widget.Button exit=new android.widget.Button(this);
        exit.setText("Close launcher");
        exit.setOnClickListener(v->moveTaskToBack(true));
        recovery.addView(exit);
        setContentView(recovery);
    }
    private void closeWeb() {
        ui.removeCallbacks(loadTimeout);
        active=false;
        gallery.close();
        if(web==null)return;
        web.removeJavascriptInterface("NativeLauncher");
        web.stopLoading();
        android.view.ViewParent parent=web.getParent();
        if(parent instanceof android.view.ViewGroup)((android.view.ViewGroup)parent).removeView(web);
        web.destroy();web=null;
    }
    @Override public void onBackPressed(){
        if(saving)return;
        if(web!=null)web.evaluateJavascript("window.__launcherBack && window.__launcherBack()",null);
        else moveTaskToBack(true);
    }
    @Override protected void onDestroy(){closing=true;importCancelled.set(true);preferences.shutdown();serverDetailsExecutor.shutdownNow();releaseServers();closeWeb();super.onDestroy();}
}
