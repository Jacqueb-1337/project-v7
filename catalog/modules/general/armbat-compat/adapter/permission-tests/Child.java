package fixture;
public class Child extends Parent {
 public void cross(String[] p,int c){requestPermissions(p,c);}
 public void reflected(android.app.Activity a,String[] p,int c) throws Exception {
  android.app.Activity.class.getMethod("requestPermissions",String[].class,int.class).invoke(a,p,c);
 }
 public Object unrelatedReflect(java.lang.reflect.Method m,Object o,Object[] a) throws Exception {
  return m.invoke(o,a);
 }
}
