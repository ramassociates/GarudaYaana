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
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GarudaForegroundService extends Service {

    public static final String ACTION_START_OR_UPDATE = "com.example.garudayaana.ACTION_START_OR_UPDATE";
    public static final String ACTION_STOP = "com.example.garudayaana.ACTION_STOP";
    public static final String BROADCAST_TELEMETRY = "com.example.garudayaana.BROADCAST_TELEMETRY";
    public static final String BROADCAST_LOG = "com.example.garudayaana.BROADCAST_LOG";

    private static final String CHANNEL_ID = "GarudaYaanaLiveChannel";
    private static final int NOTIF_ID = 4401;

    private static final String PREFS_NAME = "GarudaYaanaFleetPrefsV4";
    private static final String MODE_SENDER = "SENDER";
    private static final String MODE_RECEIVER = "RECEIVER";
    private static final String GPS_SOURCE_INBUILT = "INBUILT";
    private static final String GPS_SOURCE_EXTERNAL = "EXTERNAL";
    private static final int DEFAULT_PORT = 8085;
    private static final long SEND_INTERVAL_MS = 1500L;

    private SharedPreferences prefs;
    private PowerManager.WakeLock wakeLock;
    private LocationManager locationManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService senderExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService receiverExecutor = Executors.newSingleThreadExecutor();

    private String currentRole = MODE_SENDER;
    private String receiverGpsSource = GPS_SOURCE_INBUILT;
    private Location lastSenderLocation;
    private Location lastReceiverLocation;
    private double senderSessionKm = 0.0;
    private float latestSpeedKmh = 0.0f;
    private String senderTargetIp = "192.168.43.50";
    private String customSubnetMask = "255.255.255.0";
    private int senderTargetPort = DEFAULT_PORT;
    private long senderPacketSeq = 0L;
    private long receiverPacketSeq = 0L;
    private double lastRemoteKm = 0.0;
    private String gpsStatusText = "SEARCHING";
    private volatile boolean isHandshakeSynced = false;
    private long lastAutoScanMs = 0L;
    private Runnable senderLoopRunnable;

    private volatile boolean isReceiverServerRunning = false;
    private ServerSocket receiverServerSocket;

    private final LocationListener senderLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            float acc = location.hasAccuracy() ? location.getAccuracy() : 999f;
            gpsStatusText = String.format(Locale.US, "LOCKED (±%.0fm)", acc);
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
            emitLog(String.format(Locale.US, "BG GPS LOCK: %.5f,%.5f | spd %.1fkm/h | dist %.3fkm",
                    location.getLatitude(), location.getLongitude(), latestSpeedKmh, senderSessionKm));
        }

        @Override
        public void onProviderEnabled(@NonNull String provider) {
            gpsStatusText = "SEARCHING";
        }

        @Override
        public void onProviderDisabled(@NonNull String provider) {
            gpsStatusText = "DISABLED";
            emitLog("BG GPS provider disabled");
        }
    };

    private final LocationListener receiverLocalLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            if (!MODE_RECEIVER.equals(currentRole) || !GPS_SOURCE_INBUILT.equals(receiverGpsSource)) {
                return;
            }
            float acc = location.hasAccuracy() ? location.getAccuracy() : 999f;
            gpsStatusText = String.format(Locale.US, "LOCKED (±%.0fm)", acc);
            if (location.hasSpeed()) {
                latestSpeedKmh = Math.max(0.0f, location.getSpeed() * 3.6f);
            }
            if (lastReceiverLocation != null && acc <= 50f) {
                float deltaMeters = lastReceiverLocation.distanceTo(location);
                if (deltaMeters >= 2.0f) {
                    double deltaKm = deltaMeters / 1000.0;
                    if (!location.hasSpeed() && location.getTime() > lastReceiverLocation.getTime()) {
                        float sec = (location.getTime() - lastReceiverLocation.getTime()) / 1000f;
                        if (sec > 0f) {
                            latestSpeedKmh = (float) (deltaKm / (sec / 3600.0));
                        }
                    }
                    accumulateDistanceIntoPrefs(deltaKm);
                }
            }
            lastReceiverLocation = location;
            emitLog(String.format(Locale.US, "BG INBUILT GPS: %.5f,%.5f | spd %.1fkm/h | acc %.0fm",
                    location.getLatitude(), location.getLongitude(), latestSpeedKmh, acc));
            emitTelemetryUpdate();
        }

        @Override
        public void onProviderEnabled(@NonNull String provider) { }

        @Override
        public void onProviderDisabled(@NonNull String provider) {
            gpsStatusText = "DISABLED";
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        createNotificationChannel();
        acquireWakeLockSafe();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopAllWorkers();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        currentRole = prefs.getString("deviceRole", MODE_SENDER);
        receiverGpsSource = prefs.getString("receiverGpsSource", GPS_SOURCE_INBUILT);
        senderTargetIp = prefs.getString("senderTargetIp", "192.168.43.50");
        senderTargetPort = prefs.getInt("senderTargetPort", DEFAULT_PORT);
        customSubnetMask = prefs.getString("customSubnetMask", "255.255.255.0");

        startForegroundWithProperType(buildNotification("GarudaYaana [" + currentRole + "] Active (Lock-Screen Safe)"));
        configureRoleWorkers();
        return START_STICKY;
    }

    private void startForegroundWithProperType(Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                boolean hasFine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
                boolean hasCoarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    int type = (hasFine || hasCoarse)
                            ? (ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION | ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                            : ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
                    startForeground(NOTIF_ID, notification, type);
                } else {
                    int type = (hasFine || hasCoarse)
                            ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                            : ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
                    startForeground(NOTIF_ID, notification, type);
                }
            } else {
                startForeground(NOTIF_ID, notification);
            }
        } catch (Exception e) {
            try {
                startForeground(NOTIF_ID, notification);
            } catch (Exception ignored) { }
        }
    }

    private void configureRoleWorkers() {
        if (MODE_SENDER.equals(currentRole)) {
            stopReceiverServerSafe();
            stopReceiverLocationSafe();
            startSenderWorkers();
        } else if (MODE_RECEIVER.equals(currentRole)) {
            stopSenderWorkers();
            startReceiverWorkers();
        }
    }

    @SuppressLint("MissingPermission")
    private void startSenderWorkers() {
        isHandshakeSynced = false;
        lastAutoScanMs = 0L;
        emitLog("=== BG SENDER SERVICE ACTIVE (LOCK-PROOF) ===");
        emitLog("LOCAL IP: " + getDeviceIpAddress() + " -> TGT: " + senderTargetIp + ":" + senderTargetPort);

        if (locationManager != null && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                locationManager.removeUpdates(senderLocationListener);
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1.0f, senderLocationListener, Looper.getMainLooper());
                Location lastKnown = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (lastKnown != null && lastSenderLocation == null) {
                    lastSenderLocation = lastKnown;
                    gpsStatusText = "LAST-KNOWN";
                }
            } catch (Exception e) {
                emitLog("BG GPS req err: " + e.getMessage());
            }
        } else {
            emitLog("WARN: Fine Location permission missing in BG Service");
        }

        if (senderLoopRunnable != null) {
            mainHandler.removeCallbacks(senderLoopRunnable);
        }
        senderLoopRunnable = new Runnable() {
            @Override
            public void run() {
                if (!MODE_SENDER.equals(currentRole)) return;
                postLocationToReceiverAsync(lastSenderLocation, senderSessionKm);
                mainHandler.postDelayed(this, SEND_INTERVAL_MS);
            }
        };
        mainHandler.post(senderLoopRunnable);
    }

    private void stopSenderWorkers() {
        if (senderLoopRunnable != null) {
            mainHandler.removeCallbacks(senderLoopRunnable);
            senderLoopRunnable = null;
        }
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(senderLocationListener);
            } catch (Exception ignored) { }
        }
    }

    @SuppressLint("MissingPermission")
    private void startReceiverWorkers() {
        if (GPS_SOURCE_INBUILT.equals(receiverGpsSource)) {
            gpsStatusText = "SEARCHING";
            if (locationManager != null && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED) {
                try {
                    locationManager.removeUpdates(receiverLocalLocationListener);
                    locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1.0f, receiverLocalLocationListener, Looper.getMainLooper());
                } catch (Exception ignored) { }
            }
        } else {
            gpsStatusText = "WAITING EXT";
            stopReceiverLocationSafe();
        }

        if (isReceiverServerRunning) return;
        isReceiverServerRunning = true;

        receiverExecutor.execute(() -> {
            try {
                receiverServerSocket = new ServerSocket();
                receiverServerSocket.setReuseAddress(true);
                receiverServerSocket.bind(new InetSocketAddress(DEFAULT_PORT));
                emitLog("BG HTTP SERVER LISTENING ON " + getDeviceIpAddress() + ":" + DEFAULT_PORT);

                while (isReceiverServerRunning && !receiverServerSocket.isClosed()) {
                    try (Socket client = receiverServerSocket.accept()) {
                        String remoteIp = client.getInetAddress() != null
                                ? client.getInetAddress().getHostAddress() : "unknown";

                        BufferedReader in = new BufferedReader(
                                new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                        String line;
                        int contentLength = 0;
                        while ((line = in.readLine()) != null && !line.isEmpty()) {
                            if (line.toLowerCase(Locale.US).startsWith("content-length:")) {
                                try {
                                    contentLength = Integer.parseInt(line.split(":")[1].trim());
                                } catch (Exception ignored) { }
                            }
                        }

                        StringBuilder body = new StringBuilder();
                        if (contentLength > 0) {
                            char[] buf = new char[contentLength];
                            int total = 0;
                            while (total < contentLength) {
                                int r = in.read(buf, total, contentLength - total);
                                if (r == -1) break;
                                total += r;
                            }
                            body.append(buf, 0, total);
                        }

                        processIncomingLocationPayload(body.toString(), remoteIp);

                        String jsonOk = "{\"ok\":true,\"rx_ip\":\"" + getDeviceIpAddress() + "\"}";
                        byte[] bytes = jsonOk.getBytes(StandardCharsets.UTF_8);
                        String resp = "HTTP/1.1 200 OK\r\n"
                                + "Content-Type: application/json\r\n"
                                + "Content-Length: " + bytes.length + "\r\n"
                                + "Connection: close\r\n\r\n"
                                + jsonOk;
                        OutputStream os = client.getOutputStream();
                        os.write(resp.getBytes(StandardCharsets.UTF_8));
                        os.flush();
                    } catch (Exception ignored) { }
                }
            } catch (Exception e) {
                emitLog("BG Server err: " + e.getMessage());
            }
        });
    }

    private void stopReceiverLocationSafe() {
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(receiverLocalLocationListener);
            } catch (Exception ignored) { }
        }
    }

    private void stopReceiverServerSafe() {
        isReceiverServerRunning = false;
        try {
            if (receiverServerSocket != null) {
                receiverServerSocket.close();
                receiverServerSocket = null;
            }
        } catch (Exception ignored) { }
    }

    private void stopAllWorkers() {
        stopSenderWorkers();
        stopReceiverLocationSafe();
        stopReceiverServerSafe();
    }

    private void accumulateDistanceIntoPrefs(double deltaKm) {
        if (deltaKm <= 0) return;
        boolean isAppStarted = "true".equalsIgnoreCase(prefs.getString("isAppStarted", "true"));
        boolean isTripStarted = "true".equalsIgnoreCase(prefs.getString("isTripStarted", "false"));
        double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
        double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);
        if (isAppStarted) {
            if (isTripStarted) {
                accKm += deltaKm;
            } else {
                dryKm += deltaKm;
            }
            prefs.edit()
                    .putString("accumulatedDistanceKm", String.format(Locale.US, "%.4f", accKm))
                    .putString("dryRunDistanceKm", String.format(Locale.US, "%.4f", dryKm))
                    .apply();
        }
    }

    private void postLocationToReceiverAsync(Location loc, double distKm) {
        senderExecutor.execute(() -> {
            senderPacketSeq++;
            final long seq = senderPacketSeq;
            final String myIp = getDeviceIpAddress();
            final double lat = (loc != null) ? loc.getLatitude() : 0.0;
            final double lon = (loc != null) ? loc.getLongitude() : 0.0;
            final float spd = (loc != null) ? (loc.getSpeed() * 3.6f) : 0.0f;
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
                        emitLog("BG AUTO-HANDSHAKE SYNCED -> " + senderTargetIp + ":" + senderTargetPort);
                        updateNotification("GarudaYaana SENDER -> " + senderTargetIp + " (LIVE)");
                    }
                    if (seq % 10 == 0) {
                        updateNotification(String.format(Locale.US, "GarudaYaana TX #%d | %.2f km | %.0f km/h", seq, distKm, spd));
                    }
                    emitLog(String.format(Locale.US,
                            "BG TX #%d [OK -> %s] GPS:%s | %.5f,%.5f | km:%.3f | spd:%.1f",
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
                            emitLog("BG AUTO-SYNC FOUND RECEIVER -> " + senderTargetIp + ":" + senderTargetPort);
                            updateNotification("GarudaYaana SENDER -> " + senderTargetIp + " (LIVE)");
                            return;
                        }
                    }
                }

                isHandshakeSynced = false;
                emitLog(String.format(Locale.US,
                        "BG TX #%d [SCANNING -> %s:%d] GPS:%s | km:%.3f",
                        seq, senderTargetIp, senderTargetPort, (hasFix ? "YES" : "NO-FIX"), distKm));
            } catch (Exception e) {
                emitLog("BG TX err: " + e.getMessage());
            }
        });
    }

    private void processIncomingLocationPayload(String rawJson, String remoteIp) {
        if (rawJson == null || rawJson.trim().isEmpty()) return;
        try {
            JSONObject obj = new JSONObject(rawJson);
            long seq = obj.optLong("seq", ++receiverPacketSeq);
            double incomingKm = obj.optDouble("total_km", lastRemoteKm);
            double lat = obj.optDouble("lat", 0.0);
            double lon = obj.optDouble("lon", 0.0);
            double spd = obj.optDouble("speed_kmh", 0.0);
            boolean hasFix = obj.optBoolean("gps_fix", (lat != 0.0 || lon != 0.0));

            if (!GPS_SOURCE_EXTERNAL.equals(receiverGpsSource)) {
                return;
            }

            gpsStatusText = hasFix ? ("EXT LOCKED (" + remoteIp + ")") : ("EXT NO-FIX (" + remoteIp + ")");
            latestSpeedKmh = (float) Math.max(0.0, spd);

            double deltaKm = (incomingKm >= lastRemoteKm) ? (incomingKm - lastRemoteKm) : incomingKm;
            lastRemoteKm = incomingKm;
            accumulateDistanceIntoPrefs(deltaKm);

            String reportedSenderIp = obj.optString("sender_ip", remoteIp);
            emitLog(String.format(Locale.US,
                    "BG RX #%d [SRC:%s] GPS:%s | %.5f,%.5f | km:%.3f | spd:%.1f",
                    seq, reportedSenderIp, (hasFix ? "YES" : "NO-FIX"), lat, lon, incomingKm, spd));

            emitTelemetryUpdate();
        } catch (Exception ignored) { }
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

    private void emitTelemetryUpdate() {
        Intent i = new Intent(BROADCAST_TELEMETRY);
        i.setPackage(getPackageName());
        i.putExtra("speed_kmh", latestSpeedKmh);
        i.putExtra("gps_status", gpsStatusText);
        sendBroadcast(i);
    }

    private void emitLog(String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String line = ts + " " + msg + "\n";
        Intent i = new Intent(BROADCAST_LOG);
        i.setPackage(getPackageName());
        i.putExtra("log_line", line);
        sendBroadcast(i);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "GarudaYaana Live GPS & Fleet Service",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Keeps GarudaYaana GPS telemetry and server running when screen is locked.");
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text) {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int pendingFlags = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, pendingFlags);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("GarudaYaana Active")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentIntent(pi)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void updateNotification(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildNotification(text));
            }
        } catch (Exception ignored) { }
    }

    private void acquireWakeLockSafe() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GarudaYaana:ServiceWakeLock");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
        } catch (Exception ignored) { }
    }

    private boolean isValidIpv4(String ip) {
        if (ip == null || ip.isEmpty() || "0.0.0.0".equals(ip) || "127.0.0.1".equals(ip)) return false;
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

    private double parseDouble(String s, double fallback) {
        if (s == null || s.trim().isEmpty()) return fallback;
        try {
            double v = Double.parseDouble(s.trim().replace(",", ""));
            return Double.isFinite(v) ? v : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    @Override
    public void onDestroy() {
        stopAllWorkers();
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception ignored) { }
        }
        senderExecutor.shutdownNow();
        receiverExecutor.shutdownNow();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
