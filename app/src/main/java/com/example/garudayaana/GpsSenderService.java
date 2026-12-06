package com.example.garudayaana;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GpsSenderService extends Service {

    public static final String ACTION_START_SENDER = "com.example.garudayaana.action.START_SENDER";
    public static final String ACTION_STOP_SENDER = "com.example.garudayaana.action.STOP_SENDER";
    public static final String ACTION_SENDER_TELEMETRY = "com.example.garudayaana.action.SENDER_TELEMETRY";

    public static final String EXTRA_TARGET_IP = "extra_target_ip";
    public static final String EXTRA_SUBNET_MASK = "extra_subnet_mask";
    public static final String EXTRA_TARGET_PORT = "extra_target_port";
    public static final String EXTRA_SEND_INTERVAL_MS = "extra_send_interval_ms";

    public static final String EXTRA_TOTAL_KM = "extra_total_km";
    public static final String EXTRA_SPEED_KMH = "extra_speed_kmh";
    public static final String EXTRA_GPS_STATUS = "extra_gps_status";
    public static final String EXTRA_LOG_LINE = "extra_log_line";

    private static final String PREFS_NAME = "GarudaYaanaFleetPrefsV4";
    private static final String CHANNEL_ID = "GarudaYaanaSenderFgChannel";
    private static final int NOTIFICATION_ID = 8085;
    private static final int DEFAULT_PORT = 8085;
    private static final long DEFAULT_SEND_INTERVAL_MS = 1500L;

    private SharedPreferences prefs;
    private LocationManager locationManager;
    private PowerManager.WakeLock serviceWakeLock;

    private Location lastSenderLocation;
    private double senderSessionKm = 0.0;
    private float latestSpeedKmh = 0.0f;
    private String senderTargetIp = "192.168.43.50";
    private String customSubnetMask = "255.255.255.0";
    private int senderTargetPort = DEFAULT_PORT;
    private long sendIntervalMs = DEFAULT_SEND_INTERVAL_MS;
    private long senderPacketSeq = 0L;
    private String senderGpsStatus = "SEARCHING";
    private volatile boolean isHandshakeSynced = false;
    private long lastAutoScanMs = 0L;
    private volatile boolean isRunning = false;

    private final ExecutorService senderExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable senderLoopRunnable;

    private final LocationListener senderLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            float acc = location.hasAccuracy() ? location.getAccuracy() : 999f;
            senderGpsStatus = String.format(Locale.US, "LOCKED (±%.0fm)", acc);
            if (location.hasSpeed()) {
                latestSpeedKmh = Math.max(0.0f, location.getSpeed() * 3.6f);
            }

            if (lastSenderLocation != null && acc <= 50f) {
                float deltaMeters = lastSenderLocation.distanceTo(location);
                if (deltaMeters >= 2.0f) {
                    senderSessionKm += (deltaMeters / 1000.0);
                }
            }
            lastSenderLocation = location;
            updateNotificationText();
            broadcastTelemetry(String.format(Locale.US,
                    "GPS LOCK: %.5f,%.5f | spd %.1fkm/h | dist %.3fkm",
                    location.getLatitude(), location.getLongitude(), latestSpeedKmh, senderSessionKm));
        }

        @Override
        public void onProviderEnabled(@NonNull String provider) {
            senderGpsStatus = "SEARCHING";
            broadcastTelemetry("GPS provider enabled");
        }

        @Override
        public void onProviderDisabled(@NonNull String provider) {
            senderGpsStatus = "DISABLED";
            broadcastTelemetry("GPS provider disabled");
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        createNotificationChannel();
        acquireServiceWakeLock();
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP_SENDER.equals(intent.getAction())) {
            stopSenderLoopAndGps();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (intent != null) {
            String ip = intent.getStringExtra(EXTRA_TARGET_IP);
            String mask = intent.getStringExtra(EXTRA_SUBNET_MASK);
            if (isValidIpv4(ip)) {
                senderTargetIp = ip.trim();
            }
            if (isValidIpv4(mask)) {
                customSubnetMask = mask.trim();
            }
            senderTargetPort = intent.getIntExtra(EXTRA_TARGET_PORT, DEFAULT_PORT);
            long interval = intent.getLongExtra(EXTRA_SEND_INTERVAL_MS, DEFAULT_SEND_INTERVAL_MS);
            if (interval >= 500L) {
                sendIntervalMs = interval;
            }
        } else {
            senderTargetIp = prefs.getString("senderTargetIp", senderTargetIp);
            customSubnetMask = prefs.getString("customSubnetMask", customSubnetMask);
            senderTargetPort = prefs.getInt("senderTargetPort", DEFAULT_PORT);
        }

        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        startSenderLoopAndGps();
        return START_STICKY;
    }

    private void startSenderLoopAndGps() {
        if (isRunning) {
            stopSenderLoopOnly();
        }
        isRunning = true;
        isHandshakeSynced = false;
        lastAutoScanMs = 0L;

        startLocationUpdatesSafe();
        broadcastTelemetry("FG SERVICE ACTIVE -> TGT " + senderTargetIp + ":" + senderTargetPort);

        senderLoopRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isRunning) return;
                postLocationToReceiverAsync(lastSenderLocation, senderSessionKm);
                mainHandler.postDelayed(this, sendIntervalMs);
            }
        };
        mainHandler.post(senderLoopRunnable);
    }

    private void stopSenderLoopOnly() {
        if (senderLoopRunnable != null) {
            mainHandler.removeCallbacks(senderLoopRunnable);
            senderLoopRunnable = null;
        }
    }

    private void stopSenderLoopAndGps() {
        isRunning = false;
        stopSenderLoopOnly();
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(senderLocationListener);
            } catch (Exception ignored) { }
        }
    }

    @SuppressLint("MissingPermission")
    private void startLocationUpdatesSafe() {
        if (locationManager == null) return;
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            senderGpsStatus = "NO PERMISSION";
            broadcastTelemetry("GPS permission missing in Sender Service");
            return;
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1.0f, senderLocationListener);
        } catch (Exception ignored) { }
    }

    private void postLocationToReceiverAsync(Location loc, double distKm) {
        senderExecutor.execute(() -> {
            if (!isRunning) return;
            senderPacketSeq++;
            final long seq = senderPacketSeq;
            final String myIp = getDeviceIpAddress();
            final double lat = (loc != null) ? loc.getLatitude() : 0.0;
            final double lon = (loc != null) ? loc.getLongitude() : 0.0;
            final float spd = (loc != null) ? (loc.getSpeed() * 3.6f) : latestSpeedKmh;
            final boolean hasFix = (loc != null);

            try {
                JSONObject payload = new JSONObject();
                payload.put("seq", seq);
                payload.put("ts", System.currentTimeMillis());
                payload.put("sender_ip", myIp);
                payload.put("total_km", distKm);
                payload.put("lat", lat);
                payload.put("lon", lon);
                payload.put("speed_kmh", spd);
                payload.put("gps_fix", hasFix);

                byte[] raw = payload.toString().getBytes(StandardCharsets.UTF_8);

                int code = tryPostToHost(senderTargetIp, senderTargetPort, raw, 1100);
                if (code >= 200 && code < 300) {
                    if (!isHandshakeSynced) {
                        isHandshakeSynced = true;
                        broadcastTelemetry("AUTO-HANDSHAKE SYNCED -> " + senderTargetIp + ":" + senderTargetPort);
                    }
                    updateNotificationText();
                    broadcastTelemetry(String.format(Locale.US,
                            "TX #%d [CONN OK -> %s] GPS:%s | %.5f,%.5f | km:%.3f | spd:%.1f",
                            seq, senderTargetIp, (hasFix ? "YES" : "NO-FIX"), lat, lon, distKm, spd));
                    return;
                }

                long now = System.currentTimeMillis();
                if (!isHandshakeSynced || (now - lastAutoScanMs) >= 3000L) {
                    lastAutoScanMs = now;
                    sendUdpHandshakeBeacon(myIp, senderTargetPort);
                    List<String> candidates = buildAutoHandshakeCandidates();
                    for (String candIp : candidates) {
                        if (candIp.equals(senderTargetIp)) continue;
                        int candCode = tryPostToHost(candIp, senderTargetPort, raw, 450);
                        if (candCode >= 200 && candCode < 300) {
                            senderTargetIp = candIp;
                            isHandshakeSynced = true;
                            prefs.edit().putString("senderTargetIp", senderTargetIp).apply();
                            updateNotificationText();
                            broadcastTelemetry("AUTO-SYNC FOUND RECEIVER -> " + senderTargetIp + ":" + senderTargetPort);
                            broadcastTelemetry(String.format(Locale.US,
                                    "TX #%d [CONN OK -> %s] GPS:%s | %.5f,%.5f | km:%.3f | spd:%.1f",
                                    seq, senderTargetIp, (hasFix ? "YES" : "NO-FIX"), lat, lon, distKm, spd));
                            return;
                        }
                    }
                }

                isHandshakeSynced = false;
                updateNotificationText();
                broadcastTelemetry(String.format(Locale.US,
                        "TX #%d [SCANNING / NO CONN -> %s:%d] GPS:%s | km:%.3f",
                        seq, senderTargetIp, senderTargetPort,
                        (hasFix ? "YES" : "NO-FIX"), distKm));
            } catch (Exception e) {
                broadcastTelemetry("TX err: " + e.getMessage());
            }
        });
    }

    private List<String> buildAutoHandshakeCandidates() {
        List<String> candidates = new ArrayList<>();
        if (senderTargetIp != null && !senderTargetIp.trim().isEmpty()) {
            candidates.add(senderTargetIp.trim());
        }

        try (BufferedReader br = new BufferedReader(new FileReader("/proc/net/arp"))) {
            String line;
            boolean header = true;
            while ((line = br.readLine()) != null) {
                if (header) {
                    header = false;
                    continue;
                }
                String[] parts = line.trim().split("\\s+");
                if (parts.length >= 4) {
                    String arpIp = parts[0].trim();
                    String flags = parts[2].trim();
                    if (!"0x0".equals(flags) && isValidIpv4(arpIp) && !candidates.contains(arpIp)) {
                        candidates.add(arpIp);
                    }
                }
            }
        } catch (Exception ignored) { }

        String myIp = getDeviceIpAddress();
        String maskToUse = prefs.getString("customSubnetMask", customSubnetMask);
        long maskLong = ipv4ToLong(maskToUse);
        if (maskLong <= 0) maskLong = 0xFFFFFF00L;

        String[] seedIps = {myIp, senderTargetIp};
        String[] commonLastOctets = {"1", "2", "10", "11", "50", "86", "100", "101", "129", "130", "150", "178", "200", "254"};
        for (String baseIp : seedIps) {
            long ipL = ipv4ToLong(baseIp);
            if (ipL >= 0) {
                long netStart = ipL & maskLong;
                for (String last : commonLastOctets) {
                    try {
                        int hostOffset = Integer.parseInt(last);
                        long candLong = netStart | (hostOffset & (~maskLong & 0xFFFFFFFFL));
                        String peer = longToIpv4(candLong);
                        if (!peer.equals(myIp) && !candidates.contains(peer)) {
                            candidates.add(peer);
                        }
                    } catch (Exception ignored) { }
                }
            }
        }

        String[] defaultHotspotIps = {"192.168.43.50", "172.20.10.1"};
        for (String hIp : defaultHotspotIps) {
            if (!hIp.equals(myIp) && !candidates.contains(hIp)) {
                candidates.add(hIp);
            }
        }
        return candidates;
    }

    private int tryPostToHost(String hostIp, int port, byte[] rawPayload, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + hostIp + ":" + port + "/gps");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setFixedLengthStreamingMode(rawPayload.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(rawPayload);
            }
            return conn.getResponseCode();
        } catch (Exception e) {
            return -1;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void sendUdpHandshakeBeacon(String senderIp, int port) {
        try (DatagramSocket udp = new DatagramSocket()) {
            udp.setBroadcast(true);
            String msg = "GARUDAYAANA_HANDSHAKE|SENDER_IP=" + senderIp + "|PORT=" + port;
            byte[] buf = msg.getBytes(StandardCharsets.UTF_8);
            DatagramPacket packet = new DatagramPacket(
                    buf, buf.length, InetAddress.getByName("255.255.255.255"), port);
            udp.send(packet);
        } catch (Exception ignored) { }
    }

    private void broadcastTelemetry(String logLine) {
        Intent intent = new Intent(ACTION_SENDER_TELEMETRY);
        intent.setPackage(getPackageName());
        intent.putExtra(EXTRA_TOTAL_KM, senderSessionKm);
        intent.putExtra(EXTRA_SPEED_KMH, latestSpeedKmh);
        intent.putExtra(EXTRA_GPS_STATUS, senderGpsStatus);
        intent.putExtra(EXTRA_TARGET_IP, senderTargetIp);
        intent.putExtra(EXTRA_LOG_LINE, logLine);
        sendBroadcast(intent);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "GarudaYaana GPS Sender",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Keeps GPS tracking and telemetry streaming active while screen is locked");
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, openIntent, flags);

        String contentText = String.format(Locale.US,
                "KM: %.2f | Spd: %.0f km/h | %s -> %s",
                senderSessionKm, latestSpeedKmh, senderGpsStatus, senderTargetIp);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("GarudaYaana GPS Sender Active")
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void updateNotificationText() {
        try {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.notify(NOTIFICATION_ID, buildNotification());
            }
        } catch (Exception ignored) { }
    }

    private void acquireServiceWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && serviceWakeLock == null) {
                serviceWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GarudaYaana:SenderFgWakeLock");
                serviceWakeLock.setReferenceCounted(false);
                serviceWakeLock.acquire(12 * 60 * 60 * 1000L);
            }
        } catch (Exception ignored) { }
    }

    private boolean isValidIpv4(String ip) {
        if (ip == null || ip.isEmpty() || "0.0.0.0".equals(ip) || "127.0.0.1".equals(ip)) {
            return false;
        }
        String[] octets = ip.split("\\.");
        if (octets.length != 4) return false;
        try {
            for (String o : octets) {
                int v = Integer.parseInt(o);
                if (v < 0 || v > 255) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private long ipv4ToLong(String ip) {
        try {
            String[] parts = ip.split("\\.");
            if (parts.length != 4) return -1L;
            long val = 0L;
            for (String p : parts) {
                int o = Integer.parseInt(p);
                if (o < 0 || o > 255) return -1L;
                val = (val << 8) | o;
            }
            return val;
        } catch (Exception e) {
            return -1L;
        }
    }

    private String longToIpv4(long val) {
        return String.format(Locale.US, "%d.%d.%d.%d",
                (val >> 24) & 0xFF, (val >> 16) & 0xFF, (val >> 8) & 0xFF, val & 0xFF);
    }

    private String getDeviceIpAddress() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                if (!intf.isUp() || intf.isLoopback()) continue;
                List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                for (InetAddress addr : addrs) {
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) { }
        return "0.0.0.0";
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        stopSenderLoopAndGps();
        if (serviceWakeLock != null && serviceWakeLock.isHeld()) {
            try {
                serviceWakeLock.release();
            } catch (Exception ignored) { }
        }
        senderExecutor.shutdownNow();
        super.onDestroy();
    }
}
