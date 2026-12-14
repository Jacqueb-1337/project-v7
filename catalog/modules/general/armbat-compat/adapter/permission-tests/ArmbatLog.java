package dev.armbat;
public final class ArmbatLog {
 public static final ArmbatLog INSTANCE = new ArmbatLog();
 public void i(String t,String m){System.out.println(m);}
 public void w(String t,String m){System.out.println(m);}
}
