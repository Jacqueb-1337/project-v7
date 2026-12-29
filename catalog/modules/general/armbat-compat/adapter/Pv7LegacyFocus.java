package dev.armbat;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

/** Legacy window focus compatibility, based on upstream ARMbat PRs 398 and 474. */
public final class Pv7LegacyFocus {
    private static final Map<Field, Boolean> saved = new LinkedHashMap<>();
    private Pv7LegacyFocus() {}

    public static synchronized void begin(int targetSdk) {
        restore();
        if (targetSdk <= 0 || targetSdk >= 28) return;
        enable("android.view.ViewRootImpl", "sAlwaysAssignFocus");
        enable("android.view.View", "sAlwaysAssignFocus");
        enable("android.view.View", "sCanFocusZeroSized");
    }

    private static void enable(String owner, String name) {
        try {
            Field field = Class.forName(owner).getDeclaredField(name);
            field.setAccessible(true);
            boolean original = field.getBoolean(null);
            field.setBoolean(null, true);
            saved.put(field, original);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // Framework fields vary across Android releases; keep the other fixes active.
        }
    }

    public static synchronized void restore() {
        for (Map.Entry<Field, Boolean> entry : saved.entrySet()) {
            try {
                entry.getKey().setBoolean(null, entry.getValue());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                // The guest process normally exits after teardown.
            }
        }
        saved.clear();
    }
}
