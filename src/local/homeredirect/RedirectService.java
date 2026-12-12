package local.homeredirect;
import android.app.*; import android.app.usage.*; import android.content.*; import android.content.pm.*; import android.graphics.*;
import android.graphics.drawable.*; import android.os.*; import android.util.Log; import android.view.*; import android.widget.*;
import java.util.*;
/** Simple Home: covers Amazon's home screen with a plain row of installed apps.
 *  It is an overlay window, because Android holds activity starts for 5 s after a Home press but not windows. */
public class RedirectService extends Service {
  static final String TAG = "SimpleHome", AMAZON = "com.amazon.tv.launcher";
  static final String[] FIRST = {"com.yupptv.firetv", "com.netflix.ninja", "com.amazon.firebat", "org.smarttube.stable", "com.stremio.one", "com.amazon.cloud9"};
  static final long POLL_MS = 250, OPEN_TIMEOUT_MS = 12000, AMAZON_MS = 60000, ASK_MS = 10000;
  private final Handler h = new Handler();
  private WindowManager wm; private View panel, ask; private boolean askClosed; private TextView status, badge, update, hint; private Updater up; private Cleanup clean; private View cleanPanel;
  private long seen, openingAt, amazonAt; private String top = ""; private boolean allowAmazon;
  private final Runnable poll = new Runnable() { public void run() {
    try { if (((PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) { check(); up.tick(); } else { allowAmazon = false; badge(); } }
    catch (RuntimeException e) { Log.w(TAG, "check failed", e); }
    h.postDelayed(this, POLL_MS);
  }};
  @Override public void onCreate() {
    super.onCreate(); wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    startForeground(1, new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_menu_view)
        .setContentTitle("Simple Home").setPriority(Notification.PRIORITY_MIN).build());
    clean = new Cleanup(this);
    up = new Updater(this, new Updater.Listener() { public void changed() { paintUpdate(); } });
    seen = System.currentTimeMillis() - 3600000; h.post(poll); Log.i(TAG, "started");
  }
  private void check() {
    UsageEvents ev = ((UsageStatsManager) getSystemService(USAGE_STATS_SERVICE)).queryEvents(seen + 1, System.currentTimeMillis() + 1000);
    UsageEvents.Event e = new UsageEvents.Event(); boolean changed = false;
    while (ev.hasNextEvent()) { ev.getNextEvent(e);
      if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) { top = e.getPackageName(); changed = true; }
      if (e.getTimeStamp() > seen) seen = e.getTimeStamp();
    }
    if (allowAmazon && SystemClock.elapsedRealtime() - amazonAt > AMAZON_MS) allowAmazon = false;
    if (clean.running) { hide(); closeClean(); if (clean.tick(top)) { hint(); return; } }
    if (hint != null) { wm.removeView(hint); hint = null; allowAmazon = false; hide(); show(); status.setText(clean.result()); return; }
    if (changed && !AMAZON.equals(top)) { allowAmazon = false; openingAt = 0; hide(); closeClean(); }
    else if (AMAZON.equals(top) && !allowAmazon && panel == null) show();
    badge();
    if (openingAt != 0 && SystemClock.elapsedRealtime() - openingAt > OPEN_TIMEOUT_MS) { openingAt = 0; hide(); }
  }
  private void closeClean() { if (cleanPanel != null) { wm.removeView(cleanPanel); cleanPanel = null; } }
  private void openClean() {
    if (cleanPanel != null) return;
    LinearLayout box = new LinearLayout(this) { @Override public boolean dispatchKeyEvent(KeyEvent e) {
      if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) closeClean(); return true; }
      return super.dispatchKeyEvent(e);
    } };
    box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(30), dp(22), dp(30), dp(24)); box.setClipChildren(false); box.setClipToPadding(false);
    GradientDrawable g = new GradientDrawable(); g.setColor(0xFF1B2733); g.setCornerRadius(dp(14)); g.setStroke(dp(1), 0xFF8A97A5); box.setBackground(g);
    TextView t = new TextView(this); t.setText("Monthly cleanup"); t.setTextSize(24); t.setTextColor(0xFFE8EDF2); box.addView(t);
    final TextView body = new TextView(this); body.setTextSize(16); body.setTextColor(0xFFD3DAE1); body.setLineSpacing(dp(3), 1); body.setPadding(0, dp(10), 0, dp(18)); body.setText("Looking for things to clean\u2026"); box.addView(body, new LinearLayout.LayoutParams(dp(470), -2));
    final LinearLayout row = new LinearLayout(this); row.setClipChildren(false); box.addView(row);
    final TextView go = button("Start"), no = button("Close"); go.setVisibility(View.GONE);
    LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(-2, -2); m.rightMargin = dp(16); row.addView(go, m); row.addView(no);
    no.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeClean(); } });
    go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeClean(); clean.start(); if (!clean.running && status != null) status.setText(clean.result()); } });
    WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_SYSTEM_ALERT, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED | WindowManager.LayoutParams.FLAG_DIM_BEHIND, PixelFormat.TRANSLUCENT);
    lp.dimAmount = 0.6f; lp.gravity = Gravity.CENTER; lp.setTitle("SimpleHomeCleanup"); wm.addView(box, lp); cleanPanel = box; no.requestFocus();
    clean.scan(new Cleanup.Done() { public void ready() {
      StringBuilder s = new StringBuilder("Free storage: " + Cleanup.mb(Cleanup.free()));
      for (Cleanup.Item i : clean.items) s.append("\n\u2022 ").append(i.name).append(i.pkg.equals("com.android.packageinstaller") ? ": " : " cache: ").append(Cleanup.mb(i.cache));
      if (!clean.installers.isEmpty()) s.append("\n\u2022 Old installer files in Download: ").append(clean.installers.size()).append(" (").append(Cleanup.mb(clean.installerBytes)).append(")");
      boolean any = !clean.items.isEmpty() || !clean.installers.isEmpty();
      s.append(any ? "\n\nThis also closes apps left running. You stay signed in everywhere." + (clean.items.isEmpty() ? "" : " Each app opens in turn and the screen says which buttons to press.") : "\n\nThe caches are small, so there is little to clear. Start will just close apps left running.");
      body.setText(s); go.setVisibility(View.VISIBLE); go.requestFocus();
    } });
  }
  private void hint() {
    if (hint == null) {
      hint = new TextView(this); hint.setTextSize(17); hint.setLineSpacing(dp(3), 1); hint.setTextColor(0xFFFFFFFF); hint.setPadding(dp(18), dp(12), dp(18), dp(12));
      GradientDrawable g = new GradientDrawable(); g.setColor(0xF2205493); g.setCornerRadius(dp(12)); hint.setBackground(g);
      WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_SYSTEM_ALERT, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
      lp.gravity = Gravity.TOP | Gravity.LEFT; lp.x = dp(20); lp.y = dp(20); lp.setTitle("SimpleHomeHint"); wm.addView(hint, lp);
    }
    String t = clean.hint(); if (!t.contentEquals(hint.getText())) hint.setText(t);
  }
  private void closeAsk() { if (ask != null) { wm.removeView(ask); ask = null; } }
  /** With 10 s left, offer another minute. "1 more minute" has the focus, so a stray OK press does no harm. */
  private void askMore() {
    long left = AMAZON_MS - (SystemClock.elapsedRealtime() - amazonAt);
    if (!allowAmazon || !AMAZON.equals(top) || left > ASK_MS) { closeAsk(); askClosed = false; return; }
    if (ask != null || askClosed) return;
    LinearLayout box = new LinearLayout(this) { @Override public boolean dispatchKeyEvent(KeyEvent e) {
      if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) { askClosed = true; closeAsk(); } return true; }
      return super.dispatchKeyEvent(e);
    } };
    box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(dp(26), dp(18), dp(26), dp(20));
    GradientDrawable g = new GradientDrawable(); g.setColor(0xF216202B); g.setCornerRadius(dp(14)); g.setStroke(dp(1), 0xFF8A97A5); box.setBackground(g);
    TextView t = new TextView(this); t.setText("Still using this screen?"); t.setTextSize(20); t.setTextColor(0xFFE8EDF2); t.setPadding(0, 0, 0, dp(14)); box.addView(t);
    LinearLayout row = new LinearLayout(this); box.addView(row); row.setClipChildren(false); box.setClipChildren(false); box.setClipToPadding(false);
    TextView more = button("1 more minute"), now = button("Simple Home now");
    more.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { amazonAt = SystemClock.elapsedRealtime(); closeAsk(); } });
    now.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { allowAmazon = false; closeAsk(); } });
    LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(-2, -2); m.rightMargin = dp(16); row.addView(more, m); row.addView(now);
    WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_SYSTEM_ALERT, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
    lp.gravity = Gravity.CENTER; lp.setTitle("SimpleHomeAsk"); wm.addView(box, lp); ask = box; more.requestFocus();
  }
  private TextView button(String s) {
    TextView b = new TextView(this); b.setText(s); b.setTextSize(17); b.setTextColor(0xFFE8EDF2); b.setPadding(dp(18), dp(10), dp(18), dp(10)); focusable(b, 0xFF2A3644); return b;
  }
  /** Countdown shown over Amazon's screen: Fire OS does not tell other apps about Home presses there. */
  private void badge() {
    askMore();
    if (!allowAmazon || !AMAZON.equals(top)) { if (badge != null) { wm.removeView(badge); badge = null; } return; }
    if (badge == null) {
      badge = new TextView(this); badge.setTextSize(16); badge.setTextColor(0xFFFFFFFF); badge.setPadding(dp(14), dp(7), dp(14), dp(7));
      GradientDrawable g = new GradientDrawable(); g.setColor(0xE616202B); g.setCornerRadius(dp(18)); g.setStroke(dp(1), 0xFF8A97A5); badge.setBackground(g);
      WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
      lp.gravity = Gravity.TOP | Gravity.RIGHT; lp.x = dp(28); lp.y = dp(20); lp.setTitle("SimpleHomeBadge"); wm.addView(badge, lp);
    }
    String t = "Simple Home screen in " + Math.max(1, (AMAZON_MS - (SystemClock.elapsedRealtime() - amazonAt) + 999) / 1000) + "s";
    if (!t.contentEquals(badge.getText())) badge.setText(t);
  }
  private void paintUpdate() { if (update != null) { update.setText(up.text); update.setTextColor(up.available() ? 0xFFFFC857 : 0xFFB6C0CA); } }
  private void hide() { if (panel != null) { wm.removeView(panel); panel = null; } }
  private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
  private void show() {
    if (panel != null) return;
    LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setGravity(Gravity.CENTER);
    root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF16202B, 0xFF0B0F14}));
    TextClock clock = new TextClock(this); clock.setFormat12Hour("h:mm a"); clock.setTextSize(44); clock.setTextColor(0xFFE8EDF2); clock.setGravity(Gravity.CENTER);
    root.addView(clock);
    LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER); row.setPadding(dp(16), dp(24), dp(16), dp(22)); row.setClipChildren(false); row.setClipToPadding(false); root.setClipChildren(false); root.setClipToPadding(false);
    List<ResolveInfo> apps = apps(); int w = Math.min(dp(160), (getResources().getDisplayMetrics().widthPixels - dp(60)) / Math.max(1, apps.size()) - dp(16));
    for (ResolveInfo r : apps) row.addView(tile(r, w));
    root.addView(row);
    LinearLayout amazon = new LinearLayout(this); amazon.setOrientation(LinearLayout.VERTICAL); amazon.setGravity(Gravity.CENTER);
    TextView big = new TextView(this); big.setText("FireTV"); big.setTextSize(36); big.setTextColor(0xFFE8EDF2); big.setGravity(Gravity.CENTER); big.setIncludeFontPadding(false); amazon.addView(big);
    TextView small = new TextView(this); small.setText("home and settings\n(1 minute)"); small.setTextSize(11); small.setTextColor(0xFFB6C0CA); small.setGravity(Gravity.CENTER); small.setPadding(0, dp(4), 0, 0); amazon.addView(small);
    focusable(amazon, 0xFF1F2A36);
    amazon.setBackground(circle()); amazon.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { allowAmazon = true; amazonAt = SystemClock.elapsedRealtime(); hide(); } });
    root.addView(amazon, new LinearLayout.LayoutParams(dp(141), dp(141)));
    update = new TextView(this); update.setTextSize(14); update.setGravity(Gravity.CENTER); update.setPadding(dp(16), dp(7), dp(16), dp(7));
    update.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { up.press(); } }); focusable(update, 0x00000000, 1); paintUpdate();
    LinearLayout foot = new LinearLayout(this); foot.setGravity(Gravity.CENTER); foot.setClipChildren(false); foot.addView(update);
    TextView tidy = new TextView(this); tidy.setText("Monthly cleanup"); tidy.setTextSize(14); tidy.setTextColor(clean.due() ? 0xFFFFC857 : 0xFFB6C0CA); tidy.setPadding(dp(16), dp(7), dp(16), dp(7)); focusable(tidy, 0x00000000, 1);
    tidy.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openClean(); } });
    LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2); tl.leftMargin = dp(16); foot.addView(tidy, tl);
    LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2); ul.topMargin = dp(14); root.addView(foot, ul);
    status = new TextView(this); status.setTextSize(16); status.setGravity(Gravity.CENTER); status.setTextColor(0xFFE8EDF2); status.setPadding(0, dp(4), 0, 0); status.setText(" "); root.addView(status);
    WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.OPAQUE);
    lp.setTitle("SimpleHome"); wm.addView(root, lp); panel = root;
    if (row.getChildCount() > 0) row.getChildAt(0).requestFocus(); else amazon.requestFocus();
  }
  private List<ResolveInfo> apps() {
    final List<String> order = Arrays.asList(FIRST); List<ResolveInfo> out = new ArrayList<>(); Set<String> done = new HashSet<>();
    for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
      String p = r.activityInfo.packageName; boolean system = (r.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
      if ((order.contains(p) || !system) && done.add(p)) out.add(r);
    }
    for (String p : FIRST) if (!done.contains(p)) { // e.g. Silk has no TV launcher entry
      List<ResolveInfo> l = getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(p), 0);
      if (!l.isEmpty()) { done.add(p); out.add(l.get(0)); }
    }
    Collections.sort(out, new Comparator<ResolveInfo>() { public int compare(ResolveInfo a, ResolveInfo b) { return rank(a) - rank(b); }
      int rank(ResolveInfo r) { int i = order.indexOf(r.activityInfo.packageName); return i < 0 ? 99 : i; } });
    return out.size() > 7 ? out.subList(0, 7) : out;
  }
  private View tile(final ResolveInfo r, int w) {
    PackageManager pm = getPackageManager(); final String name = r.loadLabel(pm).toString();
    LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setGravity(Gravity.CENTER); t.setPadding(dp(5), dp(5), dp(5), dp(5)); t.setClipToPadding(false);
    Drawable d = r.activityInfo.loadBanner(pm); if (d == null) d = r.activityInfo.applicationInfo.loadBanner(pm); if (d == null) d = r.loadIcon(pm);
    ImageView iv = new ImageView(this); iv.setImageDrawable(d); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); t.addView(iv, new LinearLayout.LayoutParams(-1, w * 9 / 16));
    TextView tv = new TextView(this); tv.setText(name); tv.setSingleLine(); tv.setTextSize(14); tv.setTextColor(0xFFE8EDF2); tv.setGravity(Gravity.CENTER); tv.setPadding(0, dp(5), 0, dp(2)); t.addView(tv);
    focusable(t, 0xFF1F2A36);
    t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      if (openingAt != 0) return;
      openingAt = SystemClock.elapsedRealtime(); status.setText("Opening " + name + "…");
      startActivity(new Intent(Intent.ACTION_MAIN)
          .setClassName(r.activityInfo.packageName, r.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    } });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, -2); lp.setMargins(dp(8), 0, dp(8), 0); t.setLayoutParams(lp); return t;
  }
  private Drawable circle() {
    GradientDrawable on = new GradientDrawable(), off = new GradientDrawable(); on.setShape(GradientDrawable.OVAL); off.setShape(GradientDrawable.OVAL);
    on.setColor(0xFF2E4054); on.setStroke(dp(3), 0xFFFFFFFF); off.setColor(0xFF1F2A36); off.setStroke(dp(2), 0xFF8A97A5);
    StateListDrawable s = new StateListDrawable(); s.addState(new int[]{android.R.attr.state_focused}, on); s.addState(new int[]{}, off); return s;
  }
  private void focusable(View v, int fill) { focusable(v, fill, 0); }
  private void focusable(View v, int fill, int border) {
    GradientDrawable on = new GradientDrawable(), off = new GradientDrawable(); on.setCornerRadius(dp(8)); off.setCornerRadius(dp(8));
    on.setColor(0xFF2E4054); on.setStroke(dp(2), 0xFFFFFFFF); off.setColor(fill); if (border > 0) off.setStroke(dp(border), 0xFF8A97A5);
    StateListDrawable s = new StateListDrawable(); s.addState(new int[]{android.R.attr.state_focused}, on); s.addState(new int[]{}, off); v.setBackground(s); v.setFocusable(true); v.setClickable(true);
    v.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View x, boolean f) { x.animate().scaleX(f ? 1.06f : 1f).scaleY(f ? 1.06f : 1f).setDuration(120); } });
  }
  @Override public int onStartCommand(Intent i, int f, int id) { if (i != null && "install".equals(i.getAction())) up.result(i); return START_STICKY; }
  @Override public void onDestroy() { h.removeCallbacks(poll); hide(); super.onDestroy(); }
  @Override public IBinder onBind(Intent i) { return null; }
}
