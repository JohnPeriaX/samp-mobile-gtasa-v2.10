package com.sampmobile.launcher.web;

import android.content.Context;
import android.net.Uri;
import com.sampmobile.launcher.utils.ModManager;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** SAF-only mod installation; stage first, never intentionally replace an installed item. */
final class WebModFiles {
    static final long MAX_BYTES=512L*1024*1024;
    static final int MAX_ENTRIES=4096;
    static String checkedName(String group,String name) throws IOException {
        if(name==null||name.length()>180||!name.equals(name.trim())||name.startsWith(".")||
                name.endsWith(".")||name.matches("(?s).*[\\p{Cntrl}<>:\"/\\\\|?*].*"))
            throw new IOException("Invalid file name");
        String lower=name.toLowerCase(Locale.ROOT);
        boolean ok;
        switch(group){
            case "modloader":ok=lower.endsWith(".zip")&&name.length()>4;break;
            case "aml_scripts":ok=lower.endsWith(".so")&&name.length()>3;break;
            case "monet_scripts":ok=lower.endsWith(".lua")&&name.length()>4;break;
            case "cleo_scripts":ok=lower.endsWith(".csa")||lower.endsWith(".csi")||lower.endsWith(".cs")||lower.endsWith(".fxt");break;
            default:ok=false;
        }
        if(!ok)throw new IOException("File type does not match selected loader");
        return name;
    }
    static File directory(File parent,String name)throws IOException{
        File dir=WebMods.directChild(parent,name);
        if(!dir.isDirectory()&&!dir.mkdir())throw new IOException("Storage unavailable");
        return dir;
    }
    static void move(File source,File dest)throws IOException{
        if(!source.exists()||dest.exists())throw new IOException("Item already exists or disappeared");
        if(!source.renameTo(dest)||source.exists()||!dest.exists())throw new IOException("Move not verified");
    }
    static void rejectCollision(File root,String name)throws IOException{
        File[] children=root.listFiles();
        if(children==null)throw new IOException("Storage unavailable");
        for(File child:children)if(child.getName().equalsIgnoreCase(name)||
                child.getName().equalsIgnoreCase(name+ModManager.DISABLED_SUFFIX))
            throw new IOException("An item with this name already exists");
    }
    static long copyLimited(InputStream in,File out,long limit)throws IOException{
        if(!out.createNewFile())throw new IOException("Duplicate file");
        long bytes=0; byte[] buffer=new byte[32768];
        try(FileOutputStream dest=new FileOutputStream(out)){
            int n;while((n=in.read(buffer))!=-1){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Interrupted");
                if(n==0)continue;
                bytes+=n;if(bytes>limit)throw new IOException("File exceeds import limit");
                dest.write(buffer,0,n);
            }
        }
        return bytes;
    }
    static int unpack(InputStream input,File dest,long limit,int maxEntries)throws IOException{
        Set<String> seen=new HashSet<>();long bytes=0;int files=0,entries=0;
        try(ZipInputStream zip=new ZipInputStream(input)){
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){
                if(++entries>maxEntries)throw new IOException("Too many ZIP entries");
                String name=entry.getName();
                if(name.indexOf((char)92)>=0||name.length()>512)throw new IOException("Unsafe ZIP path");
                if(name.endsWith("/"))name=name.substring(0,name.length()-1);
                String[] parts=name.split("/",-1);
                if(parts.length>16)throw new IOException("ZIP nesting limit");
                File parent=dest;
                for(int i=0;i<parts.length;i++){
                    String p=parts[i];
                    if(p.isEmpty()||p.equals(".")||p.equals("..")||p.matches("(?s).*[\\p{Cntrl}:].*"))
                        throw new IOException("Unsafe ZIP path");
                    if(i<parts.length-1||entry.isDirectory())parent=directory(parent,p);
                    else{
                        File out=WebMods.directChild(parent,p);
                        if(!seen.add(name.toLowerCase(Locale.ROOT)))throw new IOException("Duplicate ZIP entry");
                        bytes+=copyLimited(zip,out,limit-bytes);files++;
                    }
                }
                if(entry.isDirectory()&&zip.read()!=-1)throw new IOException("Unexpected directory payload");
                zip.closeEntry();
            }
        }
        if(files==0)throw new IOException("ZIP contains no files");
        return files;
    }
    /** Cleanup only our own newly created staging tree, never installed files. */
    static void clean(File file){
        File[] children=file.listFiles();
        if(children!=null)for(File child:children)clean(child);
        file.delete();
    }
    static void install(Context context,String group,Uri uri,Runnable beforePublish)throws Exception{
        if(!"content".equals(uri.getScheme()))throw new IOException("Invalid document");
        String name=checkedName(group,ModManager.queryDisplayName(context,uri));
        if(context.getExternalFilesDir(null)==null)throw new IOException("Storage unavailable");
        ModManager.ensureDirectories(context);
        File root=WebMods.root(context,group);
        String base="modloader".equals(group)?name.substring(0,name.length()-4):name;
        rejectCollision(root,base);
        File stageRoot=directory(root.getParentFile(),".web-mod-stage");
        File stage=directory(stageRoot,UUID.randomUUID().toString());
        try(InputStream in=context.getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException("Unable to read selected document");
            if("modloader".equals(group)){
                File pack=directory(stage,base);
                unpack(in,pack,MAX_BYTES,MAX_ENTRIES);
                beforePublish.run();
                rejectCollision(root,base);
                move(pack,WebMods.directChild(root,base));
            }else{
                File file=WebMods.directChild(stage,name);
                if(copyLimited(in,file,MAX_BYTES)==0)throw new IOException("Empty file");
                if("aml_scripts".equals(group)){
                    ModManager.ElfInfo elf=ModManager.inspectElfAbi(file);
                    if(!elf.valid||!elf.matchesProcess)throw new IOException("Incompatible AML binary");
                }
                // Individual scripts/plugins begin disabled; user must explicitly turn them on.
                beforePublish.run();
                rejectCollision(root,name);
                move(file,WebMods.directChild(root,name+ModManager.DISABLED_SUFFIX));
            }
        }finally{clean(stage);}
    }
    static File quarantine(File file,File backupRoot,String group)throws IOException{
        File groupRoot=directory(backupRoot,group);
        File slot=directory(groupRoot,UUID.randomUUID().toString());
        File dest=WebMods.directChild(slot,file.getName());
        try{move(file,dest);return dest;}catch(IOException e){slot.delete();throw e;}
    }
}
