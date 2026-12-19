package com.medialert.alarm;
import android.app.*; import android.content.*; import android.media.*; import android.os.*;
public class Ring extends Service {
  static long since = 0; volatile boolean alive;
  MediaPlayer player; PowerManager.WakeLock lock;
  public IBinder onBind(Intent i) { return null; }
  public int onStartCommand(Intent i, int flags, int id) {
    if (i != null && "soft".equals(i.getAction())) { if (player != null) player.setVolume(0.15f, 0.15f); return START_STICKY; }
    NotificationManager nm = getSystemService(NotificationManager.class);
    NotificationChannel ch = new NotificationChannel("med", "Medicine alarm", NotificationManager.IMPORTANCE_HIGH);
    ch.setSound(null, null); nm.createNotificationChannel(ch);
    PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    startForeground(1, new Notification.Builder(this, "med").setSmallIcon(R.drawable.logo).setContentTitle("It is time for your medicine")
      .setContentText("Tap and take a photo of your medicine").setContentIntent(open).setFullScreenIntent(open, true)
      .setCategory(Notification.CATEGORY_ALARM).setOngoing(true).build());
    if (player != null) { player.setVolume(1f, 1f); return START_STICKY; }
    since = System.currentTimeMillis();
    lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "medialert:ring");
    lock.acquire(3600000);
    AudioManager a = getSystemService(AudioManager.class);
    try { a.setStreamVolume(AudioManager.STREAM_ALARM, a.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0); } catch (Exception e) {}
    AudioAttributes attr = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
    try {
      player = new MediaPlayer(); player.setAudioAttributes(attr);
      player.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
      player.setLooping(true); player.prepare(); player.start();
    } catch (Exception e) {}
    getSystemService(Vibrator.class).vibrate(VibrationEffect.createWaveform(new long[]{0, 900, 500}, 0), attr);
    alive = true;
    new Thread(() -> { // stop when Admin stops the siren or the dose is done
      while (alive) {
        try { Thread.sleep(10000); } catch (Exception e) {}
        try { if (System.currentTimeMillis() - since > 45000 && Alarms.call(this).getJSONArray("due").length() == 0) { stopSelf(); return; } } catch (Exception e) {}
      }
    }).start();
    return START_STICKY;
  }
  public void onDestroy() {
    alive = false;
    since = 0;
    if (player != null) player.release();
    if (lock != null && lock.isHeld()) lock.release();
    getSystemService(Vibrator.class).cancel();
  }
}
