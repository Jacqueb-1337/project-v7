package app.projectv7.wrapper;

public final class GuestActivityResultsTest {
    private static int count;
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("case " + count);
        count++;
    }
    public static void main(String[] args) {
        GuestActivityResults<Object> router = new GuestActivityResults<>();
        Object a = new Object(), b = new Object();
        int x = router.register(a, 1001);
        int y = router.register(b, 1001);
        int z = router.register(a, 0x12345678);
        check(x != y && y != z);
        check(GuestActivityResults.isReserved(x));
        check(!GuestActivityResults.isReserved(0x7059));
        check(!GuestActivityResults.isReserved(0x705a));
        check(router.find(a, 1001).size() == 1 && router.find(a, 1001).contains(x));
        check(router.find(b, 1001).contains(y));
        GuestActivityResults.Pending<Object> result = router.take(y);
        check(result.owner == b && result.request == 1001);
        check(router.take(y) == null);
        result = router.take(z);
        check(result.owner == a && result.request == 0x12345678);
        router.clear();
        check(router.take(x) == null);
        check(router.register(a, 1) > z);
        try { router.register(a, -1); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { count++; }
        try { router.register(null, 1); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { count++; }
        GuestActivityResults<Object> full = new GuestActivityResults<>();
        for (int i = GuestActivityResults.FIRST; i <= GuestActivityResults.LAST; i++) {
            if (full.register(a, i) != i) throw new AssertionError();
            full.take(i);
        }
        try { full.register(a, 1); throw new AssertionError(); }
        catch (IllegalStateException expected) { count++; }
        System.out.println(count + "/14 guest activity-result routing checks passed");
    }
}
