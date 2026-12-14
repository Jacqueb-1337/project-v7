import java.io.*;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
public class VerifyMulti {
 public static void main(String[] a) throws Exception {
  File first=new File(a[0]), second=new File(a[1]);
  dev.armbat.GuestDex.INSTANCE.rewriteArchiveFiles(Arrays.asList(first,second),"fixture",first.getParentFile(),first.getParentFile(),"/fixture/cpuinfo",null);
  Map<String,String> seen=new TreeMap<>();
  for(ClassDef c:DexFileFactory.loadDexFile(second,Opcodes.getDefault()).getClasses())
   for(Method m:c.getMethods()) if(m.getImplementation()!=null)
    for(Instruction i:m.getImplementation().getInstructions())
     if(i instanceof ReferenceInstruction && ((ReferenceInstruction)i).getReference() instanceof MethodReference){
      MethodReference ref=(MethodReference)((ReferenceInstruction)i).getReference();
      if(ref.getName().equals("requestPermissions")||ref.getName().equals("invoke")){
       seen.put(m.getName(),ref.getDefiningClass()+":"+i.getOpcode().name());
       System.out.println(m.getName()+" "+ref+" "+i.getOpcode());
      }
     }
  for(String name:Arrays.asList("cross","reflected"))
   if(!"Ldev/armbat/GuestPermissions;:INVOKE_STATIC".equals(seen.get(name))) throw new AssertionError(name+" "+seen);
  if(!"Ljava/lang/reflect/Method;:INVOKE_VIRTUAL".equals(seen.get("unrelatedReflect"))) throw new AssertionError(seen);
  System.out.println("PASS multidex and reflection 3/3");
 }
}
