package app.projectv7.wrapper;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;
import android.widget.TextView;

/** Entry point for a wrapper that also contains a native guest activity. */
public final class AbiLaunchActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null && state.getBoolean("pv7.permission.pending")) {
            waiting = true;
            return;
        }
        try {
            ActivityInfo info = getPackageManager().getActivityInfo(
                    getComponentName(), PackageManager.GET_META_DATA);
            String[] missing = GuestPermissionGate.pending(this,
                    info.metaData == null ? null : info.metaData.getString(GuestPermissionGate.META));
            if (missing.length != 0) {
                waiting = true;
                requestPermissions(missing, GuestPermissionGate.REQUEST);
                android.content.SharedPreferences.Editor seen = getSharedPreferences(GuestPermissionGate.META, 0).edit();
                for (String permission : missing) seen.putBoolean(permission, true);
                seen.apply();
                return;
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException failure) {
            waiting = false;
            android.util.Log.w("PV7HOST", "Permission request failed", failure);
        }
        launchGuest();
    }

    private boolean waiting;

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("pv7.permission.pending", waiting);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == GuestPermissionGate.REQUEST && waiting) {
            waiting = false;
            launchGuest();
        }
    }

    private void launchGuest() {
        try {
            ActivityInfo info = getPackageManager().getActivityInfo(
                    getComponentName(), PackageManager.GET_META_DATA);
            String key = android.os.Build.VERSION.SDK_INT >= 23 && Process.is64Bit() ? "pv7.launch.arm64" : "pv7.launch.arm32";
            String target = info.metaData == null ? null : info.metaData.getString(key);
            if (target == null || target.equals(getClass().getName())) {
                throw new IllegalStateException("No launch activity configured for this device");
            }
            ComponentName component = new ComponentName(getPackageName(), target);
            getPackageManager().getActivityInfo(component, 0);
            // Launcher task flags belong to this entry point, not the game activity.
            Intent launch = new Intent(getIntent()).setComponent(component).setFlags(0);
            startActivity(launch);
            finish();
        } catch (PackageManager.NameNotFoundException | RuntimeException failure) {
            TextView error = new TextView(this);
            error.setText("Project V7 could not launch this game: " + failure.getMessage());
            setContentView(error);
        }
    }
}
