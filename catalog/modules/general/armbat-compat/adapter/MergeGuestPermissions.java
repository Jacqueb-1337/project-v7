import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import java.io.File;
import java.util.*;
public class MergeGuestPermissions {
    static boolean family(String t, String name) {
        String p = "Ldev/armbat/" + name;
        return t.equals(p + ";") || t.startsWith(p + "$");
    }
    static boolean changed(String t) {
        return family(t, "GuestDex") || family(t, "GuestPermissions");
    }
    static Set<String> api(ClassDef c) {
        Set<String> result = new TreeSet<>();
        for (Method m : c.getMethods()) {
            if ((m.getAccessFlags() & 5) != 0 && (m.getAccessFlags() & 0x1000) == 0)
                result.add(m.getName() + m.getParameterTypes() + m.getReturnType());
        }
        return result;
    }
    static Map<String, ClassDef> index(DexFile dex) {
        Map<String, ClassDef> result = new TreeMap<>();
        for (ClassDef c : dex.getClasses())
            if (result.put(c.getType(), c) != null) throw new AssertionError("Duplicate class");
        return result;
    }
    public static void main(String[] args) throws Exception {
        DexFile old = DexFileFactory.loadDexFile(args[0], null);
        Map<String, ClassDef> before = index(old);
        Map<String, ClassDef> patch = index(DexFileFactory.loadDexFile(args[1], null));
        String main = "Ldev/armbat/GuestDex;";
        if (!patch.containsKey(main) || !patch.containsKey("Ldev/armbat/GuestPermissions;"))
            throw new AssertionError("Missing permission implementation");
        if (!api(patch.get(main)).containsAll(api(before.get(main))))
            { Set<String> missing = api(before.get(main)); missing.removeAll(api(patch.get(main))); throw new AssertionError("GuestDex public ABI changed: " + missing); }
    for (String t : patch.keySet())
        if (!changed(t)) throw new AssertionError("Unexpected replacement: " + t);
    Set<String> removed = new TreeSet<>();
    for (String t : before.keySet())
        if (changed(t) && !patch.containsKey(t)) removed.add(t);
    Set<String> removedMethods = new TreeSet<>();
    Set<String> replacementMethods = new TreeSet<>();
    for (ClassDef c : patch.values()) for (Method m : c.getMethods()) replacementMethods.add(m.toString());
    for (ClassDef c : before.values()) if (changed(c.getType()))
        for (Method m : c.getMethods()) if (!replacementMethods.contains(m.toString())) removedMethods.add(m.toString());
    for (ClassDef c : before.values()) {
        if (changed(c.getType())) continue;
        for (Method m : c.getMethods()) {
            if (m.getImplementation() == null) continue;
            for (var i : m.getImplementation().getInstructions()) {
                if (!(i instanceof ReferenceInstruction)) continue;
                var ref = ((ReferenceInstruction)i).getReference();
                String owner = ref instanceof MethodReference
                    ? ((MethodReference)ref).getDefiningClass()
                    : ref instanceof TypeReference ? ((TypeReference)ref).getType() : "";
                if (removed.contains(owner)) throw new AssertionError("External reference to removed class " + owner);
                    if (ref instanceof MethodReference && removedMethods.contains(ref.toString())) throw new AssertionError("External reference to removed method " + ref);
            }
        }
    }
    Map<String, ClassDef> merged = new TreeMap<>(before);
    merged.keySet().removeIf(MergeGuestPermissions::changed);
    merged.putAll(patch);
    DexPool pool = new DexPool(old.getOpcodes());
    merged.values().forEach(pool::internClass);
    FileDataStore out = new FileDataStore(new File(args[2]));
    try { pool.writeTo(out); } finally { out.close(); }
    if (!index(DexFileFactory.loadDexFile(args[2], null)).keySet().equals(merged.keySet()))
        throw new AssertionError("Inventory mismatch");
    System.out.println("PASS inventory " + before.size() + " -> " + merged.size());
    }
}
