package app.projectv7.wrapper;

import android.app.Activity;
import android.content.Context;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public final class Pv7BackendDispatcher {
    private Pv7BackendDispatcher() {}

    public static boolean launch(MainActivity host, Properties properties) {
        try {
            File root = new File(host.getFilesDir(), "pv7-backends");
            File dexDir = new File(root, "dex");
            File libDir = new File(host.getApplicationInfo().nativeLibraryDir);
            List<String> dexPaths = new ArrayList<>();
            for (String entry : properties.getProperty("pv7.backend.dexAssets").split(",")) {
                File dex = new File(dexDir, new File(entry).getName());
                copyAsset(host, entry.substring("assets/".length()), dex, true);
                dexPaths.add(dex.getAbsolutePath());
            }
            File guest = new File(root, "original.apk");
            copyAsset(host, "guest/original.apk", guest, false);
            DexClassLoader loader = new DexClassLoader(
                    String.join(File.pathSeparator, dexPaths), null,
                    libDir.getAbsolutePath(), host.getClassLoader());
            Class<?> callbackType = loader.loadClass("kotlin.jvm.functions.Function1");
            Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
            Object callback = Proxy.newProxyInstance(loader, new Class<?>[]{callbackType},
                    (proxy, method, args) -> {
                        if ("invoke".equals(method.getName())) {
                            Object stage = args[0];
                            host.onModuleStage(stage instanceof Enum
                                    ? ((Enum<?>) stage).name()
                                    : stage == null ? null : stage.toString());
                            return unit;
                        }
                        if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                        if ("equals".equals(method.getName())) return proxy == args[0];
                        return "PV7 backend callback";
                    });
            String launcherName = properties.getProperty("pv7.backend.launcherClass");
            if (launcherName == null || launcherName.trim().isEmpty()) {
                throw new IllegalArgumentException("Module backend did not declare its launcher class");
            }
            Class<?> launcherClass = loader.loadClass(launcherName);
            host.setModuleClassLoader(loader);
            Object launcher = launcherClass.getConstructor(Activity.class).newInstance(host);
            String inputAdapter = properties.getProperty("pv7.backend.inputAdapterClass");
            if (inputAdapter != null && !inputAdapter.trim().isEmpty()) {
                host.setModuleInputAdapter(loader.loadClass(inputAdapter).getMethod(
                        "dispatchTouch", Activity.class, android.view.MotionEvent.class));
            }
            host.setModuleLauncher(launcher);
            launcherClass.getMethod("launch", String.class, callbackType)
                    .invoke(launcher, guest.getAbsolutePath(), callback);
            return true;
        } catch (Throwable failure) {
            android.util.Log.e("PV7HOST", "Module backend launch failed", failure);
            return false;
        }
    }

    private static void copyAsset(Context context, String asset, File target, boolean readOnly) throws Exception {
        target.getParentFile().mkdirs();
        if (target.exists() && !target.delete()) throw new java.io.IOException("Cannot replace " + target);
        try (InputStream in = context.getAssets().open(asset);
             FileOutputStream out = new FileOutputStream(target)) {
            if (readOnly && !target.setReadOnly()) throw new java.io.IOException("Cannot lock " + target);
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
    }
}
