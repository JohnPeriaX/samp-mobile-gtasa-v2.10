package com.sampmobile.launcher.web;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

public class WebModBackupsTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private File app,root,backup;
    @Before public void setup()throws Exception{
        app=temp.newFolder();root=temp.newFolder();backup=WebModFiles.directory(app,".web-mod-backup");
    }
    private WebModBackups.Slot remove(String group,String name)throws Exception{
        File f=new File(root,name); Files.write(f.toPath(),new byte[]{1,2,3});
        WebModFiles.quarantine(f,backup,group);
        return WebModBackups.list(app,group).get(0);
    }
    @Test public void scriptRestoredDisabledOnce()throws Exception{
        WebModBackups.Slot s=remove("monet_scripts","demo.lua");
        File restored=WebModBackups.restore(app,root,s);
        assertEquals("demo.lua.disabled",restored.getName());
        assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(restored.toPath()));
        assertTrue(WebModBackups.list(app,"monet_scripts").isEmpty());
        try{WebModBackups.restore(app,root,s);fail();}catch(IllegalStateException expected){}
    }
    @Test public void preservesPackTree()throws Exception{
        File pack=WebModFiles.directory(root,"Vehicles");
        Files.write(new File(pack,"readme.txt").toPath(),new byte[]{4});
        WebModFiles.quarantine(pack,backup,"modloader");
        File dest=WebModBackups.restore(app,root,WebModBackups.list(app,"modloader").get(0));
        assertArrayEquals(new byte[]{4},Files.readAllBytes(new File(dest,"readme.txt").toPath()));
    }
    @Test public void collisionKeepsBoth()throws Exception{
        WebModBackups.Slot s=remove("cleo_scripts","note.fxt.disabled");
        Files.write(new File(root,"note.fxt").toPath(),new byte[]{9});
        try{WebModBackups.restore(app,root,s);fail();}catch(IOException expected){}
        assertTrue(s.file.isFile());assertEquals(1,new File(root,"note.fxt").length());
    }
    @Test public void rejectsChangedSlot()throws Exception{
        WebModBackups.Slot s=remove("aml_scripts","test.so.disabled");
        Files.write(s.file.toPath(),new byte[]{4,5});
        try{WebModBackups.restore(app,root,s);fail();}catch(IllegalStateException expected){}
        assertTrue(s.file.exists());
    }
    @Test public void ignoresUnknownAndMultiEntryFolders()throws Exception{
        WebModBackups.Slot s=remove("monet_scripts","demo.lua");
        File folder=s.file.getParentFile();
        assertTrue(new File(folder,"other.lua").createNewFile());
        File unrelated=WebModFiles.directory(folder.getParentFile(),"other");
        assertTrue(new File(unrelated,"test.lua").createNewFile());
        assertTrue(WebModBackups.list(app,"monet_scripts").isEmpty());
    }
}
