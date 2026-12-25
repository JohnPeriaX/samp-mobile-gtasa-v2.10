package com.sampmobile.launcher.web;

import com.sampmobile.launcher.utils.ModManager;
import java.io.*;
import java.util.*;

/** Reopen only the original, single-entry UUID slots created by quarantine(). */
final class WebModBackups {
    static final class Slot {
        final File file;
        final String group;
        final long size,modified,removed;
        Slot(File file,String group){
            this.file=file;this.group=group;size=file.length();modified=file.lastModified();
            removed=file.getParentFile().lastModified();
        }
    }
    private static String base(String group,String name)throws IOException{
        if("modloader".equals(group)){
            if(name.startsWith(".")||"modloader.json".equalsIgnoreCase(name))throw new IOException("Invalid pack");
            return name;
        }
        String suffix=ModManager.DISABLED_SUFFIX;
        if(name.toLowerCase(Locale.ROOT).endsWith(suffix))name=name.substring(0,name.length()-suffix.length());
        if("aml_scripts".equals(group)&&name.toLowerCase(Locale.ROOT).contains("jpatch"))
            throw new IOException("Protected JPatch file");
        return WebModFiles.checkedName(group,name);
    }
    static List<Slot> list(File parent,String group)throws IOException{
        List<Slot> slots=new ArrayList<>();
        File root=WebMods.directChild(parent,".web-mod-backup");
        File dir=WebMods.directChild(root,group);
        if(!dir.exists())return slots;
        File[] children=dir.listFiles();
        if(children==null)throw new IOException("Backup directory unavailable");
        for(File item:children){
            try{
                if(!UUID.fromString(item.getName()).toString().equals(item.getName()))continue;
                File folder=WebMods.directChild(dir,item.getName());
                File[] entries=folder.listFiles();
                if(entries==null||entries.length!=1)continue;
                File file=WebMods.directChild(folder,entries[0].getName());
                if("modloader".equals(group)?!file.isDirectory():!file.isFile())continue;
                base(group,file.getName());
                slots.add(new Slot(file,group));
            }catch(IOException|IllegalArgumentException invalid){/* unrelated or malformed slot */}
        }
        slots.sort(Comparator.comparingLong((Slot entry)->entry.removed).reversed()
            .thenComparing(entry->entry.file.getParentFile().getName()));
        return slots;
    }
    static File restore(File parent,File target,Slot expected)throws IOException{
        for(Slot slot:list(parent,expected.group)){
            if(!slot.file.equals(expected.file)||slot.size!=expected.size||slot.modified!=expected.modified||
                    slot.removed!=expected.removed)continue;
            String name=base(slot.group,slot.file.getName());
            WebModFiles.rejectCollision(target,name);
            boolean pack="modloader".equals(slot.group);
            File dest=WebMods.directChild(target,pack?name:name+ModManager.DISABLED_SUFFIX);
            WebModFiles.move(slot.file,dest);
            // The empty slot is harmless if the filesystem refuses to remove it.
            slot.file.getParentFile().delete();
            return dest;
        }
        throw new IllegalStateException("Backup changed. Refresh and try again.");
    }
}
