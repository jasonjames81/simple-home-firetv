package local.homeredirect;
import android.app.PendingIntent; import android.content.*; import android.content.pm.PackageInstaller; import android.os.*; import android.util.Log;
import java.io.*; import java.net.*; import java.security.MessageDigest; import org.json.JSONObject;
/** Looks for a newer release on GitHub and hands it to Android's installer, which asks the person at the TV.
 *  Android itself refuses any file that is not signed with the same key as the installed app. */
class Updater {
  static final String BASE = "https://github.com/jasonjames81/simple-home-firetv/releases/";
  static final long EVERY_MS = 12 * 3600000L, RETRY_MS = 3600000L;
  interface Listener { void changed(); }
  private final Context c; private final Listener l; private final Handler h = new Handler(Looper.getMainLooper());
  private int code; private String newName, sha; private boolean busy; private long next;
  final String version; String text;
  Updater(Context c, Listener l) {
    this.c = c; this.l = l; String v = "?";
    try { android.content.pm.PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0); code = i.versionCode; v = i.versionName; } catch (Exception e) { Log.w("SimpleHome", e); }
    version = v; text = "Version " + v + "  ·  Check for updates";
  }
  boolean available() { return newName != null; }
  void tick() { if (!busy && SystemClock.elapsedRealtime() > next) check(false); }
  void press() { if (busy) return; if (available()) install(); else check(true); }
  void say(final String s) { h.post(new Runnable() { public void run() { text = s; l.changed(); } }); }
  private void done(final long wait) { h.post(new Runnable() { public void run() { busy = false; next = SystemClock.elapsedRealtime() + wait; l.changed(); } }); }
  private HttpURLConnection open(String f) throws IOException {
    HttpURLConnection u = (HttpURLConnection) new URL(BASE + f).openConnection(); u.setConnectTimeout(15000); u.setReadTimeout(20000); u.setUseCaches(false);
    if (u.getResponseCode() != 200) throw new IOException("HTTP " + u.getResponseCode()); return u;
  }
  private static byte[] read(InputStream in, int max) throws IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
    try { while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > max) throw new IOException("too large"); } } finally { in.close(); } return o.toByteArray();
  }
  private void check(final boolean asked) {
    busy = true; if (asked) say("Checking…");
    new Thread() { @Override public void run() {
      try {
        JSONObject j = new JSONObject(new String(read(open("latest/download/update.json").getInputStream(), 65536), "UTF-8"));
        if (j.getInt("versionCode") > code) { sha = j.getString("sha256"); newName = j.getString("versionName"); say("Update to version " + newName); }
        else { newName = null; say(asked ? "Version " + version + " is up to date" : "Version " + version + "  ·  Check for updates"); }
        done(EVERY_MS);
      } catch (Exception e) { Log.w("SimpleHome", "update check failed", e); if (asked) say("Could not check. Is the Wi-Fi working?"); done(RETRY_MS); }
    } }.start();
  }
  private void install() {
    if (android.provider.Settings.Secure.getInt(c.getContentResolver(), "install_non_market_apps", 0) != 1) {
      say("First turn on Apps from Unknown Sources: FireTV > Settings > My Fire TV > Developer Options"); return; }
    busy = true; final long t0 = SystemClock.elapsedRealtime(); say("On the next screen, press Right and then OK to install");
    new Thread() { @Override public void run() {
      try {
        byte[] apk = read(open("download/v" + newName + "/simple-home.apk").getInputStream(), 20 << 20);
        StringBuilder s = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(apk)) s.append(String.format("%02x", x));
        if (!s.toString().equalsIgnoreCase(sha)) { newName = null; throw new IOException("checksum mismatch"); }
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL); p.setAppPackageName(c.getPackageName());
        int id = pi.createSession(p); PackageInstaller.Session se = pi.openSession(id);
        OutputStream o = se.openWrite("a", 0, apk.length); o.write(apk); se.fsync(o); o.close();
        SystemClock.sleep(Math.max(0, 5000 - (SystemClock.elapsedRealtime() - t0))); // time to read the line above
        se.commit(PendingIntent.getService(c, id, new Intent(c, RedirectService.class).setAction("install"), PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender()); se.close();
        say("Update to version " + newName);
      } catch (Exception e) { Log.w("SimpleHome", "update failed", e); say("Update failed. Press to try again"); }
      done(EVERY_MS);
    } }.start();
  }
  void result(Intent i) {
    int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
    if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) { Intent x = i.getParcelableExtra(Intent.EXTRA_INTENT); if (x != null) c.startActivity(x.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
    else if (st != PackageInstaller.STATUS_SUCCESS) { Log.w("SimpleHome", "install status " + st + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)); say("Not updated. Press to try again"); }
  }
}
