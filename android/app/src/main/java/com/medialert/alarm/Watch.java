package com.medialert.alarm;
import android.app.*; import android.content.*; import android.os.*; import org.json.*;
public class Watch extends Service {
  volatile boolean run;
  public IBinder onBind(Intent i) { return null; }
  public int onStartCommand(Intent i, int flags, int id) {
    NotificationManager nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(new NotificationChannel("watch", "MediAlert running", NotificationManager.IMPORTANCE_LOW));
    NotificationChannel ev = new NotificationChannel("events", "Medicine updates", NotificationManager.IMPORTANCE_HIGH);
    ev.enableVibration(true); ev.setVibrationPattern(new long[]{0, 600, 300, 600}); nm.createNotificationChannel(ev);
    startForeground(2, new Notification.Builder(this, "watch").setSmallIcon(R.drawable.logo).setContentTitle("MediAlert is running").build());
    if (!run) { run = true; new Thread(this::loop).start(); }
    return START_STICKY;
  }
  void loop() {
    while (run) {
      try {
        SharedPreferences p = Alarms.prefs(this);
        if (p.getString("token", "").isEmpty()) { stopSelf(); return; }
        JSONObject d = Alarms.call(this);
        if ("rudra".equals(p.getString("role", ""))) events(p, d.getJSONArray("events")); else Alarms.apply(this, d, true);
      } catch (Exception e) {}
      try { Thread.sleep(20000); } catch (Exception e) {}
    }
  }
  void events(SharedPreferences p, JSONArray ev) throws Exception {
    long last = p.getLong("lastEv", -1);
    if (last < 0) last = ev.length() > 0 ? ev.getJSONObject(ev.length() - 1).getLong("id") : 0; // do not replay old events
    PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    long top = last;
    for (int i = 0; i < ev.length(); i++) {
      JSONObject e = ev.getJSONObject(i);
      if (e.getLong("id") <= last) continue;
      boolean ok = e.getString("type").equals("taken");
      getSystemService(NotificationManager.class).notify((int) (e.getLong("id") % 100000) + 10, new Notification.Builder(this, "events").setSmallIcon(R.drawable.logo)
        .setContentTitle(ok ? "✅ Medicine taken" : "⚠️ Medicine NOT taken").setContentText(e.getString("name") + " • " + e.getString("time") + (ok ? " • tap to see the photo" : " • 5 minutes passed"))
        .setContentIntent(open).setAutoCancel(true).build());
      top = Math.max(top, e.getLong("id"));
    }
    p.edit().putLong("lastEv", top).apply();
  }
  public void onDestroy() { run = false; }
}
