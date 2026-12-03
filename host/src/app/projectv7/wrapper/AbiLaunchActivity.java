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
