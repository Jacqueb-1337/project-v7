import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import java.io.*;
import java.util.*;

public class MergeLegacyFocus {
    static final String LAUNCHER="Ldev/armbat/GuestLauncher;", HELPER="Ldev/armbat/Pv7LegacyFocus;";
    static final String PREPARED="Ldev/armbat/GuestLauncher$Prepared;";
    static BuilderInstruction35c call(String name, int count, int reg) {
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,count,reg,0,0,0,0,
            new ImmutableMethodReference(HELPER,name,count==1?List.of("I"):List.of(),"V"));
    }
    static Method replace(Method m, MutableMethodImplementation body) {
        return new ImmutableMethod(m.getDefiningClass(),m.getName(),m.getParameters(),m.getReturnType(),
            m.getAccessFlags(),m.getAnnotations(),m.getHiddenApiRestrictions(),body);
    }
    public static void main(String[] args) throws Exception {
        var old=DexFileFactory.loadDexFile(args[0],null);
        var patch=DexFileFactory.loadDexFile(args[1],null);
        if(patch.getClasses().size()!=1) throw new Exception("Unexpected helper inventory");
        var helper=patch.getClasses().iterator().next();
        if(!helper.getType().equals(HELPER)) throw new Exception("Wrong helper type");
        var pool=new DexPool(old.getOpcodes()); int starts=0,ends=0;
        Set<String> expected=new TreeSet<>();
        for(var c:old.getClasses()) {
            expected.add(c.getType());
            if(c.getType().equals(HELPER)) throw new Exception("Already patched");
            if(!c.getType().equals(LAUNCHER)){pool.internClass(c);continue;}
            List<Method> methods=new ArrayList<>();
            for(var m:c.getMethods()) {
                if(m.getName().equals("start")&&m.getParameterTypes().size()==1&&m.getParameterTypes().get(0).toString().equals(PREPARED)) {
                    var b=new MutableMethodImplementation(m.getImplementation());
                    int pos=-1, reg=-1;
                    var ins=b.getInstructions();
                    for(int i=0;i+1<ins.size();i++) {
                        if(ins.get(i) instanceof ReferenceInstruction r && r.getReference().toString().equals(PREPARED+"->getTargetSdk()I") && ins.get(i).getOpcode()==Opcode.INVOKE_VIRTUAL && ins.get(i+1).getOpcode()==Opcode.MOVE_RESULT) {
                            if(pos!=-1)throw new Exception("Ambiguous target SDK");pos=i+2;reg=((OneRegisterInstruction)ins.get(i+1)).getRegisterA();
                        }
                    }
                    if(pos<0||reg>15)throw new Exception("Unexpected target SDK register");
                    b.addInstruction(pos,call("begin",1,reg));methods.add(replace(m,b));starts++;
                } else if(m.getName().equals("endWorld")&&m.getParameterTypes().isEmpty()){
                    var b=new MutableMethodImplementation(m.getImplementation());b.addInstruction(0,call("restore",0,0));
                    methods.add(replace(m,b));ends++;
                } else methods.add(m);
            }
            pool.internClass(new ImmutableClassDef(c.getType(),c.getAccessFlags(),c.getSuperclass(),c.getInterfaces(),c.getSourceFile(),c.getAnnotations(),c.getFields(),methods));
        }
        if(starts!=1||ends!=1)throw new Exception("Unexpected hook count: "+starts+"/"+ends);
        pool.internClass(helper);expected.add(HELPER);
        var out=new FileDataStore(new File(args[2]));try{pool.writeTo(out);}finally{out.close();}
        var verified=DexFileFactory.loadDexFile(args[2],null);Set<String> actual=new TreeSet<>();int hooks=0;
        for(var c:verified.getClasses()){actual.add(c.getType());if(c.getType().equals(LAUNCHER))for(var m:c.getMethods())if(m.getImplementation()!=null)for(var i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r && r.getReference().toString().startsWith(HELPER+"->"))hooks++;}
        if(!actual.equals(expected)||hooks!=2)throw new Exception("DEX verification failed");
        System.out.println("Verified "+actual.size()+" classes; exactly two launcher hooks and one helper");
    }
}
