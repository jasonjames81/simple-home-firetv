package local.homeredirect;
import android.app.ActivityManager; import android.content.*; import android.content.pm.*; import android.net.Uri; import android.os.*; import android.util.Log;
import java.io.File; import java.util.*;
/** Monthly cleanup. Android does not let an app clear another app's cache, so this opens each app's settings page,
 *  where Fire OS clears the cache with Down, Rewind, OK, and moves on by itself when the cache is gone. */
class Cleanup {
  static final String SETTINGS = "com.amazon.tv.settings.v2"; static final long MIN = 15L << 20, MONTH_MS = 30L * 86400000L;
  /** Fire OS has no settings page for these, so their caches cannot be cleared. */
  static final List<String> SKIP = Arrays.asList(SETTINGS, "com.amazon.tv.launcher", "com.amazon.hedwig");
  static class Item { String pkg, name; long cache; }
  interface Done { void ready(); }
  private final Context c; private final Handler h = new Handler(Looper.getMainLooper()); private final SharedPreferences prefs;
  final List<Item> items = new ArrayList<>(); final List<File> installers = new ArrayList<>(); long installerBytes;
  boolean running; private int at; private long freed, opened, asked; private boolean seen;
  Cleanup(Context c) { this.c = c; prefs = c.getSharedPreferences("cleanup", 0); if (!prefs.contains("last")) mark(); }
  private void mark() { prefs.edit().putLong("last", System.currentTimeMillis()).apply(); }
  boolean due() { return System.currentTimeMillis() - prefs.getLong("last", 0) > MONTH_MS; }
  static String mb(long b) { return b >= 1L << 30 ? String.format(Locale.US, "%.1f GB", b / 1073741824.0) : Math.max(1, b >> 20) + " MB"; }
  static long free() { return new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes(); }
  private void size(String pkg, final Handler.Callback cb) {
    try {
      PackageManager.class.getMethod("getPackageSizeInfo", String.class, IPackageStatsObserver.class).invoke(c.getPackageManager(), pkg, new IPackageStatsObserver.Stub() {
        public void onGetStatsCompleted(final PackageStats s, final boolean ok) { h.post(new Runnable() { public void run() { Message m = Message.obtain(); m.obj = ok && s != null ? s.cacheSize + s.externalCacheSize : -1L; cb.handleMessage(m); } }); } });
    } catch (Exception e) { Log.w("SimpleHome", "size " + pkg, e); Message m = Message.obtain(); m.obj = -1L; cb.handleMessage(m); }
  }
  /** Finds caches over 15 MB and left-over installer files in Download. */
  void scan(final Done done) {
    items.clear(); installers.clear(); installerBytes = 0; PackageManager pm = c.getPackageManager(); Map<String, String> apps = new LinkedHashMap<>();
    for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
      String p = r.activityInfo.packageName; if (!p.equals(c.getPackageName()) && !SKIP.contains(p) && !apps.containsKey(p)) apps.put(p, r.activityInfo.applicationInfo.loadLabel(pm).toString()); }
    apps.put("com.android.packageinstaller", "Leftover update files"); // copies kept by Android after installs
    File[] f = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).listFiles();
    if (f != null) for (File x : f) if (x.isFile() && x.getName().toLowerCase(Locale.US).endsWith(".apk")) { installers.add(x); installerBytes += x.length(); }
    final int[] left = {apps.size()}; if (left[0] == 0) { done.ready(); return; }
    for (final Map.Entry<String, String> a : apps.entrySet()) size(a.getKey(), new Handler.Callback() { public boolean handleMessage(Message m) {
      long n = (Long) m.obj; if (n >= MIN) { Item i = new Item(); i.pkg = a.getKey(); i.name = a.getValue(); i.cache = n; items.add(i); }
      if (--left[0] == 0) { Collections.sort(items, new Comparator<Item>() { public int compare(Item x, Item y) { return Long.compare(y.cache, x.cache); } }); done.ready(); } return true; } });
  }
  void start() {
    freed = 0; at = -1; running = true;
    for (File x : installers) { long n = x.length(); if (x.delete()) freed += n; }
    ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
    for (ApplicationInfo i : c.getPackageManager().getInstalledApplications(0)) if ((i.flags & ApplicationInfo.FLAG_SYSTEM) == 0 && !i.packageName.equals(c.getPackageName())) am.killBackgroundProcesses(i.packageName);
    next();
  }
  private void next() {
    if (++at >= items.size()) { running = false; mark(); return; }
    seen = false; opened = SystemClock.elapsedRealtime();
    c.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + items.get(at).pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
  }
  String hint() { return "Cleanup " + (at + 1) + " of " + items.size() + ": " + items.get(at).name + " (" + mb(items.get(at).cache) + ")\nPress Down, then Rewind ◀◀, then OK.\nPress Back to stop."; }
  String result() { return (at >= items.size() ? "Cleanup finished" : "Cleanup stopped") + (freed > 0 ? ", freed " + mb(freed) : "") + ". Free storage: " + mb(free()); }
  /** Called on every poll while running; returns false once the cleanup is over. */
  boolean tick(String top) {
    long now = SystemClock.elapsedRealtime();
    if (SETTINGS.equals(top)) seen = true;
    else if (seen && now - opened < 3000) { next(); return running; } // this app has no page: skip it
    else if (seen || now - opened > 10000) { running = false; return false; }
    if (seen && now - asked > 1000) { asked = now; final int mine = at; size(items.get(at).pkg, new Handler.Callback() { public boolean handleMessage(Message m) {
      long n = (Long) m.obj; if (running && mine == at && n >= 0 && n < items.get(at).cache / 4) { freed += items.get(at).cache - n; next(); } return true; } }); }
    return running;
  }
}
