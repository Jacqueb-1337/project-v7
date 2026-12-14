package app.projectv7.wrapper;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import java.util.*;

final class GuestPermissionGate {
    static final int REQUEST = 0x7060;
    static final String META = "pv7.guest.permissions";

    static String[] pending(Activity host, String declared) {
        List<String> result = new ArrayList<>();
        if (declared == null || declared.isEmpty()) return new String[0];
        PackageManager pm = host.getPackageManager();
        try {
            String[] installed = pm.getPackageInfo(host.getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions;
            if (installed == null) return new String[0];
            Set<String> names = new HashSet<>(Arrays.asList(installed));
            for (String name : declared.split(",")) {
                if (!names.contains(name) || host.getSharedPreferences(META, 0).getBoolean(name, false)
                    || host.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
                    || name.equals("android.permission.POST_NOTIFICATIONS")
                    || name.endsWith("_BACKGROUND") || name.equals("android.permission.ACCESS_BACKGROUND_LOCATION")) continue;
                try {
                    if ((pm.getPermissionInfo(name, 0).protectionLevel & PermissionInfo.PROTECTION_MASK_BASE)
                        == PermissionInfo.PROTECTION_DANGEROUS) result.add(name);
                } catch (PackageManager.NameNotFoundException ignored) {}
            }
        } catch (PackageManager.NameNotFoundException ignored) {}
        return result.toArray(new String[0]);
    }
}
