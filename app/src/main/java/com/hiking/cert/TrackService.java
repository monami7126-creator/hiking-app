
package com.hiking.cert;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;

import java.io.*;

public class TrackService extends Service
        implements LocationListener {

    static volatile boolean running = false;

    private Location last;
    private PowerManager.WakeLock lock;

    private static final String CHANNEL_ID = "track";

    static File file(Context c) {
        return new File(c.getFilesDir(), "track.csv");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        if (running) return START_STICKY;

        NotificationManager nm =
                getSystemService(NotificationManager.class);

        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        "경로 기록",
                        NotificationManager.IMPORTANCE_LOW
                );

        nm.createNotificationChannel(channel);

        PendingIntent open = PendingIntent.getActivity(
                this,
                0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE |
                        PendingIntent.FLAG_UPDATE_CURRENT
        );

        Notification notification =
                new Notification.Builder(this, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                        .setContentTitle("산행 경로 기록 중")
                        .setContentText("눌러서 산행인증 PRO 열기")
                        .setContentIntent(open)
                        .setOngoing(true)
                        .build();

        try {

            startForeground(
                    1,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            );

            LocationManager lm =
                    getSystemService(LocationManager.class);

            lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    3000,
                    5,
                    this,
                    Looper.getMainLooper()
            );

            PowerManager pm =
                    getSystemService(PowerManager.class);

            lock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "hiking:track"
            );

            lock.acquire(16 * 60 * 60 * 1000L);

            last = null;
            running = true;

            return START_STICKY;

        } catch (SecurityException | IllegalArgumentException e) {

            running = false;

            if (lock != null && lock.isHeld()) {
                lock.release();
            }

            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();

            return START_NOT_STICKY;
        }
    }

    @Override
    public void onLocationChanged(Location location) {

        if (location == null) return;

        if (location.hasAccuracy() &&
                location.getAccuracy() > 30) {
            return;
        }

        if (last != null &&
                location.distanceTo(last) < 5) {
            return;
        }

        last = location;

        try (FileWriter writer =
                     new FileWriter(file(this), true)) {

            writer.write(
                    location.getLatitude() + "," +
                    location.getLongitude() + "," +
                    (location.hasAltitude()
                            ? String.valueOf(location.getAltitude())
                            : "") + "," +
                    location.getTime() + "\n"
            );

            writer.flush();

        } catch (IOException e) {
            android.util.Log.e(
                    "HikingTrack",
                    "GPS 기록 저장 실패",
                    e
            );
        }
    }

    @Override
    public void onProviderEnabled(String provider) { }

    @Override
    public void onProviderDisabled(String provider) { }

    @Override
    public void onStatusChanged(
            String provider,
            int status,
            Bundle extras) { }

    @Override
    public void onDestroy() {

        running = false;

        try {
            getSystemService(LocationManager.class)
                    .removeUpdates(this);
        } catch (SecurityException ignored) { }

        if (lock != null && lock.isHeld()) {
            lock.release();
        }

        stopForeground(STOP_FOREGROUND_REMOVE);

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
