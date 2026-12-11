package app.projectv7.wrapper;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class GuestRomImporterTest {
 public static void main(String[] args)throws Exception{
  File root=Files.createTempDirectory("pv7-rom").toFile();
  int count=0;
  for(String name:new String[]{"Game.z64","Game.n64","Game.v64"}){
   byte[] data=new byte[64];data[0]=(byte)0x80;data[1]=0x37;data[2]=0x12;data[3]=0x40;
   File dst=GuestRomImporter.copy(new ByteArrayInputStream(data),root,name);
   if(!Arrays.equals(Files.readAllBytes(dst.toPath()),data))throw new AssertionError(name);
   count++;
   try{GuestRomImporter.copy(new ByteArrayInputStream(data),root,name);throw new AssertionError("overwrite");}catch(IOException expected){count++;}
  }
  for(String name:new String[]{"bad.z64","../escape.z64","x.exe","a/b.n64","a\\b.v64"}){
   try{GuestRomImporter.copy(new ByteArrayInputStream(new byte[64]),root,name);throw new AssertionError(name);}catch(IOException expected){count++;}
  }
  System.out.println(count+" ROM importer checks passed");
 }
}
