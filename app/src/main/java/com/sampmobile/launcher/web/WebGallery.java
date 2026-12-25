package com.sampmobile.launcher.web;

import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.util.*;

/** Only page-local capabilities resolve under SAMP/screens. WebView gets a sampled JPEG, never a path. */
final class WebGallery {
    static final int PAGE=12;
    private static final long MAX_LENGTH=32L*1024*1024;
    private volatile Map<String,Shot> page=Collections.emptyMap();
    private final Object decodeLock=new Object();
    private volatile boolean closed;

    static final class Shot {
        final File file;
        final long bytes,modified;
        Shot(File f){file=f;bytes=f.length();modified=f.lastModified();}
        File check()throws IOException{
            File f=WebMods.directChild(file.getParentFile(),file.getName());
            if(!valid(f)||f.length()!=bytes||f.lastModified()!=modified)throw new IOException("Screenshot changed");
            return f;
        }
    }
    static boolean valid(File f){
        String n=f.getName().toLowerCase(Locale.ROOT);
        return !n.startsWith(".")&&n.length()<=255&&(n.endsWith(".png")||n.endsWith(".jpg")||n.endsWith(".jpeg"))
            &&f.isFile()&&f.length()>0&&f.length()<=MAX_LENGTH;
    }
    static List<Shot> list(File root)throws IOException{
        File dir=WebMods.directChild(WebMods.directChild(root,"SAMP"),"screens");
        if(!dir.exists())return Collections.emptyList();
        File[] files=dir.listFiles();
        if(files==null)throw new IOException("Gallery unavailable");
        List<Shot> shots=new ArrayList<>();
        for(File file:files){
            try{if(valid(file))shots.add(new Shot(WebMods.directChild(dir,file.getName())));}
            catch(IOException skipped){/* Skip links outside the gallery. */}
        }
        shots.sort(Comparator.comparingLong((Shot s)->s.modified).reversed().thenComparing(s->s.file.getName()));
        return shots;
    }
    static int sample(int width,int height,int bound)throws IOException{
        if(width<1||height<1||width>16384||height>16384||bound<1)throw new IOException("Invalid dimensions");
        int factor=1;
        while(Math.max(width,height)>(long)bound*factor)factor*=2;
        return factor;
    }
    JSONObject snapshot(Context context,JSONObject args)throws Exception{
        Object start=args.opt("offset");
        if(!(start instanceof Integer)||(int)start<0||(int)start>1000000)throw new IllegalArgumentException("offset");
        File root=context.getExternalFilesDir(null);
        if(root==null)throw new IOException("Storage unavailable");
        List<Shot> list=list(root);
        int offset=Math.min((int)start/PAGE,Math.max(0,list.size()-1)/PAGE)*PAGE;
        Map<String,Shot> next=new HashMap<>();
        JSONArray items=new JSONArray();
        for(int i=offset;i<Math.min(offset+PAGE,list.size());i++){
            Shot shot=list.get(i);
            String id=UUID.randomUUID().toString();
            next.put(id,shot);
            items.put(new JSONObject().put("id",id).put("name",shot.file.getName()).put("modified",shot.modified));
        }
        if(!closed)page=Collections.unmodifiableMap(next);
        return new JSONObject().put("offset",offset).put("total",list.size()).put("items",items)
            .put("pageSize",PAGE).put("canExport",Build.VERSION.SDK_INT>=29);
    }
    private Shot find(String id)throws IOException{
        Shot shot=page.get(id);
        if(closed||shot==null)throw new IOException("Refresh the gallery");
        return shot;
    }
    private static BitmapFactory.Options bounds(File f)throws IOException{
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(f.getPath(),opts);
        sample(opts.outWidth,opts.outHeight,1280);
        String expected=f.getName().toLowerCase(Locale.ROOT).endsWith(".png")?"image/png":"image/jpeg";
        if(!expected.equals(opts.outMimeType))throw new IOException("Unsupported screenshot");
        return opts;
    }
    byte[] image(String id,boolean preview)throws IOException{
        synchronized(decodeLock){
            File f=find(id).check();
            BitmapFactory.Options opts=bounds(f);
            opts.inJustDecodeBounds=false;
            opts.inSampleSize=sample(opts.outWidth,opts.outHeight,preview?1280:384);
            opts.inPreferredConfig=Bitmap.Config.RGB_565;
            Bitmap bitmap=BitmapFactory.decodeFile(f.getPath(),opts);
            if(bitmap==null)throw new IOException("Decode failed");
            try(ByteArrayOutputStream out=new ByteArrayOutputStream()){
                if(!bitmap.compress(Bitmap.CompressFormat.JPEG,preview?90:80,out))throw new IOException("Encode failed");
                return out.toByteArray();
            }finally{bitmap.recycle();}
        }
    }
    private File confirmed(JSONObject args)throws Exception{
        if(!Boolean.TRUE.equals(args.opt("confirmed")))throw new IllegalArgumentException("Confirm first");
        return find(args.getString("id")).check();
    }
    Intent share(Context context,JSONObject args)throws Exception{
        File f=confirmed(args);
        String type=bounds(f).outMimeType;
        Uri uri=FileProvider.getUriForFile(context,context.getPackageName()+".provider",f);
        Intent send=new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM,uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri("Screenshot",uri));
        return Intent.createChooser(send,null);
    }
    JSONObject export(Context context,JSONObject args)throws Exception{
        if(Build.VERSION.SDK_INT<29)throw new IOException("Use the share menu on this device");
        File f=confirmed(args);
        long size=f.length();
        ContentResolver resolver=context.getContentResolver();
        ContentValues values=new ContentValues();
        values.put(MediaStore.Images.Media.MIME_TYPE,bounds(f).outMimeType);
        values.put(MediaStore.Images.Media.DISPLAY_NAME,f.getName());
        values.put(MediaStore.Images.Media.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/SAMP-Mobile");
        values.put(MediaStore.Images.Media.IS_PENDING,1);
        Uri uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException("Export unavailable");
        boolean published=false;
        try{
            try(InputStream in=new FileInputStream(f);OutputStream out=resolver.openOutputStream(uri)){
                if(out==null)throw new IOException("Export unavailable");
                byte[] buf=new byte[32768];int n;long count=0;
                while((n=in.read(buf))!=-1){
                    if((count+=n)>size)throw new IOException("Screenshot changed");
                    out.write(buf,0,n);
                }
                if(count!=size)throw new IOException("Incomplete export");
            }
            confirmed(args);
            values.clear();values.put(MediaStore.Images.Media.IS_PENDING,0);
            if(resolver.update(uri,values,null,null)!=1)throw new IOException("Export not published");
            published=true;return new JSONObject().put("saved",true);
        }finally{if(!published)resolver.delete(uri,null,null);}
    }
    void close(){closed=true;page=Collections.emptyMap();}
}
