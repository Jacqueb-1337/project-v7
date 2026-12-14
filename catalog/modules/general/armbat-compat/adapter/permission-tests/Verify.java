import java.io.*;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
public class Verify {
 public static void main(String[] a) throws Exception {
  File f=new File(a[0]);
  dev.armbat.GuestDex.INSTANCE.rewrite(f,"fixture",f.getParentFile(),f.getParentFile(),"/fixture/cpuinfo",null);
  Map<String,String> seen=new TreeMap<>();
  for(ClassDef c:DexFileFactory.loadDexFile(f,Opcodes.getDefault()).getClasses())
   for(Method m:c.getMethods()) if(m.getImplementation()!=null)
    for(Instruction i:m.getImplementation().getInstructions())
     if(i instanceof ReferenceInstruction && ((ReferenceInstruction)i).getReference() instanceof MethodReference){
      MethodReference ref=(MethodReference)((ReferenceInstruction)i).getReference();
      if(ref.getName().equals("requestPermissions")){
       seen.put(m.getName(),ref.getDefiningClass()+":"+i.getOpcode().name());
       System.out.println(m.getName()+" "+ref+" "+i.getOpcode());
      }
     }
  for(String name:Arrays.asList("direct","inherited"))
   if(!"Ldev/armbat/GuestPermissions;:INVOKE_STATIC".equals(seen.get(name))) throw new AssertionError(name+" "+seen);
  if(!"Lfixture/PermissionFixture$Other;:INVOKE_VIRTUAL".equals(seen.get("unrelated"))) throw new AssertionError(seen);
  System.out.println("PASS 3/3");
 }
}
