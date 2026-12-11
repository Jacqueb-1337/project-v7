package app.projectv7.wrapper;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.MessageDigest;
final class N64oidGuestPatch {
 private static final String LIB="lib/armeabi-v7a/libmupen64plus-core.so";
 static void apply(File apk) throws Exception {
  File tmp=File.createTempFile("n64oid-",".apk",apk.getParentFile());
  try{
   try(ZipFile zip=new ZipFile(apk);ZipOutputStream out=new ZipOutputStream(new FileOutputStream(tmp))){
    ZipEntry lib=zip.getEntry(LIB);
    if(lib==null||lib.getSize()<0x77d2c||lib.getSize()>16777216)throw new IOException("Unsupported N64oid core");
    byte[] bytes=new byte[(int)lib.getSize()];
    try(DataInputStream in=new DataInputStream(zip.getInputStream(lib))){in.readFully(bytes);}
    StringBuilder hash=new StringBuilder();
    for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))hash.append(String.format(Locale.ROOT,"%02x",b&255));
    if(!hash.toString().equals("8cb644725b6a95e823c96b59e80af8f57de82cb542497f98534498a091320dbe"))throw new IOException("Unsupported N64oid core hash");
    for(int offset:new int[]{0x77ba4,0x77d28}){
     if(bytes[offset]!=1||bytes[offset+1]!=0x50||bytes[offset+2]!=(byte)0xa0||bytes[offset+3]!=(byte)0xe1)throw new IOException("Unexpected branch instructions");
     bytes[offset]=4;bytes[offset+1]=(byte)0xf0;
    }
    Enumeration<? extends ZipEntry> entries=zip.entries();
    byte[] buffer=new byte[65536];
    while(entries.hasMoreElements()){
     ZipEntry src=entries.nextElement();
     String name=src.getName();
     if(name.startsWith("META-INF/"))continue;
     ZipEntry dest=new ZipEntry(name);
     dest.setMethod(src.getMethod());
     if(src.getMethod()==ZipEntry.STORED){
      if(name.equals(LIB)){CRC32 crc=new CRC32();crc.update(bytes);dest.setSize(bytes.length);dest.setCrc(crc.getValue());}
      else{dest.setSize(src.getSize());dest.setCrc(src.getCrc());}
     }
     out.putNextEntry(dest);
     if(name.equals(LIB))out.write(bytes);
     else try(InputStream in=zip.getInputStream(src)){int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);}
     out.closeEntry();
    }
   }
   java.nio.file.Files.move(tmp.toPath(),apk.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
  }finally{tmp.delete();}
 }
}
