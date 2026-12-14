import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import java.util.*;
public class VerifyRange {
 public static void main(String[] args) throws Exception {
  var ref=new ImmutableMethodReference("Landroid/app/Activity;","requestPermissions",Arrays.asList("[Ljava/lang/String;","I"),"V");
  Instruction i=new ImmutableInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE,3,20,ref);
  var redirect=dev.armbat.GuestDex.class.getDeclaredMethod("redirect",Instruction.class,kotlin.jvm.functions.Function1.class,boolean.class);
  redirect.setAccessible(true);
  Instruction result=(Instruction)redirect.invoke(dev.armbat.GuestDex.INSTANCE,i,(kotlin.jvm.functions.Function1<String,Boolean>)t->t.equals("Landroid/app/Activity;"),false);
  if(result.getOpcode()!=Opcode.INVOKE_STATIC_RANGE)throw new AssertionError(result);
  var range=(RegisterRangeInstruction)result;
  if(range.getStartRegister()!=20||range.getRegisterCount()!=3)throw new AssertionError("registers changed");
  if(!((ReferenceInstruction)result).getReference().toString().equals("Ldev/armbat/GuestPermissions;->requestPermissions(Landroid/app/Activity;[Ljava/lang/String;I)V"))throw new AssertionError("target");
  System.out.println("PASS register range");
 }
}
