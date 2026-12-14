package fixture;
import android.app.Activity;
public class PermissionFixture extends Activity {
    public void direct(Activity target, String[] permissions, int code) {
        target.requestPermissions(permissions, code);
    }
    public void inherited(String[] permissions, int code) {
        this.requestPermissions(permissions, code);
    }
    public void unrelated(Other target, String[] permissions, int code) {
        target.requestPermissions(permissions, code);
    }
    public static class Other {
        public void requestPermissions(String[] p, int c) {}
    }
}
