package com.sampmobile.launcher.update;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import com.sampmobile.launcher.BuildConfig;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/** UI-free entry points to the existing updater. No URLs or paths come from JavaScript. */
public final class WebUpdateSession {
    private AppUpdateManifest offered;
    private File ready;
    public interface Progress { void bytes(long done,long total); }

    public AppUpdateManifest check(AtomicBoolean cancelled)throws IOException{
        offered=null;ready=null;
        for(String url:AppUpdateManifest.resolveManifestUrls(BuildConfig.APP_UPDATE_MANIFEST_URL,false)){
            if(cancelled.get())break;
            try{
                AppUpdateManifest result=AppUpdateManifest.parse(AppUpdateManager.fetchManifestString(url),false);
                if(result.isUpdateAvailable(BuildConfig.VERSION_CODE))offered=result;
                return result;
            }catch(IOException|AppUpdateManifest.ParseException ignored){/* try the configured fallback */}
        }
        throw new IOException("Update service unavailable");
    }
    public void download(Context context,int version,AtomicBoolean cancelled,Progress progress)throws IOException{
        AppUpdateManifest m=offered;
        ready=null;
        if(m==null||m.versionCode!=version||!m.hasDirectDownload())throw new IOException("Check for updates first");
        File cache=new File(context.getCacheDir(),"updates");
        if(!cache.isDirectory()&&!cache.mkdirs())throw new IOException("Cache unavailable");
        File apk=new File(cache,"web-"+version+"-"+m.sha256+".apk");
        if(!apk.isFile()||!AppUpdateManager.verifySha256(apk,m.sha256)){
            File part=new File(cache,apk.getName()+".part");
            boolean verified=false;
            for(String url:m.allDownloadUrls()){
                if(cancelled.get())return;
                if(!AppUpdateManifest.isValidHttpsUrl(url))continue;
                for(int attempt=0;attempt<2&&!verified;attempt++){
                    if(cancelled.get())return;
                    boolean resumed=part.length()>0;
                    try{
                        AppUpdateManager.downloadToPart(url,part,m.sizeBytes,cancelled,progress::bytes);
                    }catch(IOException e){
                        if(resumed&&!part.exists())continue;
                        break;
                    }
                    if(cancelled.get())return;
                    if((m.sizeBytes<=0||part.length()==m.sizeBytes)&&AppUpdateManager.verifySha256(part,m.sha256)){
                        verified=true;break;
                    }
                    if(!part.delete()||!resumed)break;
                }
                if(verified)break;
            }
            if(!verified||!part.renameTo(apk))throw new IOException("Update not verified");
        }
        verifyPackage(context,apk,version);
        ready=apk;
    }
    @SuppressWarnings("deprecation")
    private static void verifyPackage(Context c,File apk,int version)throws IOException{
        PackageManager pm=c.getPackageManager();
        PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),PackageManager.GET_SIGNATURES);
        try{
            PackageInfo current=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNATURES);
            if(candidate==null||!c.getPackageName().equals(candidate.packageName)||candidate.versionCode!=version||
                    candidate.versionCode<=current.versionCode||candidate.signatures==null||candidate.signatures.length==0||
                    !Arrays.equals(current.signatures,candidate.signatures))throw new IOException("Package or signature mismatch");
        }catch(PackageManager.NameNotFoundException e){throw new IOException("Package unavailable");}
    }
    public Intent installer(Context c,int version)throws IOException{
        if(ready==null||offered==null||offered.versionCode!=version||
                !AppUpdateManager.verifySha256(ready,offered.sha256))throw new IOException("Update no longer available");
        verifyPackage(c,ready,version);
        if(Build.VERSION.SDK_INT>=26&&!c.getPackageManager().canRequestPackageInstalls())
            return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+c.getPackageName()));
        Uri uri=FileProvider.getUriForFile(c,c.getPackageName()+".provider",ready);
        return new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
