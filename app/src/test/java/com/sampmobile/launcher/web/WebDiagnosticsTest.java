package com.sampmobile.launcher.web;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import static org.junit.Assert.*;
public class WebDiagnosticsTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void omitsCredentialsAndNonErrors(){
        String log="INFO hello\nW/Client warning\nERROR password=example\nERROR https://invalid\nFATAL token=abc\nERROR 127.0.0.1\nE/Client failed";
        assertEquals("W/Client warning\nE/Client failed",WebDiagnostics.filtered(log));
    }
    @Test public void excludesPartialFirstLine()throws Exception{
        File f=temp.newFile();
        char[] chars=new char[18000];Arrays.fill(chars,'x');
        Files.write(f.toPath(),("error token="+new String(chars)+" ERROR trailing\nWARN last").getBytes("UTF-8"));
        assertEquals("WARN last",WebDiagnostics.tail(f));
    }
}
