package app.projectv7.wrapper;

import java.util.Properties;

/** Selects the opt-in N64oid back-to-menu remap from the game compatibility module. */
final class N64oidBackPolicy {
    private N64oidBackPolicy() {}

    private static final String PACKAGE = "com.androidemu.n64";
    private static final String EMULATOR_ACTIVITY = "com.androidemu.n64.EmulatorActivity";

    static boolean menuEnabled(Properties properties, String guestPackage) {
        return PACKAGE.equals(guestPackage) && properties != null
                && Boolean.parseBoolean(properties.getProperty("backToMenu", "false"));
    }

    static boolean isEmulatorActivity(String className) {
        return EMULATOR_ACTIVITY.equals(className);
    }
}
