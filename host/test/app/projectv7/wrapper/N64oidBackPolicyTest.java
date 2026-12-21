package app.projectv7.wrapper;

import java.util.Properties;

public class N64oidBackPolicyTest {
    public static void main(String[] args) {
        Properties enabled = new Properties();
        enabled.setProperty("romFolder", "ROMs");
        enabled.setProperty("backToMenu", "true");
        check(!N64oidBackPolicy.menuEnabled(null, "com.androidemu.n64"));
        check(!N64oidBackPolicy.menuEnabled(enabled, "com.other.game"));
        check(N64oidBackPolicy.menuEnabled(enabled, "com.androidemu.n64"));
        Properties disabled = new Properties();
        disabled.setProperty("backToMenu", "false");
        check(!N64oidBackPolicy.menuEnabled(disabled, "com.androidemu.n64"));
        Properties legacy = new Properties();
        legacy.setProperty("romFolder", "ROMs");
        check(!N64oidBackPolicy.menuEnabled(legacy, "com.androidemu.n64"));
        check(N64oidBackPolicy.isEmulatorActivity("com.androidemu.n64.EmulatorActivity"));
        check(!N64oidBackPolicy.isEmulatorActivity("com.androidemu.n64.MainActivity"));
        check(!N64oidBackPolicy.isEmulatorActivity(null));
        System.out.println("8 N64oid back policy checks passed");
    }

    static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
