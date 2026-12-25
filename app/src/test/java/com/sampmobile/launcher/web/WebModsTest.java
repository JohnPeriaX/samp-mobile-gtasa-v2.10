package com.sampmobile.launcher.web;
import com.sampmobile.launcher.utils.ModManager;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;
public class WebModsTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void toggleRoundTrip()throws Exception{
        File root=temp.newFolder();File f=new File(root,"test.lua");
        Files.write(f.toPath(),new byte[]{1,2,3});
        File off=WebMods.renameEnabled(root,f.getName(),false);
        assertFalse(f.exists());assertEquals("test.lua.disabled",off.getName());
        File on=WebMods.renameEnabled(root,off.getName(),true);
        assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(on.toPath()));
    }
    @Test public void collisionKeepsBothFiles()throws Exception{
        File root=temp.newFolder(),a=new File(root,"x.lua"),b=new File(root,"x.lua.disabled");
        Files.write(a.toPath(),new byte[]{1});Files.write(b.toPath(),new byte[]{2});
        try{WebMods.renameEnabled(root,a.getName(),false);fail("collision allowed");}catch(IllegalStateException expected){}
        assertArrayEquals(new byte[]{1},Files.readAllBytes(a.toPath()));
        assertArrayEquals(new byte[]{2},Files.readAllBytes(b.toPath()));
    }
    @Test public void rejectsTraversal()throws Exception{
        File root=temp.newFolder();
        for(String name:new String[]{"..","../x","a/b","a"+(char)92+"b","."}){
            try{WebMods.directChild(root,name);fail("accepted "+name);}catch(IOException expected){}
        }
    }
    @Test public void movesPriority(){
        ModManager.ModLoaderEntry a=new ModManager.ModLoaderEntry(),b=new ModManager.ModLoaderEntry(),c=new ModManager.ModLoaderEntry();
        List<ModManager.ModLoaderEntry> list=new ArrayList<>(Arrays.asList(a,b,c));
        WebMods.movePriority(list,1,-1);
        assertSame(b,list.get(0));assertSame(a,list.get(1));
        assertEquals(30,b.priority);assertEquals(20,a.priority);assertEquals(10,c.priority);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsInvalidPriority(){
        WebMods.movePriority(Collections.singletonList(new ModManager.ModLoaderEntry()),0,-1);
    }
    @Test public void allowsKnownSafeBoolean(){
        ModManager.JPatchOption o=new ModManager.JPatchOption("Gameplay","Fix","Fix","",true,"1",true);
        assertEquals("1",WebMods.checkedJPatchValue(o,true));assertEquals("0",WebMods.checkedJPatchValue(o,false));
    }
    @Test public void rejectsConflictingAndCustomOptions(){
        ModManager.JPatchOption o=new ModManager.JPatchOption("Gameplay","Conflict","Conflict","",false,"0",true);
        assertEquals("0",WebMods.checkedJPatchValue(o,false));
        try{WebMods.checkedJPatchValue(o,true);fail("Conflict enabled");}catch(IllegalArgumentException expected){}
        o.fromKnownCatalog=false;
        try{WebMods.checkedJPatchValue(o,false);fail("Unknown option accepted");}catch(IllegalArgumentException expected){}
    }
}
