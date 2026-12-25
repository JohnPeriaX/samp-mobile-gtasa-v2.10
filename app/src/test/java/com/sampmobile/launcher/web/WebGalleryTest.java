package com.sampmobile.launcher.web;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

public class WebGalleryTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void filtersAndSortsOnlyScreens()throws Exception{
        File app=temp.getRoot(),dir=temp.newFolder("SAMP","screens");
        for(String name:new String[]{"1.jpg","2.PNG",".hidden.png","other.log","script.jpeg.exe"}){
            File f=new File(dir,name);Files.write(f.toPath(),new byte[]{1});
            assertTrue(f.setLastModified(name.equals("2.PNG")?20000000L:10000000L));
        }
        assertTrue(new File(dir,"empty.jpg").createNewFile());
        Files.write(new File(app,"outside.jpg").toPath(),new byte[]{1});
        List<WebGallery.Shot> shots=WebGallery.list(app);
        assertEquals(2,shots.size());assertEquals("2.PNG",shots.get(0).file.getName());
    }
    @Test public void rejectsStaleShot()throws Exception{
        File f=temp.newFile("test.jpg");Files.write(f.toPath(),new byte[]{1});
        WebGallery.Shot shot=new WebGallery.Shot(f);
        assertEquals(f,shot.check());Files.write(f.toPath(),new byte[]{1,2});
        try{shot.check();fail();}catch(IOException expected){}
    }
    @Test public void sampleBoundsLongSide()throws Exception{
        assertEquals(1,WebGallery.sample(320,180,384));
        assertEquals(4,WebGallery.sample(3840,2160,1280));
        assertEquals(8,WebGallery.sample(900,1600,384));
        try{WebGallery.sample(0,1920,384);fail();}catch(IOException expected){}
        try{WebGallery.sample(100000,100,384);fail();}catch(IOException expected){}
    }
}
