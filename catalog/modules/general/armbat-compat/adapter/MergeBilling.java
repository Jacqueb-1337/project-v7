import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import java.io.*;
import java.util.*;
public class MergeBilling {
 static boolean binding(Method m){return m.getName().equals("bindService")&&m.getParameterTypes().toString().equals("[Landroid/content/Intent;, Landroid/content/ServiceConnection;, I]")&&m.getReturnType().equals("Z");}
 public static void main(String[] a)throws Exception{
 var old=DexFileFactory.loadDexFile(a[0],null);var fix=DexFileFactory.loadDexFile(a[1],null);String ctx="Ldev/armbat/GuestLauncher$GuestContext;",helper="Ldev/armbat/GuestPlayBilling;";
 ClassDef helperDef=null;Method newMethod=null;
 for(var c:fix.getClasses()){if(c.getType().equals(helper))helperDef=c;if(c.getType().equals(ctx))for(var m:c.getMethods())if(binding(m))newMethod=m;}
 if(helperDef==null||newMethod==null||newMethod.getImplementation()==null)throw new Exception("Missing patch method/helper");
 for(var i:newMethod.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r){String v=r.getReference().toString();System.out.println("Binding reference: "+v);if(v.contains("ExternalSynthetic")||v.contains("$lambda$"))throw new Exception("Unexpected synthetic dependency");}
 var pool=new DexPool(old.getOpcodes());Set<String> expected=new TreeSet<>();int replaced=0;
 for(var c:old.getClasses()){expected.add(c.getType());if(c.getType().equals(helper))throw new Exception("Helper exists");if(c.getType().equals(ctx)){List<Method> methods=new ArrayList<>();for(var m:c.getMethods()){if(binding(m)){methods.add(new ImmutableMethod(m.getDefiningClass(),m.getName(),m.getParameters(),m.getReturnType(),m.getAccessFlags(),m.getAnnotations(),m.getHiddenApiRestrictions(),newMethod.getImplementation()));replaced++;}else methods.add(m);}pool.internClass(new ImmutableClassDef(c.getType(),c.getAccessFlags(),c.getSuperclass(),c.getInterfaces(),c.getSourceFile(),c.getAnnotations(),c.getFields(),methods));}else pool.internClass(c);}
 if(replaced!=1)throw new Exception("Expected one replacement, got "+replaced);pool.internClass(helperDef);expected.add(helper);
 var out=new FileDataStore(new File(a[2]));try{pool.writeTo(out);}finally{out.close();}
 var verify=DexFileFactory.loadDexFile(a[2],null);Set<String> actual=new TreeSet<>();for(var c:verify.getClasses())actual.add(c.getType());if(!actual.equals(expected))throw new Exception("Unexpected class inventory");System.out.println("Verified "+actual.size()+" classes; one method replaced, one helper added.");
 }
}
