package app.projectv7.wrapper;

import android.app.Activity;
import android.content.Context;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/**
 * Module-defined DEX backend launcher. The host knows only this contract:
 * backend classes are supplied by the selected module and expose
 * GuestLauncher(Activity).launch(String, Function1).
 */
public final class Pv7BackendDispatcher {
    private Pv7BackendDispatcher() {}

    public static boolean launch(Context context, String packageName, String[] dexAssets,
                                 String[] nativeAssets, Function1<Object, Unit> callback) {
        try {
            File root = new File(context.getFilesDir(), "pv7-backends");
            File dexDir = new File(root, "dex");
            File libDir = new File(root, "armbat/app-libs");
            dexDir.mkdirs();
            libDir.mkdirs();

            for (String asset : dexAssets) {
                copyAsset(context, asset, new File(dexDir, new File(asset).getName()));
            }
            for (String asset : nativeAssets) {
                File target = new File(libDir, new File(asset).getName());
                copyAsset(context, asset, target);
                System.load(target.getAbsolutePath());
            }

            File platform = new File(dexDir, "guestplatform.dex");
            File launcherDex = new File(dexDir, "classes2.dex");
            DexClassLoader loader = new DexClassLoader(
                    launcherDex.getAbsolutePath() + ":" + platform.getAbsolutePath(),
                    dexDir.getAbsolutePath(), libDir.getAbsolutePath(),
                    context.getClassLoader()
            );
            Class<?> launcherClass = loader.loadClass("dev.armbat.GuestLauncher");
            Constructor<?> constructor = launcherClass.getConstructor(Activity.class);
            Object launcher = constructor.newInstance((Activity) context);
            Method launch = launcherClass.getMethod("launch", String.class, Function1.class);
            launch.invoke(launcher, packageName, callback);
            return true;
        } catch (Throwable failure) {
            android.util.Log.e("PV7HOST", "Module backend launch failed", failure);
            return false;
        }
    }

    private static void copyAsset(Context context, String asset, File target) throws Exception {
        target.getParentFile().mkdirs();
        try (InputStream in = context.getAssets().open(asset);
             FileOutputStream out = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (read > 0) out.write(buffer, 0, read);
            }
        }
    }
}
