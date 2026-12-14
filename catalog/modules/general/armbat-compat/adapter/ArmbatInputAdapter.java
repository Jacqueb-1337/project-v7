package app.projectv7.modules.armbat;

import android.app.Activity;

public final class ArmbatInputAdapter {
    private ArmbatInputAdapter() {}
    private static final java.util.WeakHashMap<android.view.View, Boolean> activeGestures = new java.util.WeakHashMap<>();

    // The ARMbat frame prioritizes the native input queue. Java guest
    // activities need the window dispatch path even if that queue is alive.
    public static boolean dispatchTouch(Activity host, android.view.MotionEvent event) {
        android.view.ViewGroup content = host.findViewById(android.R.id.content);
        if (content == null || content.getChildCount() != 1) return false;
        android.view.View frame = content.getChildAt(0);
        Class<?> frameClass = frame.getClass();
        if (!"dev.armbat.GuestLauncher$GuestFrame".equals(frameClass.getName())) return false;
        try {
            Activity guest = (Activity) readFrameField(frame, "guest");
            boolean nativeActivity = false;
            for (Class<?> type = guest.getClass(); type != null; type = type.getSuperclass()) {
                if ("android.app.NativeActivity".equals(type.getName())) { nativeActivity = true; break; }
            }
            int action = event.getActionMasked();
            if (action != android.view.MotionEvent.ACTION_DOWN && !activeGestures.containsKey(frame)) {
                // Never deliver the tail of a gesture that began in a dismissed dialog.
                return true;
            }
            float scale = (Float) readFrameField(frame, "factor");
            if (scale <= 0) return false;
            float x = (Float) readFrameField(frame, "shiftX");
            float y = (Float) readFrameField(frame, "shiftY");
            int[] location = new int[2];
            frame.getLocationInWindow(location);
            android.view.MotionEvent mapped = android.view.MotionEvent.obtain(event);
            android.view.MotionEvent raw = null;
            try {
                android.graphics.Matrix transform = new android.graphics.Matrix();
                transform.setScale(1f / scale, 1f / scale);
                transform.postTranslate(-(x + location[0]) / scale, -(y + location[1]) / scale);
                mapped.transform(transform);
                if (nativeActivity) {
                    Class<?> natives = Class.forName("dev.armbat.GuestNatives", false, frameClass.getClassLoader());
                    Object singleton = natives.getField("INSTANCE").get(null);
                    java.lang.reflect.Method touch = natives.getMethod("touch", android.view.MotionEvent.class);
                    if (action == android.view.MotionEvent.ACTION_DOWN) activeGestures.put(frame, true);
                    else if (action == android.view.MotionEvent.ACTION_CANCEL || action == android.view.MotionEvent.ACTION_UP)
                        activeGestures.remove(frame);
                    if (Boolean.TRUE.equals(touch.invoke(singleton, mapped))) return true;
                    // No native queue: use the existing Java dispatch below.
                }
                java.lang.reflect.Method normalize = frameClass.getDeclaredMethod(
                        "withGuestRawCoordinates", android.view.MotionEvent.class);
                normalize.setAccessible(true);
                raw = (android.view.MotionEvent) normalize.invoke(frame, mapped);
                if (action == android.view.MotionEvent.ACTION_DOWN) activeGestures.put(frame, true);
                else if (action == android.view.MotionEvent.ACTION_CANCEL || action == android.view.MotionEvent.ACTION_UP)
                    activeGestures.remove(frame);
                guest.dispatchTouchEvent(raw);
                return true;
            } finally {
                if (raw != null && raw != mapped) raw.recycle();
                mapped.recycle();
            }
        } catch (ReflectiveOperationException failure) {
            activeGestures.remove(frame);
            android.util.Log.w("PV7HOST", "Could not dispatch Java guest touch", failure);
            return false;
        }
    }

    private static Object readFrameField(Object frame, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field field = frame.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(frame);
    }

}
