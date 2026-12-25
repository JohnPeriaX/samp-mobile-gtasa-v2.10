package com.sampmobile.launcher.web;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.Files;
import java.util.zip.*;
import static org.junit.Assert.*;

public class WebModFilesTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void acceptsOnlySelectedLoaderTypes()throws Exception{
        assertEquals("Test.SO",WebModFiles.checkedName("aml_scripts","Test.SO"));
        assertEquals("pack.zip",WebModFiles.checkedName("modloader","pack.zip"));
        assertEquals("hello.lua",WebModFiles.checkedName("monet_scripts","hello.lua"));
        assertEquals("test.fxt",WebModFiles.checkedName("cleo_scripts","test.fxt"));
        for(String name:new String[]{"../test.lua","test.lua.disabled","a\\b.lua","bad\n.lua","test.so"," test.lua"}){
            try{WebModFiles.checkedName("monet_scripts",name);fail(name);}catch(IOException expected){}
        }
    }
    @Test public void preservesExistingEnabledAndDisabledFiles()throws Exception{
        File root=temp.newFolder(); File installed=new File(root,"Test.lua.disabled");
        Files.write(installed.toPath(),new byte[]{7});
        try{WebModFiles.rejectCollision(root,"test.lua");fail();}catch(IOException expected){}
        assertArrayEquals(new byte[]{7},Files.readAllBytes(installed.toPath()));
    }
    private InputStream zip(String... paths)throws Exception{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        try(ZipOutputStream out=new ZipOutputStream(data)){
            for(String path:paths){out.putNextEntry(new ZipEntry(path));out.write(new byte[]{1,2,3});out.closeEntry();}
        }
        return new ByteArrayInputStream(data.toByteArray());
    }
    @Test public void unpacksNestedFiles()throws Exception{
        File root=temp.newFolder();
        assertEquals(2,WebModFiles.unpack(zip("models/a.dff","textures/b.txd"),root,6,2));
        assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(new File(root,"models/a.dff").toPath()));
    }
    @Test public void rejectsTraversalAndAbsolute()throws Exception{
        for(String path:new String[]{"../escape","/absolute","a/../../escape","a\\escape","C:/escape"}){
            File dir=temp.newFolder();
            try{WebModFiles.unpack(zip(path),dir,64,8);fail(path);}catch(IOException expected){}
        }
    }
    @Test public void rejectsEntryAndByteLimits()throws Exception{
        try{WebModFiles.unpack(zip("a","b"),temp.newFolder(),64,1);fail();}catch(IOException expected){}
        try{WebModFiles.unpack(zip("a"),temp.newFolder(),2,2);fail();}catch(IOException expected){}
    }
    @Test public void rejectsDirectoryPayload()throws Exception{
        try{WebModFiles.unpack(zip("dir/"),temp.newFolder(),64,8);fail();}catch(IOException expected){}
    }
    @Test public void rejectsCaseInsensitiveDuplicate()throws Exception{
        try{WebModFiles.unpack(zip("a","A"),temp.newFolder(),64,8);fail();}catch(IOException expected){}
    }
    @Test public void quarantinePreservesFile()throws Exception{
        File root=temp.newFolder(),backup=temp.newFolder();
        File orig=new File(root,"script.lua");Files.write(orig.toPath(),new byte[]{8,9});
        File saved=WebModFiles.quarantine(orig,backup,"monet_scripts");
        assertFalse(orig.exists());assertEquals("script.lua",saved.getName());
        assertArrayEquals(new byte[]{8,9},Files.readAllBytes(saved.toPath()));
        assertTrue(saved.getCanonicalPath().startsWith(backup.getCanonicalPath()+File.separator));
    }
    @Test public void validatesPackageName(){
        assertEquals("com.rockstargames.gtasa",WebMods.checkedPackage("com.rockstargames.gtasa"));
        for(String name:new String[]{"package","com..test","a.b\nx=y","a.1b","a/b.c"}){
            try{WebMods.checkedPackage(name);fail(name);}catch(IllegalArgumentException expected){}
        }
    }
}
