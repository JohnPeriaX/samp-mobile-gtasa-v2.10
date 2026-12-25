package com.sampmobile.launcher.web;

import android.content.Context;
import android.os.Build;
import com.sampmobile.launcher.BuildConfig;
import com.sampmobile.launcher.utils.ModManager;
import com.sampmobile.launcher.utils.GameDataVerifier;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Bounded local diagnostic display. Do not return full logs, URLs or credentials over the bridge. */
final class WebDiagnostics {
    private static final Pattern PRIVATE=Pattern.compile(
        "(?i)pass(word|wd)?|pwd|token|authorization|cookie|secret|api[ _-]?key|credential|login|[a-z]+://|/storage/|/data/|\\b(?:[0-9]{1,3}\\.){3}[0-9]{1,3}\\b");
    private static final Pattern LEVEL=Pattern.compile("(?i)\\b(error|fatal|warn(ing)?|exception|crash|failed|failure|anr|sig[a-z]{3,8})\\b|(?:^|\\s)[WEF](?:/|\\s)");
    static String filtered(String s){
        StringBuilder out=new StringBuilder();
        for(String line:s.split("\\r?\\n")){
            if(line.length()>512||PRIVATE.matcher(line).find()||!LEVEL.matcher(line).find())continue;
            out.append(line).append('\n');
        }
        return out.toString().trim();
    }
    static String tail(File file)throws IOException{
        if(file==null||!file.isFile())return "";
        try(RandomAccessFile input=new RandomAccessFile(file,"r")){
            long length=input.length(),start=Math.max(0L,length-16384L);
            input.seek(start);
            byte[] buf=new byte[(int)(length-start)];
            input.readFully(buf);
            String raw=new String(buf,StandardCharsets.UTF_8);
            if(start>0){int newline=raw.indexOf('\n');if(newline<0)return "";raw=raw.substring(newline+1);}
            return filtered(raw);
        }
    }
    static JSONObject report(Context c,JSONObject args)throws Exception{
        File root=c.getExternalFilesDir(null);
        if(root==null)throw new IOException("Storage unavailable");
        File file=null;
        String source=args.optString("source","none");
        switch(source){
            case "none":break;
            case "client":
                File logcat=WebMods.directChild(root,"logcat");
                File candidate=ModManager.getLatestClientLogFile(c);
                if(candidate!=null)file=WebMods.directChild(logcat,candidate.getName());
                break;
            case "aml":file=WebMods.directChild(root.getParentFile(),"android_log_print.txt");break;
            case "monet":file=WebMods.directChild(WebMods.directChild(WebMods.directChild(root,"monetloader"),"logs"),"monetloader.log");break;
            case "cleo":file=WebMods.directChild(WebMods.directChild(root,"cleo"),"cleo.log");break;
            default:throw new IllegalArgumentException("Invalid source");
        }
        return new JSONObject().put("version",BuildConfig.VERSION_NAME).put("code",BuildConfig.VERSION_CODE)
            .put("android",Build.VERSION.RELEASE).put("sdk",Build.VERSION.SDK_INT)
            .put("abi",ModManager.getProcessAbiName()).put("free",GameDataVerifier.formatBytes(root.getUsableSpace()))
            .put("present",file!=null&&file.isFile()).put("log",tail(file));
    }
}
