import java.io.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
public class VerifyGms {
 public static void main(String[] a) throws Exception {
  File f=new File(a[0]);
  dev.armbat.GuestDex.INSTANCE.rewrite(f,"com.aim.racing",f.getParentFile(),f.getParentFile(),"/fixture/cpuinfo",null);
  for(ClassDef c:DexFileFactory.loadDexFile(f,Opcodes.getDefault()).getClasses())
   if(c.getType().equals("Lcom/google/android/gms/common/GooglePlayServicesUtil;"))
    for(Method m:c.getMethods()) if(m.getName().equals("getErrorDialog") && m.getParameters().size()==4){
     var it=m.getImplementation().getInstructions().iterator();
     if(it.next().getOpcode()!=Opcode.CONST_4)throw new AssertionError("missing guard");
     var branch=(OffsetInstruction)it.next(); if(branch.getCodeOffset()!=7)throw new AssertionError("branch offset "+branch.getCodeOffset());
     var call=(ReferenceInstruction)it.next();
     if(!call.getReference().toString().contains("optionalMissingServicesDialog"))throw new AssertionError(call.getReference());
     if(it.next().getOpcode()!=Opcode.MOVE_RESULT_OBJECT || it.next().getOpcode()!=Opcode.RETURN_OBJECT || !it.hasNext())throw new AssertionError("body");
     System.out.println("PASS original DEX guarded optional dialog"); return;
    }
  throw new AssertionError("method missing");
 }
}
