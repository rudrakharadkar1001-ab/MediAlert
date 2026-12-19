package com.medialert.alarm;
import android.app.*; import android.content.*;
import java.net.*; import java.text.SimpleDateFormat; import java.util.*; import org.json.*;
public class Alarms extends BroadcastReceiver {
  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("m", 0); }
  static String day() { SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd"); f.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata")); return f.format(new Date()); }
  static PendingIntent pi(Context c, int id, String action) {
    return PendingIntent.getBroadcast(c, id, new Intent(c, Alarms.class).setAction(action).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }
  static void at(Context c, int id, long when) {
    c.getSystemService(AlarmManager.class).setAlarmClock(new AlarmManager.AlarmClockInfo(when, pi(c, id, "ring")), pi(c, id, "ring"));
  }
  static JSONObject call(Context c) throws Exception {
    SharedPreferences p = prefs(c);
    HttpURLConnection h = (HttpURLConnection) new URL("https://medialert-1.netlify.app/api").openConnection();
    h.setConnectTimeout(5000); h.setReadTimeout(8000); h.setDoOutput(true);
    h.getOutputStream().write(new JSONObject().put("role", p.getString("role", "me")).put("token", p.getString("token", "")).put("action", "state").put("light", true).toString().getBytes("UTF-8"));
    return new JSONObject(new Scanner(h.getInputStream(), "UTF-8").useDelimiter("\\A").next());
  }
  // ids 0-19 = daily medicine alarms (India time). id 50 = ring now
  static void schedule(Context c) {
    AlarmManager am = c.getSystemService(AlarmManager.class);
    for (int i = 0; i < 20; i++) am.cancel(pi(c, i, "ring"));
    if (prefs(c).getString("token", "").isEmpty() || !"me".equals(prefs(c).getString("role", ""))) return;
    try {
      JSONArray t = new JSONArray(prefs(c).getString("times", "[]"));
      for (int i = 0; i < Math.min(t.length(), 20); i++) {
        String[] p = t.getString(i).split(":");
        Calendar k = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"));
        k.set(Calendar.HOUR_OF_DAY, Integer.parseInt(p[0])); k.set(Calendar.MINUTE, Integer.parseInt(p[1])); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        if (k.getTimeInMillis() <= System.currentTimeMillis()) k.add(Calendar.DATE, 1);
        at(c, i, k.getTimeInMillis());
      }
    } catch (Exception e) {}
    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 900000, pi(c, 99, "sync"));
  }
  static boolean taken(Context c, int id) {
    try {
      String t = new JSONArray(prefs(c).getString("times", "[]")).getString(id), d = prefs(c).getString("done", "");
      return d.startsWith(day() + "|") && d.contains("," + t + ",");
    } catch (Exception e) { return false; }
  }
  static void apply(Context c, JSONObject d, boolean direct) throws Exception {
    if (!"me".equals(prefs(c).getString("role", ""))) return;
    StringBuilder s = new StringBuilder(d.getString("day") + "|,");
    JSONArray dn = d.getJSONArray("done");
    for (int i = 0; i < dn.length(); i++) s.append(dn.getString(i)).append(",");
    prefs(c).edit().putString("times", d.getJSONArray("times").toString()).putString("done", s.toString()).apply();
    schedule(c);
    if (d.getJSONArray("due").length() > 0 && Ring.since == 0) {
      if (direct) c.startForegroundService(new Intent(c, Ring.class)); else at(c, 50, System.currentTimeMillis() + 2000);
    }
  }
  static void sync(Context c, PendingResult done) {
    schedule(c);
    new Thread(() -> {
      try { if (!prefs(c).getString("token", "").isEmpty()) apply(c, call(c), false); } catch (Exception e) {}
      if (done != null) done.finish();
    }).start();
  }
  public void onReceive(Context c, Intent i) {
    String a = i.getAction();
    if ("ring".equals(a)) {
      int id = i.getIntExtra("id", 50);
      if (!"me".equals(prefs(c).getString("role", ""))) return;
      if (id < 50 && taken(c, id)) { schedule(c); return; } // photo already sent before the time
      c.startForegroundService(new Intent(c, Ring.class)); schedule(c);
    } else {
      if (a != null && a.startsWith("android.intent.action.") && !prefs(c).getString("token", "").isEmpty()) {
        try { c.startForegroundService(new Intent(c, Watch.class)); } catch (Exception e) {}
      }
      sync(c, goAsync());
    }
  }
}
