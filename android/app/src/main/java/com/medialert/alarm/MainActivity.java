package com.medialert.alarm;
import android.app.Activity; import android.content.*; import android.net.Uri; import android.os.*;
import android.provider.Settings; import android.webkit.*;
public class MainActivity extends Activity {
  WebView web;
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    requestPermissions(new String[]{"android.permission.CAMERA", "android.permission.POST_NOTIFICATIONS"}, 1);
    web = new WebView(this); setContentView(web);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setMediaPlaybackRequiresUserGesture(false);
    web.setWebViewClient(new WebViewClient());
    web.setWebChromeClient(new WebChromeClient() {
      public void onPermissionRequest(PermissionRequest r) { r.grant(r.getResources()); }
    });
    web.addJavascriptInterface(new Object() {
      @JavascriptInterface public void login(String token, String role) {
        Alarms.prefs(MainActivity.this).edit().putString("token", token).putString("role", role).apply();
        if (token.isEmpty()) { stopService(new Intent(MainActivity.this, Ring.class)); stopService(new Intent(MainActivity.this, Watch.class)); Alarms.schedule(MainActivity.this); }
        else { startForegroundService(new Intent(MainActivity.this, Watch.class)); Alarms.sync(MainActivity.this, null); }
      }
      @JavascriptInterface public void stop() { stopService(new Intent(MainActivity.this, Ring.class)); }
      @JavascriptInterface public double age() { return Ring.since == 0 ? 0 : System.currentTimeMillis() - Ring.since; }
    }, "Android");
    web.loadUrl("https://medialert-1.netlify.app");
    PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
    if (b == null && !pm.isIgnoringBatteryOptimizations(getPackageName()))
      startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
  }
  protected void onResume() {
    super.onResume();
    if (Ring.since != 0) startService(new Intent(this, Ring.class).setAction("soft"));
  }
}
