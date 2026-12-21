package com.hiking.cert;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import java.io.*;

/** 화면이 꺼져도 GPS 경로를 파일에 한 줄씩 저장한다. */
public class TrackService extends Service implements LocationListener {
    static volatile boolean running;
    private Location last;
    private PowerManager.WakeLock lock;

    static File file(Context c) { return new File(c.getFilesDir(), "track.csv"); }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (running) return START_STICKY;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("track", "경로 기록", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "track").setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("등산 경로 기록 중").setContentText("눌러서 앱 열기").setContentIntent(open).setOngoing(true).build();
        try {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            getSystemService(LocationManager.class).requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000, 5, this, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hiking:track");
        lock.acquire(16 * 60 * 60 * 1000L);
        running = true;
        return START_STICKY;
    }

    @Override public void onLocationChanged(Location l) {
        if (l.hasAccuracy() && l.getAccuracy() > 30) return;
        if (last != null && l.distanceTo(last) < 5) return;
        last = l;
        try (FileWriter w = new FileWriter(file(this), true)) {
            w.write(l.getLatitude() + "," + l.getLongitude() + "," + (l.hasAltitude() ? String.valueOf(l.getAltitude()) : "") + "," + l.getTime() + "\n");
        } catch (IOException ignored) { }
    }

    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }

    @Override public void onDestroy() {
        running = false;
        getSystemService(LocationManager.class).removeUpdates(this);
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
