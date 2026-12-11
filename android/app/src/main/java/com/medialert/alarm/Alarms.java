package com.medialert.alarm;
import android.app.*; import android.content.*;
import java.net.*; import java.util.*; import org.json.*;
public class Alarms extends BroadcastReceiver {
  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("m", 0); }
  static PendingIntent pi(Context c, int id, String action) {
    return PendingIntent.getBroadcast(c, id, new Intent(c, Alarms.class).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }
  static void at(Context c, int id, long when) {
    c.getSystemService(AlarmManager.class).setAlarmClock(new AlarmManager.AlarmClockInfo(when, pi(c, id, "ring")), pi(c, id, "ring"));
  }
  // ids 0-19 are the daily medicine alarms, in India time
  static void schedule(Context c) {
    AlarmManager am = c.getSystemService(AlarmManager.class);
    for (int i = 0; i < 20; i++) am.cancel(pi(c, i, "ring"));
    if (prefs(c).getString("token", "").isEmpty()) return;
    try {
      JSONArray t = new JSONArray(prefs(c).getString("times", "[]"));
      for (int i = 0; i < Math.min(t.length(), 20); i++) {
        String[] p = t.getString(i).split(":");
        Calendar k = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"));
        k.set(Calendar.HOUR_OF_DAY, Integer.parseInt(p[0])); k.set(Calendar.MINUTE, Integer.parseInt(p[1]));
        k.set(Calendar.SECOND, 0);
        if (k.getTimeInMillis() <= System.currentTimeMillis()) k.add(Calendar.DATE, 1);
        at(c, i, k.getTimeInMillis());
      }
    } catch (Exception e) {}
    // look for new times from Rudra about every 15 minutes
    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 900000, pi(c, 99, "sync"));
  }
  static void sync(Context c, PendingResult done) {
    schedule(c);
    new Thread(() -> {
      try {
        String token = prefs(c).getString("token", "");
        if (!token.isEmpty()) {
          HttpURLConnection h = (HttpURLConnection) new URL("https://medialert-1.netlify.app/api").openConnection();
          h.setConnectTimeout(4000); h.setReadTimeout(4000); h.setDoOutput(true);
          h.getOutputStream().write(new JSONObject().put("role", "me").put("token", token).put("action", "state").toString().getBytes("UTF-8"));
          JSONObject d = new JSONObject(new Scanner(h.getInputStream(), "UTF-8").useDelimiter("\\A").next());
          prefs(c).edit().putString("times", d.getJSONArray("times").toString()).apply();
          schedule(c);
          String due = d.getJSONArray("due").toString();
          if (!due.equals("[]") && Ring.since == 0) at(c, 50, System.currentTimeMillis() + 2000);
        }
      } catch (Exception e) {}
      if (done != null) done.finish();
    }).start();
  }
  public void onReceive(Context c, Intent i) {
    if ("ring".equals(i.getAction())) { c.startForegroundService(new Intent(c, Ring.class)); schedule(c); }
    else sync(c, goAsync());
  }
}
