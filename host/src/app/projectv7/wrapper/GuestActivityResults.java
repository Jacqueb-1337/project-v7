package app.projectv7.wrapper;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Main-thread, one-shot routing of platform results to the original guest. */
final class GuestActivityResults<T> {
    // Separate from host-owned requests 0x7059 and 0x705a.
    static final int FIRST = 0x4000, LAST = 0x6fff;
    private int next = FIRST;
    private final Map<Integer, Entry<T>> pending = new HashMap<>();

    private static final class Entry<T> {
        final WeakReference<T> owner;
        final int request;
        Entry(T owner, int request) {
            this.owner = new WeakReference<>(owner);
            this.request = request;
        }
    }

    static final class Pending<T> {
        final T owner;
        final int request;
        Pending(T owner, int request) { this.owner = owner; this.request = request; }
    }

    static boolean isReserved(int code) { return code >= FIRST && code <= LAST; }

    int register(T owner, int request) {
        if (owner == null || request < 0) throw new IllegalArgumentException("Invalid guest request");
        // Avoid reusing IDs within a host session: a late result cannot be
        // mistaken for a newer request after cancellation or backend replacement.
        if (next > LAST) throw new IllegalStateException("Guest activity result request space exhausted");
        int id = next++;
        pending.put(id, new Entry<>(owner, request));
        return id;
    }

    Pending<T> take(int id) {
        Entry<T> entry = pending.remove(id);
        if (entry == null) return null;
        T owner = entry.owner.get();
        return owner == null ? null : new Pending<>(owner, entry.request);
    }

    List<Integer> find(T owner, int request) {
        List<Integer> ids = new ArrayList<>();
        for (Map.Entry<Integer, Entry<T>> e : pending.entrySet()) {
            if (e.getValue().owner.get() == owner && e.getValue().request == request) {
                ids.add(e.getKey());
            }
        }
        return ids;
    }

    void clear() { pending.clear(); }
}
