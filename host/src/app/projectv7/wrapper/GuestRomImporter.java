package app.projectv7.wrapper;
import java.io.*;
import java.util.Locale;
final class GuestRomImporter {
 static File copy(InputStream stream, File files, String name) throws IOException {
  if(stream==null || name==null || name.length()>200 || name.startsWith(".") || name.contains("/") || name.contains("\\") || name.indexOf(0)>=0 || !name.toLowerCase(Locale.ROOT).matches(".+\\.(z64|n64|v64)")) throw new IOException("Choose a .z64, .n64 or .v64 ROM.");
  File dir=new File(files,"GuestSharedStorage/files/ROMs");
  if(!dir.getCanonicalPath().startsWith(files.getCanonicalPath()+File.separator))throw new IOException("Unsafe ROM folder.");
  if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create ROM folder.");
  File dst=new File(dir,name);
  if(dst.exists())throw new IOException("ROM already exists.");
  File tmp=File.createTempFile(".rom-",".part",dir);
  try {
   DataInputStream in=new DataInputStream(stream);
   int magic=in.readInt();
   if(magic!=0x80371240&&magic!=0x37804012&&magic!=0x40123780)throw new IOException("Invalid N64 ROM header.");
   long size=4;
   try(FileOutputStream f=new FileOutputStream(tmp); DataOutputStream out=new DataOutputStream(new BufferedOutputStream(f))){
    out.writeInt(magic); byte[] buf=new byte[65536]; int n;
    while((n=in.read(buf))!=-1){size+=n;if(size>67108864L)throw new IOException("ROM too large.");out.write(buf,0,n);}
    if(size<64)throw new IOException("Incomplete ROM.");
    out.flush(); f.getFD().sync();
   }
   java.nio.file.Files.move(tmp.toPath(),dst.toPath());
   return dst;
  }finally{tmp.delete();}
 }
}
