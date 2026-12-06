package com.example.garudayaana;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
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
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "GarudaYaanaFleetPrefsV4";
    private static final String MODE_UNSET = "UNSET";
    private static final String MODE_SENDER = "SENDER";
    private static final String MODE_RECEIVER = "RECEIVER";

    private static final String GPS_SOURCE_INBUILT = "INBUILT";
    private static final String GPS_SOURCE_EXTERNAL = "EXTERNAL";

    private static final int DEFAULT_PORT = 8085;
    private static final long SEND_INTERVAL_MS = 1500L;
    private static final int REQ_LOCATION_PERM = 3001;

    private static final String TEMPLATE_FILE_NAME = "garuda_yana_TEMPLATE.csv";
    private static final String DEMO_CAR_FILE_NAME = "garuda_yana_KL01DEMO01.csv";
    private static final String DEMO_AUTO_FILE_NAME = "garuda_yana_KL01DEMO02.csv";
    private static final String DAILY_DEFICIT_CSV_NAME = "garudayana_daily_ledger.csv";

    private static final String DISCLAIMER_TEXT =
            "DISCLAIMER: GarudaYaana is provided 'AS-IS' for informational and operational estimation only. " +
            "The developer/author assumes NO responsibility or liability for any financial loss, trip acceptance decisions, " +
            "app crashes, data loss, or mobile hardware/GPS issues. The driver/user bears sole responsibility for " +
            "safe driving, traffic compliance, and business decisions.";

    private SharedPreferences prefs;
    private String deviceRole = MODE_UNSET;
    private PowerManager.WakeLock wakeLock;
    private AlertDialog activeDialog = null;

    // Large Single-Line Readout Views (Always visible in RECEIVER mode, filling screen width)
    private TextView tvBigSingleLinePrimary;
    private TextView tvBigSingleLineSecondary;

    // Bottom Centered Compact Strip with SHOW/HIDE button
    private TextView tvBottomCompactInfo;
    private Button btnToggleShowHide;

    // Collapsible Full Menu Container (Hidden by default until SHOW is clicked)
    private LinearLayout llCollapsibleFullMenu;
    private boolean isFullMenuVisible = false;

    // Always-visible Live Command Window at the bottom of Receiver screen
    private TextView tvAlwaysLiveCommandWindow;
    private ScrollView svAlwaysLiveCommand;

    // Profit / Loss Status Card (Inside Show/Hide drawer)
    private TextView tvProfitLossStatus;
    private TextView tvMeterSummary;
    private TextView tvPlatformBreakdown;

    // Legacy / Full Working Views from activity_main.xml
    private TextView tvVehicleStatus;
    private TextView tvGpsNavStatus;
    private TextView tvRunningCostPerKm;
    private TextView tvTodayTotalCost;
    private TextView tvKmReadDisplay;
    private TextView tvCurrentAvg;

    private Spinner spnQuickPlatform;
    private EditText etTotalRevenueInput;
    private Button btnUpdateRevenue;

    private TextView tvOdoMeter;
    private TextView tvTotalDist;
    private TextView tvMinReqAvg;
    private TextView tvWaitTime;
    private TextView tvDryRun;
    private TextView tvEarnings;
    private TextView tvAvgFuelCons;
    private TextView tvAvailFuel;

    private TextView tvFlashOfferGuide;
    private Spinner spnPassDuration;
    private EditText etPlatformPassCost;
    private EditText etTripKmCheck;
    private EditText etFlashFareCheck;
    private Button btnCalcPlatformTrip;
    private TextView tvFlashFareResult;
    private TextView tvRange1to3;
    private TextView tvRange4to6;
    private TextView tvRange7to10;

    private TextView tvPlatformFeasibility;
    private TextView tvLiveNetProfit;
    private TextView tvTargetGap;

    private Button btnAppToggle;
    private Button btnTripToggle;
    private Button btnExitApp;
    private Button btnVehicleConfig;
    private Button btnSubPlan;
    private Button btnExpense;
    private Button btnTips;
    private Button btnShareCSV;
    private Button btnSaveDailyLedger;
    private Button btnTargetIpMask;
    private TextView tvTerminalLog;
    private ScrollView svTerminal;

    // Sender UI Views
    private TextView tvSenderCommandOutput;
    private ScrollView svSenderCommand;

    // Network & GPS State
    private LocationManager locationManager;
    private Location lastSenderLocation;
    private double senderSessionKm = 0.0;
    private float latestSpeedKmh = 0.0f;
    private String senderTargetIp = "192.168.43.50";
    private String customSubnetMask = "255.255.255.0";
    private int senderTargetPort = DEFAULT_PORT;
    private long senderPacketSeq = 0L;
    private String senderGpsStatus = "SEARCHING";
    private volatile boolean isHandshakeSynced = false;
    private long lastAutoScanMs = 0L;
    private final ExecutorService senderExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable senderLoopRunnable;

    private String receiverGpsSource = GPS_SOURCE_INBUILT;
    private Location lastLocalReceiverLocation;
    private final ExecutorService receiverExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean isReceiverServerRunning = false;
    private ServerSocket receiverServerSocket;
    private double lastRemoteKm = 0.0;
    private long receiverPacketSeq = 0L;
    private String receiverGpsStatus = "WAITING";

    // --- Reinstated Full Vehicle Profile & Fixed Cost Engine from Old Config ---
    public static class CustomExpense {
        String name;
        double amount;
        String period; // Daily, Monthly, Yearly

        public CustomExpense(String name, double amount, String period) {
            this.name = name;
            this.amount = amount;
            this.period = period;
        }
    }

    private String regNumber = "KL01DEMO01";
    private String vehicleName = "Demo WagonR CNG";
    private String vehicleType = "Cab-CNG";
    private String ownership = "Commercial";
    private double fuelCapacity = 9.0;
    private String fuelType = "CNG";
    private double fuelRatePerUnit = 92.0;
    private double exShowroomPrice = 750000.0;
    private double insuranceAmount = 24000.0;
    private String insuranceExpiry = "31/12/2027";
    private double roadTaxAmount = 8000.0;
    private String roadTaxExpiry = "31/12/2027";
    private double pollutionAmount = 500.0;
    private String pollutionExpiry = "30/06/2027";
    private int depreciationPercent = 10;
    private String batteryInstallDate = "01/01/2026";
    private double vehicleOdoBaseline = 45000.0;
    private double balanceInHandNow = 5000.0;
    private double maxExpectedRangeKm = 210.0;
    private double fuelResetOdoMarker = 45000.0;

    private int tyreCount = 5;
    private double tyreUnitPrice = 5500.0;
    private double tyreReplacementKm = 30000.0;

    private double dailyNetIncomeGoal = 2000.0;
    private double dailyTargetKm = 120.0;
    private double dailyStandingCost = 0.0;

    private final ArrayList<String> speechPlatformsList = new ArrayList<>();
    private final ArrayList<CustomExpense> expenseFleetList = new ArrayList<>();

    private final LocationListener receiverLocalLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            if (!MODE_RECEIVER.equals(deviceRole) || !GPS_SOURCE_INBUILT.equals(receiverGpsSource)) {
                return;
            }
            float acc = location.hasAccuracy() ? location.getAccuracy() : 999f;
            receiverGpsStatus = String.format(Locale.US, "LOCKED (±%.0fm)", acc);
            if (location.hasSpeed()) {
                latestSpeedKmh = Math.max(0.0f, location.getSpeed() * 3.6f);
            }

            if (lastLocalReceiverLocation != null && acc <= 50f) {
                float deltaMeters = lastLocalReceiverLocation.distanceTo(location);
                if (deltaMeters >= 2.0f) {
                    double deltaKm = deltaMeters / 1000.0;
                    if (!location.hasSpeed() && location.getTime() > lastLocalReceiverLocation.getTime()) {
                        float sec = (location.getTime() - lastLocalReceiverLocation.getTime()) / 1000f;
                        if (sec > 0f) {
                            latestSpeedKmh = (float) ((deltaKm / (sec / 3600.0)));
                        }
                    }
                    boolean isAppStarted = "true".equalsIgnoreCase(prefs.getString("isAppStarted", "true"));
                    boolean isTripStarted = "true".equalsIgnoreCase(prefs.getString("isTripStarted", "false"));
                    double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
                    double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);
                    if (isAppStarted && deltaKm > 0) {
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
            }
            lastLocalReceiverLocation = location;
            appendTerminal(String.format(Locale.US, "INBUILT GPS: %.5f,%.5f | spd %.1fkm/h | acc %.0fm",
                    location.getLatitude(), location.getLongitude(), latestSpeedKmh, acc));
            mainHandler.post(() -> {
                if (tvGpsNavStatus != null) {
                    tvGpsNavStatus.setText("GPS: " + receiverGpsStatus);
                }
                refreshUi();
            });
        }

        @Override
        public void onProviderEnabled(@NonNull String provider) { }

        @Override
        public void onProviderDisabled(@NonNull String provider) {
            receiverGpsStatus = "DISABLED";
            appendTerminal("Inbuilt GPS disabled");
        }
    };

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
            appendTerminal(String.format(Locale.US, "GPS LOCK: %.5f,%.5f | spd %.1fkm/h | dist %.3fkm",
                    location.getLatitude(), location.getLongitude(), latestSpeedKmh, senderSessionKm));
        }

        @Override
        public void onProviderEnabled(@NonNull String provider) {
            senderGpsStatus = "SEARCHING";
            appendTerminal("GPS provider enabled");
        }

        @Override
        public void onProviderDisabled(@NonNull String provider) {
            senderGpsStatus = "DISABLED";
            appendTerminal("GPS provider disabled");
        }
    };

    private final BroadcastReceiver serviceBroadcastReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String action = intent.getAction();
            if (GarudaForegroundService.BROADCAST_LOG.equals(action)) {
                String line = intent.getStringExtra("log_line");
                if (line != null) {
                    appendRawTerminalLine(line);
                }
            } else if (GarudaForegroundService.BROADCAST_TELEMETRY.equals(action)) {
                latestSpeedKmh = intent.getFloatExtra("speed_kmh", latestSpeedKmh);
                String gpsSt = intent.getStringExtra("gps_status");
                if (gpsSt != null && !gpsSt.isEmpty()) {
                    receiverGpsStatus = gpsSt;
                    if (tvGpsNavStatus != null) {
                        tvGpsNavStatus.setText("GPS: " + receiverGpsStatus);
                    }
                }
                refreshUi();
            }
        }
    };

    private boolean isServiceReceiverRegistered = false;

    private void registerServiceReceiversSafe() {
        if (isServiceReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(GarudaForegroundService.BROADCAST_LOG);
            filter.addAction(GarudaForegroundService.BROADCAST_TELEMETRY);
            ContextCompat.registerReceiver(this, serviceBroadcastReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
            isServiceReceiverRegistered = true;
        } catch (Exception ignored) { }
    }

    private void unregisterServiceReceiversSafe() {
        if (!isServiceReceiverRegistered) return;
        try {
            unregisterReceiver(serviceBroadcastReceiver);
        } catch (Exception ignored) { }
        isServiceReceiverRegistered = false;
    }

    private void startOrSyncForegroundService() {
        try {
            Intent svc = new Intent(this, GarudaForegroundService.class);
            svc.setAction(GarudaForegroundService.ACTION_START_OR_UPDATE);
            ContextCompat.startForegroundService(this, svc);
        } catch (Exception e) {
            appendTerminal("FG Service start err: " + e.getMessage());
        }
    }

    private void promptIgnoreBatteryOptimizationsIfNeeded() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                    Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                }
            }
        } catch (Exception ignored) { }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        acquireWakeLockSafe();

        registerServiceReceiversSafe();
        ensureDemoAndTemplateCsvFilesExist();
        loadSelectedVehicleProfileFromCsv();

        deviceRole = prefs.getString("deviceRole", MODE_UNSET);
        receiverGpsSource = prefs.getString("receiverGpsSource", GPS_SOURCE_INBUILT);

        if (MODE_SENDER.equals(deviceRole)) {
            buildSenderCommandOnlyUi();
            activateRoleRuntime();
        } else if (MODE_RECEIVER.equals(deviceRole)) {
            buildReceiverUiWithShowHideWrapper();
            activateRoleRuntime();
        } else {
            buildReceiverUiWithShowHideWrapper();
            promptRoleSelectionDialog();
        }
    }

    private void acquireWakeLockSafe() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GarudaYaana:WakeLock");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(12 * 60 * 60 * 1000L);
            }
        } catch (Exception ignored) { }
    }

    private void dismissActiveDialogSafely() {
        try {
            if (activeDialog != null && activeDialog.isShowing()) {
                activeDialog.dismiss();
            }
        } catch (Exception ignored) { }
        activeDialog = null;
    }

    // =========================================================================================
    // 1. SENDER COMMAND-ONLY TERMINAL UI
    // =========================================================================================
    private void buildSenderCommandOnlyUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        int pad = dp(10);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView header = new TextView(this);
        header.setText("GARUDAYAANA SENDER TERMINAL");
        header.setTextColor(Color.parseColor("#00E676"));
        header.setTextSize(14f);
        header.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        topRow.addView(header, hLp);

        Button btnSwitch = new Button(this);
        btnSwitch.setText("Role / IP");
        btnSwitch.setTextSize(11f);
        btnSwitch.setBackgroundColor(Color.parseColor("#1E293B"));
        btnSwitch.setTextColor(Color.WHITE);
        btnSwitch.setOnClickListener(v -> showRoleSwitchDialog());
        topRow.addView(btnSwitch);

        Button btnEditTarget = new Button(this);
        btnEditTarget.setText("TGT / Mask");
        btnEditTarget.setTextSize(11f);
        btnEditTarget.setBackgroundColor(Color.parseColor("#0F766E"));
        btnEditTarget.setTextColor(Color.WHITE);
        btnEditTarget.setOnClickListener(v -> showTargetAndMaskDialog());
        topRow.addView(btnEditTarget);

        root.addView(topRow);

        svSenderCommand = new ScrollView(this);
        svSenderCommand.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT);
        svLp.setMargins(0, dp(8), 0, 0);

        tvSenderCommandOutput = new TextView(this);
        tvSenderCommandOutput.setTextColor(Color.parseColor("#00FF00"));
        tvSenderCommandOutput.setTextSize(12f);
        tvSenderCommandOutput.setTypeface(Typeface.MONOSPACE);
        svSenderCommand.addView(tvSenderCommandOutput);

        root.addView(svSenderCommand, svLp);
        setContentView(root);
    }

    // =========================================================================================
    // 2. RECEIVER: LARGE SINGLE-LINE READOUTS + BOTTOM CENTERED COMPACT SHOW BAR + LIVE CMD WINDOW
    // =========================================================================================
    private void buildReceiverUiWithShowHideWrapper() {
        LinearLayout outerRoot = new LinearLayout(this);
        outerRoot.setOrientation(LinearLayout.VERTICAL);
        outerRoot.setBackgroundColor(Color.parseColor("#070A0F"));

        // 1. Top / Main Large Single-Line Screen-Filling Readout Panel (Keeps blue accent & large fonts)
        LinearLayout bigSingleLinePanel = new LinearLayout(this);
        bigSingleLinePanel.setOrientation(LinearLayout.VERTICAL);
        bigSingleLinePanel.setBackgroundColor(Color.parseColor("#0B192C"));
        bigSingleLinePanel.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams bigPanelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bigPanelLp.setMargins(dp(8), dp(6), dp(8), dp(4));

        tvBigSingleLinePrimary = new TextView(this);
        tvBigSingleLinePrimary.setTextColor(Color.parseColor("#38BDF8"));
        tvBigSingleLinePrimary.setTextSize(26f);
        tvBigSingleLinePrimary.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvBigSingleLinePrimary.setSingleLine(true);
        tvBigSingleLinePrimary.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        tvBigSingleLinePrimary.setMarqueeRepeatLimit(-1);
        tvBigSingleLinePrimary.setSelected(true);
        bigSingleLinePanel.addView(tvBigSingleLinePrimary);

        tvBigSingleLineSecondary = new TextView(this);
        tvBigSingleLineSecondary.setTextColor(Color.parseColor("#7DD3FC"));
        tvBigSingleLineSecondary.setTextSize(22f);
        tvBigSingleLineSecondary.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvBigSingleLineSecondary.setSingleLine(true);
        tvBigSingleLineSecondary.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        tvBigSingleLineSecondary.setMarqueeRepeatLimit(-1);
        tvBigSingleLineSecondary.setSelected(true);
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secLp.setMargins(0, dp(4), 0, 0);
        bigSingleLinePanel.addView(tvBigSingleLineSecondary, secLp);

        outerRoot.addView(bigSingleLinePanel, bigPanelLp);

        // 2. Collapsible Full Menu Container (Hidden by default until SHOW is clicked)
        llCollapsibleFullMenu = new LinearLayout(this);
        llCollapsibleFullMenu.setOrientation(LinearLayout.VERTICAL);
        llCollapsibleFullMenu.setVisibility(isFullMenuVisible ? View.VISIBLE : View.GONE);

        // Profit / Surplus vs Loss / Deficit Card inside the collapsible drawer
        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setBackgroundColor(Color.parseColor("#2A080C"));
        statusCard.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(dp(8), dp(4), dp(8), dp(4));

        tvProfitLossStatus = new TextView(this);
        tvProfitLossStatus.setText("LOSS / DEFICIT: -₹0");
        tvProfitLossStatus.setTextColor(Color.parseColor("#FF4D4D"));
        tvProfitLossStatus.setTextSize(20f);
        tvProfitLossStatus.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        statusCard.addView(tvProfitLossStatus);

        tvMeterSummary = new TextView(this);
        tvMeterSummary.setText("INC: ₹0 | AVG: ₹0.00/km | REQ: ₹0.00/km");
        tvMeterSummary.setTextColor(Color.parseColor("#FCA5A5"));
        tvMeterSummary.setTextSize(11f);
        tvMeterSummary.setTypeface(Typeface.MONOSPACE);
        statusCard.addView(tvMeterSummary);

        tvPlatformBreakdown = new TextView(this);
        tvPlatformBreakdown.setText("UBER: ₹0 | RAPIDO: ₹0 | SAVARI: ₹0 | DIRECT: ₹0");
        tvPlatformBreakdown.setTextColor(Color.parseColor("#CBD5E1"));
        tvPlatformBreakdown.setTextSize(11f);
        tvPlatformBreakdown.setTypeface(Typeface.MONOSPACE);
        statusCard.addView(tvPlatformBreakdown);

        llCollapsibleFullMenu.addView(statusCard, cardLp);

        // Extra Quick Action Bar inside the collapsible drawer (Save Day CSV + Target IP/Mask)
        LinearLayout extraActionsRow = new LinearLayout(this);
        extraActionsRow.setOrientation(LinearLayout.HORIZONTAL);
        extraActionsRow.setPadding(dp(8), dp(2), dp(8), dp(4));

        btnSaveDailyLedger = new Button(this);
        btnSaveDailyLedger.setText("SAVE DAY CSV & RESET");
        btnSaveDailyLedger.setTextSize(10f);
        btnSaveDailyLedger.setBackgroundColor(Color.parseColor("#0F766E"));
        btnSaveDailyLedger.setTextColor(Color.WHITE);
        btnSaveDailyLedger.setOnClickListener(v -> saveDailyLedgerCsvAndResetDay());
        extraActionsRow.addView(btnSaveDailyLedger, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnTargetIpMask = new Button(this);
        btnTargetIpMask.setText("TGT IP / MASK");
        btnTargetIpMask.setTextSize(10f);
        btnTargetIpMask.setBackgroundColor(Color.parseColor("#1E293B"));
        btnTargetIpMask.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams ipBtnLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ipBtnLp.setMargins(dp(6), 0, 0, 0);
        btnTargetIpMask.setOnClickListener(v -> showTargetAndMaskDialog());
        extraActionsRow.addView(btnTargetIpMask, ipBtnLp);

        llCollapsibleFullMenu.addView(extraActionsRow);

        // Inflate the ENTIRE original R.layout.activity_main inside the collapsible container
        View legacyFullLayout = null;
        try {
            legacyFullLayout = getLayoutInflater().inflate(R.layout.activity_main, llCollapsibleFullMenu, false);
        } catch (Exception ignored) { }

        if (legacyFullLayout != null) {
            llCollapsibleFullMenu.addView(legacyFullLayout, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        ScrollView collapsibleScroll = new ScrollView(this);
        collapsibleScroll.addView(llCollapsibleFullMenu);

        LinearLayout.LayoutParams collScrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        outerRoot.addView(collapsibleScroll, collScrollLp);

        // 3. Bottom Centered Compact Details Bar (including SHOW/HIDE button)
        LinearLayout bottomCompactCenteredStrip = new LinearLayout(this);
        bottomCompactCenteredStrip.setOrientation(LinearLayout.HORIZONTAL);
        bottomCompactCenteredStrip.setGravity(Gravity.CENTER);
        bottomCompactCenteredStrip.setBackgroundColor(Color.parseColor("#0F172A"));
        bottomCompactCenteredStrip.setPadding(dp(8), dp(5), dp(8), dp(5));

        tvBottomCompactInfo = new TextView(this);
        tvBottomCompactInfo.setTextColor(Color.parseColor("#38BDF8"));
        tvBottomCompactInfo.setTextSize(10f);
        tvBottomCompactInfo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvBottomCompactInfo.setGravity(Gravity.CENTER);
        tvBottomCompactInfo.setSingleLine(true);
        bottomCompactCenteredStrip.addView(tvBottomCompactInfo);

        btnToggleShowHide = new Button(this);
        btnToggleShowHide.setText(isFullMenuVisible ? "HIDE" : "SHOW");
        btnToggleShowHide.setTextSize(10f);
        btnToggleShowHide.setMinimumHeight(dp(30));
        btnToggleShowHide.setMinWidth(dp(56));
        btnToggleShowHide.setPadding(dp(8), dp(2), dp(8), dp(2));
        btnToggleShowHide.setBackgroundColor(Color.parseColor("#0284C7"));
        btnToggleShowHide.setTextColor(Color.WHITE);
        btnToggleShowHide.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        toggleLp.setMargins(dp(8), 0, 0, 0);
        btnToggleShowHide.setOnClickListener(v -> {
            isFullMenuVisible = !isFullMenuVisible;
            if (llCollapsibleFullMenu != null) {
                llCollapsibleFullMenu.setVisibility(isFullMenuVisible ? View.VISIBLE : View.GONE);
            }
            btnToggleShowHide.setText(isFullMenuVisible ? "HIDE" : "SHOW");
            refreshUi();
        });
        bottomCompactCenteredStrip.addView(btnToggleShowHide, toggleLp);

        outerRoot.addView(bottomCompactCenteredStrip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 4. Always-Visible Running Command Window at the Very Bottom (Stays visible even when HIDE is active)
        svAlwaysLiveCommand = new ScrollView(this);
        svAlwaysLiveCommand.setBackgroundColor(Color.BLACK);
        svAlwaysLiveCommand.setPadding(dp(8), dp(4), dp(8), dp(6));

        tvAlwaysLiveCommandWindow = new TextView(this);
        tvAlwaysLiveCommandWindow.setTextColor(Color.parseColor("#00FF00"));
        tvAlwaysLiveCommandWindow.setTextSize(11f);
        tvAlwaysLiveCommandWindow.setTypeface(Typeface.MONOSPACE);
        svAlwaysLiveCommand.addView(tvAlwaysLiveCommandWindow);

        LinearLayout.LayoutParams liveCmdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(125));
        outerRoot.addView(svAlwaysLiveCommand, liveCmdLp);

        setContentView(outerRoot);
        bindReceiverFullViews();
        setupReceiverSpinnersAndButtons();
        refreshUi();
    }

    private void bindReceiverFullViews() {
        tvVehicleStatus = findViewById(R.id.tvVehicleStatus);
        tvGpsNavStatus = findViewById(R.id.tvGpsNavStatus);
        tvRunningCostPerKm = findViewById(R.id.tvRunningCostPerKm);
        tvTodayTotalCost = findViewById(R.id.tvTodayTotalCost);
        tvKmReadDisplay = findViewById(R.id.tvKmReadDisplay);
        tvCurrentAvg = findViewById(R.id.tvCurrentAvg);

        spnQuickPlatform = findViewById(R.id.spnQuickPlatform);
        etTotalRevenueInput = findViewById(R.id.etTotalRevenueInput);
        btnUpdateRevenue = findViewById(R.id.btnUpdateRevenue);

        tvOdoMeter = findViewById(R.id.tvOdoMeter);
        tvTotalDist = findViewById(R.id.tvTotalDist);
        tvMinReqAvg = findViewById(R.id.tvMinReqAvg);
        tvWaitTime = findViewById(R.id.tvWaitTime);
        tvDryRun = findViewById(R.id.tvDryRun);
        tvEarnings = findViewById(R.id.tvEarnings);
        tvAvgFuelCons = findViewById(R.id.tvAvgFuelCons);
        tvAvailFuel = findViewById(R.id.tvAvailFuel);

        tvFlashOfferGuide = findViewById(R.id.tvFlashOfferGuide);
        spnPassDuration = findViewById(R.id.spnPassDuration);
        etPlatformPassCost = findViewById(R.id.etPlatformPassCost);
        etTripKmCheck = findViewById(R.id.etTripKmCheck);
        etFlashFareCheck = findViewById(R.id.etFlashFareCheck);
        btnCalcPlatformTrip = findViewById(R.id.btnCalcPlatformTrip);
        tvFlashFareResult = findViewById(R.id.tvFlashFareResult);
        tvRange1to3 = findViewById(R.id.tvRange1to3);
        tvRange4to6 = findViewById(R.id.tvRange4to6);
        tvRange7to10 = findViewById(R.id.tvRange7to10);

        tvPlatformFeasibility = findViewById(R.id.tvPlatformFeasibility);
        tvLiveNetProfit = findViewById(R.id.tvLiveNetProfit);
        tvTargetGap = findViewById(R.id.tvTargetGap);

        btnAppToggle = findViewById(R.id.btnAppToggle);
        btnTripToggle = findViewById(R.id.btnTripToggle);
        btnExitApp = findViewById(R.id.btnExitApp);
        btnVehicleConfig = findViewById(R.id.btnVehicleConfig);
        btnSubPlan = findViewById(R.id.btnSubPlan);
        btnExpense = findViewById(R.id.btnExpense);
        btnTips = findViewById(R.id.btnTips);
        btnShareCSV = findViewById(R.id.btnShareCSV);
        tvTerminalLog = findViewById(R.id.tvTerminalLog);
        svTerminal = findViewById(R.id.svTerminal);
    }

    private void setupReceiverSpinnersAndButtons() {
        refreshQuickPlatformSpinner();

        if (spnPassDuration != null) {
            String[] packs = {"4H Pack", "6H Pack", "8H Pack", "24H Pack"};
            ArrayAdapter<String> dAdapter = new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_item, packs);
            dAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spnPassDuration.setAdapter(dAdapter);
        }

        if (btnAppToggle != null) {
            btnAppToggle.setOnClickListener(v -> {
                boolean active = "true".equalsIgnoreCase(prefs.getString("isAppStarted", "true"));
                prefs.edit().putString("isAppStarted", active ? "false" : "true").apply();
                appendTerminal(active ? "Shift STOPPED" : "Shift STARTED");
                refreshUi();
            });
        }

        if (btnTripToggle != null) {
            btnTripToggle.setOnClickListener(v -> {
                boolean onTrip = "true".equalsIgnoreCase(prefs.getString("isTripStarted", "false"));
                prefs.edit().putString("isTripStarted", onTrip ? "false" : "true").apply();
                appendTerminal(onTrip ? "Trip ENDED" : "Trip STARTED");
                refreshUi();
            });
        }

        if (btnUpdateRevenue != null) {
            btnUpdateRevenue.setOnClickListener(v -> applyPlatformTotalIncomeUpdate());
        }

        if (btnExpense != null) {
            btnExpense.setOnClickListener(v -> showSingleValueInputDialog("Add Today Spot Expense (₹)",
                    "0", val -> {
                        double curExp = parseDouble(prefs.getString("dailySpotExpenses", "0.0"), 0.0);
                        prefs.edit().putString("dailySpotExpenses",
                                String.format(Locale.US, "%.2f", curExp + val)).apply();
                        refreshUi();
                    }));
        }

        if (btnTips != null) {
            btnTips.setOnClickListener(v -> showSingleValueInputDialog("Add Tip / Bonus (₹)",
                    "0", val -> {
                        double curDirect = parseDouble(prefs.getString("platform_total_DIRECT", "0.0"), 0.0);
                        prefs.edit().putString("platform_total_DIRECT",
                                String.format(Locale.US, "%.2f", curDirect + val)).apply();
                        double totalInc = computeTotalPlatformIncome();
                        prefs.edit().putString("dailyEarningsSum",
                                String.format(Locale.US, "%.2f", totalInc)).apply();
                        refreshUi();
                    }));
        }

        if (btnVehicleConfig != null) {
            btnVehicleConfig.setOnClickListener(v -> showCentralConfigLandingMenu());
        }

        if (btnSubPlan != null) {
            btnSubPlan.setOnClickListener(v -> showRoleSwitchDialog());
        }

        if (btnCalcPlatformTrip != null) {
            btnCalcPlatformTrip.setOnClickListener(v -> refreshUi());
        }

        if (btnShareCSV != null) {
            btnShareCSV.setOnClickListener(v -> showShareCsvChooserDialog());
        }

        if (btnExitApp != null) {
            btnExitApp.setOnClickListener(v -> {
                saveAdvancedProfileToCSV();
                try {
                    Intent stopSvc = new Intent(this, GarudaForegroundService.class);
                    stopSvc.setAction(GarudaForegroundService.ACTION_STOP);
                    startService(stopSvc);
                } catch (Exception ignored) { }
                finishAffinity();
            });
        }
    }

    private void refreshQuickPlatformSpinner() {
        if (speechPlatformsList.isEmpty()) {
            speechPlatformsList.add("UBER");
            speechPlatformsList.add("RAPIDO");
            speechPlatformsList.add("KERALA SAVARI");
            speechPlatformsList.add("DIRECT");
        }
        if (spnQuickPlatform != null) {
            ArrayAdapter<String> pAdapter = new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_item, speechPlatformsList);
            pAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spnQuickPlatform.setAdapter(pAdapter);
        }
    }

    // =========================================================================================
    // 3. REINSTATEMENT OF COMPLETE CONFIG HUB, VEHICLE WIZARD, FIXED COSTS, CSV MANAGER & DEMOS
    // =========================================================================================
    private void showCentralConfigLandingMenu() {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("GarudaYaana: Configurations Hub (" + regNumber + ")");

        ScrollView scroll = new ScrollView(this);
        LinearLayout mainLayout = new LinearLayout(this);
        mainLayout.setOrientation(LinearLayout.VERTICAL);
        mainLayout.setPadding(36, 20, 36, 20);
        scroll.addView(mainLayout);

        addConfigButton(mainLayout, "1. Vehicle, Purchase Price, Ins/Tax, Fuel & Tyres", 0xFF006064,
                v -> showVehicleManagerWizard(false));
        addConfigButton(mainLayout, "2. Register New Vehicle CSV Profile", 0xFF00838F,
                v -> showVehicleManagerWizard(true));
        addConfigButton(mainLayout, "3. Add-On Fixed Expenses, EMIs & Monthly Target", 0xFF388E3C,
                v -> showExpensesAndTargetWizard());
        addConfigButton(mainLayout, "4. Manage Platforms (Uber, Rapido, Savari...)", 0xFFE65100,
                v -> showPlatformsManagerWizard());
        addConfigButton(mainLayout, "5. CSV File Manager (Load / Backup / Rename / Del)", 0xFF4527A0,
                v -> showCsvFileManagerDialog());
        addConfigButton(mainLayout, "6. Load Demo Vehicle 1: WagonR CNG (KL01DEMO01)", 0xFF283593, v -> {
            dismissActiveDialogSafely();
            loadDemoVehicle1Cab();
        });
        addConfigButton(mainLayout, "7. Load Demo Vehicle 2: Bajaj Auto CNG (KL01DEMO02)", 0xFF1565C0, v -> {
            dismissActiveDialogSafely();
            loadDemoVehicle2Auto();
        });
        addConfigButton(mainLayout, hasFullFileAccessPermission()
                        ? "8. File Storage Permission: GRANTED (Documents/GarudaYaana)"
                        : "8. Grant All-Files Storage Permission",
                hasFullFileAccessPermission() ? 0xFF2E7D32 : 0xFFD84315,
                v -> promptForAllFilesAccessPermission());
        addConfigButton(mainLayout, "9. Full Reset (Restore Demo & Clear Shift)", 0xFFB71C1C,
                v -> confirmAndExecuteFullReset());
        addConfigButton(mainLayout, "10. View Terms & Disclaimer", 0xFF424242, v -> {
            dismissActiveDialogSafely();
            activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                    .setTitle("Terms & Disclaimer")
                    .setMessage(DISCLAIMER_TEXT)
                    .setPositiveButton("OK", (d, w) -> d.dismiss())
                    .create();
            activeDialog.show();
        });

        builder.setView(scroll);
        builder.setNegativeButton("Close", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    private void addConfigButton(LinearLayout parent, String text, int colorHex, View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setBackgroundTintList(ColorStateList.valueOf(colorHex));
        btn.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        btn.setOnClickListener(listener);
        parent.addView(btn, lp);
    }

    private void showVehicleManagerWizard(final boolean forceNewRegistration) {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle(forceNewRegistration ? "Register New Vehicle CSV" : "Vehicle Purchase, Tax, Ins, Fuel & Tyres");
        builder.setCancelable(true);

        ScrollView scrollWrapper = new ScrollView(this);
        LinearLayout mainContainer = new LinearLayout(this);
        mainContainer.setOrientation(LinearLayout.VERTICAL);
        mainContainer.setPadding(36, 20, 36, 20);
        scrollWrapper.addView(mainContainer);

        final EditText etReg = createDialogEditText(this, "Registration Number (CSV Filename):",
                forceNewRegistration ? "" : regNumber, mainContainer);
        final EditText etName = createDialogEditText(this, "Vehicle Model / Name:",
                forceNewRegistration ? "" : vehicleName, mainContainer);
        final EditText etType = createDialogEditText(this, "Vehicle Type (Cab-CNG / Auto-CNG / Cab-Diesel):",
                vehicleType, mainContainer);
        final EditText etOwnership = createDialogEditText(this, "Ownership (Commercial / Own):",
                ownership, mainContainer);

        final EditText etExShowroom = createDialogEditText(this, "Vehicle Purchase / Ex-Showroom Price (₹):",
                String.format(Locale.US, "%.0f", exShowroomPrice), mainContainer);
        final EditText etDep = createDialogEditText(this, "Annual Depreciation (%):",
                String.valueOf(depreciationPercent), mainContainer);

        final EditText etInsurance = createDialogEditText(this, "Annual Insurance Amount (₹):",
                String.format(Locale.US, "%.0f", insuranceAmount), mainContainer);
        final EditText etInsExp = createDialogEditText(this, "Insurance Renewal / Expiry Date (DD/MM/YYYY):",
                insuranceExpiry, mainContainer);
        final EditText etRoadTax = createDialogEditText(this, "Annual Road Tax Amount (₹):",
                String.format(Locale.US, "%.0f", roadTaxAmount), mainContainer);
        final EditText etTaxExp = createDialogEditText(this, "Road Tax Renewal / Expiry Date (DD/MM/YYYY):",
                roadTaxExpiry, mainContainer);
        final EditText etPollution = createDialogEditText(this, "Annual Pollution / PUC Amount (₹):",
                String.format(Locale.US, "%.0f", pollutionAmount), mainContainer);
        final EditText etPolExp = createDialogEditText(this, "Pollution Renewal / Expiry Date (DD/MM/YYYY):",
                pollutionExpiry, mainContainer);
        final EditText etBatDate = createDialogEditText(this, "Battery Install / Renewal Date (DD/MM/YYYY):",
                batteryInstallDate, mainContainer);

        final EditText etFuelType = createDialogEditText(this, "Fuel Type (CNG / Petrol / Diesel / EV):",
                fuelType, mainContainer);
        final EditText etFuelCap = createDialogEditText(this, "Fuel Tank Capacity (Kg / Liters):",
                String.valueOf(fuelCapacity), mainContainer);
        final EditText etFuelRate = createDialogEditText(this, "Fuel Rate per Unit (₹):",
                String.valueOf(fuelRatePerUnit), mainContainer);
        final EditText etMaxRange = createDialogEditText(this, "Expected Full-Tank Range (km):",
                String.valueOf(maxExpectedRangeKm), mainContainer);

        final EditText etOdoBase = createDialogEditText(this, "Current Odometer Baseline (km):",
                String.format(Locale.US, "%.1f", vehicleOdoBaseline), mainContainer);
        final EditText etTyreCount = createDialogEditText(this, "Total Tyres (e.g. 5 for Car, 4 for Auto):",
                String.valueOf(tyreCount), mainContainer);
        final EditText etTyrePrice = createDialogEditText(this, "Price per Tyre (₹):",
                String.valueOf(tyreUnitPrice), mainContainer);
        final EditText etTyreLifeKm = createDialogEditText(this, "Tyre Replacement Life (km):",
                String.valueOf(tyreReplacementKm), mainContainer);

        final EditText etDailyGoal = createDialogEditText(this, "Daily Net Take-Home Target (₹):",
                String.format(Locale.US, "%.0f", dailyNetIncomeGoal), mainContainer);
        final EditText etDailyKm = createDialogEditText(this, "Daily Target KM (for Fixed Cost/km split):",
                String.format(Locale.US, "%.0f", dailyTargetKm), mainContainer);

        builder.setView(scrollWrapper);
        builder.setPositiveButton("Write to Garuda CSV & Apply", (dialog, which) -> {
            String inputReg = etReg.getText().toString().trim().toUpperCase(Locale.US).replaceAll("[^A-Z0-9_-]", "");
            String inputName = etName.getText().toString().trim();
            if (inputReg.isEmpty()) inputReg = "KL01CAB01";
            if (inputName.isEmpty()) inputName = "Cab Vehicle";

            if (forceNewRegistration) {
                expenseFleetList.clear();
            }
            regNumber = inputReg;
            vehicleName = inputName;
            vehicleType = etType.getText().toString().trim();
            ownership = etOwnership.getText().toString().trim();

            exShowroomPrice = parseDouble(etExShowroom.getText().toString(), exShowroomPrice);
            depreciationPercent = (int) parseDouble(etDep.getText().toString(), depreciationPercent);

            insuranceAmount = parseDouble(etInsurance.getText().toString(), insuranceAmount);
            insuranceExpiry = etInsExp.getText().toString().trim();
            roadTaxAmount = parseDouble(etRoadTax.getText().toString(), roadTaxAmount);
            roadTaxExpiry = etTaxExp.getText().toString().trim();
            pollutionAmount = parseDouble(etPollution.getText().toString(), pollutionAmount);
            pollutionExpiry = etPolExp.getText().toString().trim();
            batteryInstallDate = etBatDate.getText().toString().trim();

            fuelType = etFuelType.getText().toString().trim();
            fuelCapacity = parseDouble(etFuelCap.getText().toString(), fuelCapacity);
            fuelRatePerUnit = parseDouble(etFuelRate.getText().toString(), fuelRatePerUnit);
            maxExpectedRangeKm = Math.max(1.0, parseDouble(etMaxRange.getText().toString(), maxExpectedRangeKm));

            vehicleOdoBaseline = parseDouble(etOdoBase.getText().toString(), vehicleOdoBaseline);
            tyreCount = (int) parseDouble(etTyreCount.getText().toString(), tyreCount);
            tyreUnitPrice = parseDouble(etTyrePrice.getText().toString(), tyreUnitPrice);
            tyreReplacementKm = Math.max(1.0, parseDouble(etTyreLifeKm.getText().toString(), tyreReplacementKm));

            dailyNetIncomeGoal = parseDouble(etDailyGoal.getText().toString(), dailyNetIncomeGoal);
            dailyTargetKm = Math.max(1.0, parseDouble(etDailyKm.getText().toString(), dailyTargetKm));

            prefs.edit()
                    .putString("selectedVehicleReg", regNumber)
                    .putString("vehicleOdoBaseline", String.format(Locale.US, "%.2f", vehicleOdoBaseline))
                    .putString("vehicleCostAmount", String.format(Locale.US, "%.0f", exShowroomPrice))
                    .putString("monthlyIncomeTarget", String.format(Locale.US, "%.0f", dailyNetIncomeGoal * 26.0))
                    .putString("dailyTargetKm", String.format(Locale.US, "%.0f", dailyTargetKm))
                    .apply();

            saveAdvancedProfileToCSV();
            refreshUi();
            appendTerminal("SAVED CSV: garuda_yana_" + regNumber + ".csv");
            Toast.makeText(this, "Saved to garuda_yana_" + regNumber + ".csv", Toast.LENGTH_LONG).show();
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    private void showExpensesAndTargetWizard() {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("Add-On Fixed Expenses, EMIs & Monthly Target");

        ScrollView scrollWrapper = new ScrollView(this);
        LinearLayout mainContainer = new LinearLayout(this);
        mainContainer.setOrientation(LinearLayout.VERTICAL);
        mainContainer.setPadding(36, 20, 36, 20);
        scrollWrapper.addView(mainContainer);

        final EditText etMonthlyGoal = createDialogEditText(this,
                "Monthly Net Income Requirement Target (₹ / 26 working days):",
                String.format(Locale.US, "%.0f", dailyNetIncomeGoal * 26.0), mainContainer);
        etMonthlyGoal.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        final EditText etTargetKmDay = createDialogEditText(this,
                "Expected Daily Running KM (e.g. 120 km):",
                String.format(Locale.US, "%.0f", dailyTargetKm), mainContainer);
        etTargetKmDay.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        TextView tvHdr = new TextView(this);
        tvHdr.setText("\nAdd-On Fixed Expenses (EMI, Service, Mobile, Permit):");
        tvHdr.setTextColor(Color.parseColor("#38BDF8"));
        tvHdr.setPadding(0, dp(8), 0, dp(4));
        mainContainer.addView(tvHdr);

        final LinearLayout expenseContainerLayout = new LinearLayout(this);
        expenseContainerLayout.setOrientation(LinearLayout.VERTICAL);
        mainContainer.addView(expenseContainerLayout);

        for (CustomExpense existingExpense : expenseFleetList) {
            addDynamicExpenseRowEntry(this, expenseContainerLayout, existingExpense);
        }

        Button btnAddNewRow = new Button(this);
        btnAddNewRow.setText("+ Add Add-On Fixed Expense / EMI Row");
        btnAddNewRow.setBackgroundTintList(ColorStateList.valueOf(0xFF388E3C));
        btnAddNewRow.setTextColor(Color.WHITE);
        btnAddNewRow.setOnClickListener(v -> addDynamicExpenseRowEntry(this, expenseContainerLayout,
                new CustomExpense("", 0.0, "Monthly")));
        mainContainer.addView(btnAddNewRow);

        builder.setView(scrollWrapper);
        builder.setPositiveButton("Save & Recalculate CSV", (dialog, which) -> {
            double monthlyReq = parseDouble(etMonthlyGoal.getText().toString(), dailyNetIncomeGoal * 26.0);
            dailyNetIncomeGoal = monthlyReq / 26.0;
            dailyTargetKm = Math.max(1.0, parseDouble(etTargetKmDay.getText().toString(), dailyTargetKm));

            ArrayList<CustomExpense> bufferList = new ArrayList<>();
            for (int i = 0; i < expenseContainerLayout.getChildCount(); i++) {
                LinearLayout row = (LinearLayout) expenseContainerLayout.getChildAt(i);
                String n = ((EditText) row.getChildAt(0)).getText().toString().trim();
                String aStr = ((EditText) row.getChildAt(1)).getText().toString().trim();
                String p = ((Spinner) row.getChildAt(2)).getSelectedItem().toString();
                if (!n.isEmpty() && !aStr.isEmpty()) {
                    bufferList.add(new CustomExpense(n, parseDouble(aStr, 0.0), p));
                }
            }
            expenseFleetList.clear();
            expenseFleetList.addAll(bufferList);

            prefs.edit()
                    .putString("monthlyIncomeTarget", String.format(Locale.US, "%.0f", monthlyReq))
                    .putString("dailyTargetKm", String.format(Locale.US, "%.0f", dailyTargetKm))
                    .apply();

            saveAdvancedProfileToCSV();
            refreshUi();
            appendTerminal("UPDATED FIXED EXPENSES & TARGET -> CSV");
        });
        builder.setNegativeButton("Close", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    private void addDynamicExpenseRowEntry(Context ctx, LinearLayout container, CustomExpense expenseData) {
        final LinearLayout rowLine = new LinearLayout(ctx);
        rowLine.setOrientation(LinearLayout.HORIZONTAL);
        rowLine.setPadding(0, 8, 0, 8);

        final EditText etNameInput = new EditText(ctx);
        etNameInput.setHint("Expense (e.g. EMI)");
        etNameInput.setText(expenseData.name);
        etNameInput.setTextColor(Color.WHITE);
        etNameInput.setHintTextColor(0xFFCFD8DC);
        etNameInput.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f));
        rowLine.addView(etNameInput);

        final EditText etAmtInput = new EditText(ctx);
        etAmtInput.setHint("₹");
        etAmtInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmtInput.setText(expenseData.amount <= 0 ? "" : String.format(Locale.US, "%.0f", expenseData.amount));
        etAmtInput.setTextColor(Color.WHITE);
        etAmtInput.setHintTextColor(0xFFCFD8DC);
        etAmtInput.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f));
        rowLine.addView(etAmtInput);

        final Spinner spnPeriodInput = new Spinner(ctx);
        ArrayList<String> opts = new ArrayList<>();
        opts.add("Daily");
        opts.add("Monthly");
        opts.add("Yearly");
        ArrayAdapter<String> ad = new ArrayAdapter<>(ctx, android.R.layout.simple_spinner_item, opts);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spnPeriodInput.setAdapter(ad);
        for (int i = 0; i < opts.size(); i++) {
            if (opts.get(i).equalsIgnoreCase(expenseData.period)) spnPeriodInput.setSelection(i);
        }
        spnPeriodInput.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f));
        rowLine.addView(spnPeriodInput);

        container.addView(rowLine);
    }

    private void showPlatformsManagerWizard() {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("Manage Ride-Hailing Platforms");

        ScrollView scrollWrapper = new ScrollView(this);
        LinearLayout mainContainer = new LinearLayout(this);
        mainContainer.setOrientation(LinearLayout.VERTICAL);
        mainContainer.setPadding(36, 20, 36, 20);
        scrollWrapper.addView(mainContainer);

        TextView tvList = new TextView(this);
        tvList.setText("Active Platforms: " + String.join(", ", speechPlatformsList));
        tvList.setTextColor(Color.WHITE);
        tvList.setPadding(0, 0, 0, dp(8));
        mainContainer.addView(tvList);

        final EditText etNewAppInput = createDialogEditText(this, "Add Platform (e.g. OLA, INDRIVE):", "", mainContainer);
        Button btnAddApp = new Button(this);
        btnAddApp.setText("+ Add Platform to CSV");
        btnAddApp.setBackgroundTintList(ColorStateList.valueOf(0xFF006064));
        btnAddApp.setTextColor(Color.WHITE);
        btnAddApp.setOnClickListener(v -> {
            String appLabel = etNewAppInput.getText().toString().trim().toUpperCase(Locale.US);
            if (!appLabel.isEmpty() && !speechPlatformsList.contains(appLabel)) {
                speechPlatformsList.add(appLabel);
                saveAdvancedProfileToCSV();
                refreshQuickPlatformSpinner();
                tvList.setText("Active Platforms: " + String.join(", ", speechPlatformsList));
                etNewAppInput.setText("");
                Toast.makeText(this, "Added " + appLabel, Toast.LENGTH_SHORT).show();
            }
        });
        mainContainer.addView(btnAddApp);

        builder.setView(scrollWrapper);
        builder.setPositiveButton("Done", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    // =========================================================================================
    // 4. DEMO PROFILES & GARUDA CSV READ / WRITE / BACKUP / RENAME / DELETE
    // =========================================================================================
    private void ensureDemoAndTemplateCsvFilesExist() {
        try {
            File dir = getStorageDirectory();
            File templateFile = new File(dir, TEMPLATE_FILE_NAME);
            if (!templateFile.exists() || templateFile.length() == 0) {
                writeDemoCsvFile(templateFile, getDemo1CsvRow());
            }
            File demo1File = new File(dir, DEMO_CAR_FILE_NAME);
            if (!demo1File.exists() || demo1File.length() == 0) {
                writeDemoCsvFile(demo1File, getDemo1CsvRow());
            }
            File demo2File = new File(dir, DEMO_AUTO_FILE_NAME);
            if (!demo2File.exists() || demo2File.length() == 0) {
                writeDemoCsvFile(demo2File, getDemo2CsvRow());
            }
        } catch (Exception ignored) { }
    }

    private String getCsvHeaderLine() {
        return "RegNumber,VehicleName,VehicleType,Ownership,FuelCap,FuelType,FuelRate,ExShowroom,VehicleOdoBaseline,MaxRangeKm,BalanceInHand,InsAmt,InsExp,TaxAmt,TaxExp,PolAmt,PolExp,DepPct,BatDate,FuelMarker,AppsList,SerializedExpenses,TyreCount,TyreUnitPrice,TyreLifeKm,DailyNetTarget\n";
    }

    private String getDemo1CsvRow() {
        return "KL01DEMO01,Demo WagonR CNG,Cab-CNG,Commercial,9.0,CNG,92.0,750000.0,45000.0,210.0,5000.0,24000.0,31/12/2027,8000.0,31/12/2027,500.0,30/06/2027,10,01/01/2026,45000.0,UBER;RAPIDO;KERALA SAVARI;DIRECT,Cab EMI#14500.0#Monthly|Mobile & Data#600.0#Monthly|Routine Service#1500.0#Monthly,5,5500.0,30000.0,2000.0\n";
    }

    private String getDemo2CsvRow() {
        return "KL01DEMO02,Demo Bajaj Auto CNG,Auto-CNG,Commercial,4.5,CNG,92.0,285000.0,18000.0,145.0,2500.0,8500.0,31/12/2027,2400.0,31/12/2027,300.0,30/06/2027,10,01/01/2026,18000.0,UBER;RAPIDO;KERALA SAVARI;DIRECT,Auto EMI#6800.0#Monthly|Mobile & Data#400.0#Monthly|Oil & Service#800.0#Monthly,4,2200.0,22000.0,1200.0\n";
    }

    private void writeDemoCsvFile(File targetFile, String row) {
        try (FileOutputStream fos = new FileOutputStream(targetFile, false)) {
            fos.write((getCsvHeaderLine() + row).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void loadDemoVehicle1Cab() {
        File dir = getStorageDirectory();
        File demo1 = new File(dir, DEMO_CAR_FILE_NAME);
        writeDemoCsvFile(demo1, getDemo1CsvRow());
        parseAdvancedVehicleCSV(demo1);
        prefs.edit().putString("selectedVehicleReg", "KL01DEMO01").apply();
        refreshUi();
        appendTerminal("LOADED DEMO 1: KL01DEMO01 (WagonR CNG)");
        Toast.makeText(this, "Loaded Demo 1: WagonR CNG", Toast.LENGTH_SHORT).show();
    }

    private void loadDemoVehicle2Auto() {
        File dir = getStorageDirectory();
        File demo2 = new File(dir, DEMO_AUTO_FILE_NAME);
        writeDemoCsvFile(demo2, getDemo2CsvRow());
        parseAdvancedVehicleCSV(demo2);
        prefs.edit().putString("selectedVehicleReg", "KL01DEMO02").apply();
        refreshUi();
        appendTerminal("LOADED DEMO 2: KL01DEMO02 (Bajaj Auto CNG)");
        Toast.makeText(this, "Loaded Demo 2: Bajaj Auto CNG", Toast.LENGTH_SHORT).show();
    }

    private void loadSelectedVehicleProfileFromCsv() {
        try {
            File dir = getStorageDirectory();
            String preferredReg = prefs.getString("selectedVehicleReg", "KL01DEMO01").trim().toUpperCase(Locale.US);
            File chosen = new File(dir, "garuda_yana_" + preferredReg + ".csv");
            if (!chosen.exists()) {
                File[] files = dir.listFiles((d, name) ->
                        name.startsWith("garuda_yana_") && name.endsWith(".csv") && !name.contains("_BACKUP_"));
                if (files != null && files.length > 0) {
                    chosen = files[0];
                }
            }
            if (chosen.exists()) {
                parseAdvancedVehicleCSV(chosen);
            } else {
                setDefaultDemo1InMemory();
            }
        } catch (Exception ignored) {
            setDefaultDemo1InMemory();
        }
    }

    private void setDefaultDemo1InMemory() {
        regNumber = "KL01DEMO01";
        vehicleName = "Demo WagonR CNG";
        vehicleType = "Cab-CNG";
        ownership = "Commercial";
        fuelCapacity = 9.0;
        fuelType = "CNG";
        fuelRatePerUnit = 92.0;
        exShowroomPrice = 750000.0;
        insuranceAmount = 24000.0;
        insuranceExpiry = "31/12/2027";
        roadTaxAmount = 8000.0;
        roadTaxExpiry = "31/12/2027";
        pollutionAmount = 500.0;
        pollutionExpiry = "30/06/2027";
        depreciationPercent = 10;
        batteryInstallDate = "01/01/2026";
        vehicleOdoBaseline = 45000.0;
        balanceInHandNow = 5000.0;
        maxExpectedRangeKm = 210.0;
        fuelResetOdoMarker = 45000.0;
        tyreCount = 5;
        tyreUnitPrice = 5500.0;
        tyreReplacementKm = 30000.0;
        dailyNetIncomeGoal = 2000.0;
        expenseFleetList.clear();
        expenseFleetList.add(new CustomExpense("Cab EMI", 14500.0, "Monthly"));
        expenseFleetList.add(new CustomExpense("Mobile & Data", 600.0, "Monthly"));
        expenseFleetList.add(new CustomExpense("Routine Service", 1500.0, "Monthly"));
        speechPlatformsList.clear();
        speechPlatformsList.add("UBER");
        speechPlatformsList.add("RAPIDO");
        speechPlatformsList.add("KERALA SAVARI");
        speechPlatformsList.add("DIRECT");
    }

    private void saveAdvancedProfileToCSV() {
        if (regNumber == null || regNumber.trim().isEmpty()) {
            regNumber = "KL01DEMO01";
        }
        File targetFile = new File(getStorageDirectory(), "garuda_yana_" + regNumber + ".csv");
        StringBuilder csv = new StringBuilder();
        csv.append(getCsvHeaderLine());
        csv.append(regNumber).append(",")
                .append(vehicleName.replace(",", " ")).append(",")
                .append(vehicleType.replace(",", " ")).append(",")
                .append(ownership.replace(",", " ")).append(",")
                .append(fuelCapacity).append(",")
                .append(fuelType.replace(",", " ")).append(",")
                .append(fuelRatePerUnit).append(",")
                .append(exShowroomPrice).append(",")
                .append(vehicleOdoBaseline).append(",")
                .append(maxExpectedRangeKm).append(",")
                .append(balanceInHandNow).append(",")
                .append(insuranceAmount).append(",")
                .append(insuranceExpiry).append(",")
                .append(roadTaxAmount).append(",")
                .append(roadTaxExpiry).append(",")
                .append(pollutionAmount).append(",")
                .append(pollutionExpiry).append(",")
                .append(depreciationPercent).append(",")
                .append(batteryInstallDate).append(",")
                .append(fuelResetOdoMarker).append(",");

        for (String node : speechPlatformsList) csv.append(node).append(";");
        csv.append(speechPlatformsList.isEmpty() ? "EMPTY," : ",");

        for (CustomExpense exp : expenseFleetList) {
            csv.append(exp.name.replace("#", "").replace("|", "").replace(",", " "))
                    .append("#").append(exp.amount)
                    .append("#").append(exp.period).append("|");
        }
        csv.append(expenseFleetList.isEmpty() ? "EMPTY," : ",");

        csv.append(tyreCount).append(",")
                .append(tyreUnitPrice).append(",")
                .append(tyreReplacementKm).append(",")
                .append(dailyNetIncomeGoal).append("\n");

        try (FileOutputStream fos = new FileOutputStream(targetFile, false)) {
            fos.write(csv.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void parseAdvancedVehicleCSV(File file) {
        if (file == null || !file.exists()) return;
        try (Scanner scanner = new Scanner(file)) {
            if (scanner.hasNextLine()) scanner.nextLine();
            if (scanner.hasNextLine()) {
                String[] tokens = scanner.nextLine().split(",");
                if (tokens.length >= 21) {
                    regNumber = tokens[0].trim();
                    vehicleName = tokens[1].trim();
                    vehicleType = tokens[2].trim();
                    ownership = tokens[3].trim();
                    fuelCapacity = parseDouble(tokens[4], fuelCapacity);
                    fuelType = tokens[5].trim();
                    fuelRatePerUnit = parseDouble(tokens[6], fuelRatePerUnit);
                    exShowroomPrice = parseDouble(tokens[7], exShowroomPrice);
                    vehicleOdoBaseline = parseDouble(tokens[8], vehicleOdoBaseline);
                    maxExpectedRangeKm = Math.max(1.0, parseDouble(tokens[9], maxExpectedRangeKm));
                    balanceInHandNow = parseDouble(tokens[10], balanceInHandNow);
                    insuranceAmount = parseDouble(tokens[11], insuranceAmount);
                    insuranceExpiry = tokens[12].trim();
                    roadTaxAmount = parseDouble(tokens[13], roadTaxAmount);
                    roadTaxExpiry = tokens[14].trim();
                    pollutionAmount = parseDouble(tokens[15], pollutionAmount);
                    pollutionExpiry = tokens[16].trim();
                    depreciationPercent = (int) parseDouble(tokens[17], depreciationPercent);
                    batteryInstallDate = tokens[18].trim();
                    fuelResetOdoMarker = parseDouble(tokens[19], fuelResetOdoMarker);

                    speechPlatformsList.clear();
                    String rawApps = tokens[20].trim();
                    if (!rawApps.equals("EMPTY") && !rawApps.isEmpty()) {
                        for (String node : rawApps.split(";")) {
                            if (!node.trim().isEmpty()) speechPlatformsList.add(node.trim());
                        }
                    }

                    expenseFleetList.clear();
                    if (tokens.length >= 22) {
                        String rawExpenses = tokens[21].trim();
                        if (!rawExpenses.equals("EMPTY") && !rawExpenses.isEmpty()) {
                            for (String item : rawExpenses.split("\\|")) {
                                String[] sub = item.split("#");
                                if (sub.length >= 3) {
                                    expenseFleetList.add(new CustomExpense(sub[0], parseDouble(sub[1], 0.0), sub[2]));
                                }
                            }
                        }
                    }
                    if (tokens.length >= 25) {
                        tyreCount = (int) parseDouble(tokens[22], tyreCount);
                        tyreUnitPrice = parseDouble(tokens[23], tyreUnitPrice);
                        tyreReplacementKm = Math.max(1.0, parseDouble(tokens[24], tyreReplacementKm));
                    }
                    if (tokens.length >= 26) {
                        dailyNetIncomeGoal = parseDouble(tokens[25], dailyNetIncomeGoal);
                    }

                    prefs.edit()
                            .putString("selectedVehicleReg", regNumber)
                            .putString("vehicleOdoBaseline", String.format(Locale.US, "%.2f", vehicleOdoBaseline))
                            .putString("vehicleCostAmount", String.format(Locale.US, "%.0f", exShowroomPrice))
                            .putString("monthlyIncomeTarget", String.format(Locale.US, "%.0f", dailyNetIncomeGoal * 26.0))
                            .apply();

                    refreshQuickPlatformSpinner();
                    refreshUi();
                }
            }
        } catch (Exception ignored) { }
    }

    private void showCsvFileManagerDialog() {
        dismissActiveDialogSafely();
        File dir = getStorageDirectory();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".csv"));
        if (files == null || files.length == 0) {
            Toast.makeText(this, "No CSV files found in " + dir.getAbsolutePath(), Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) names[i] = files[i].getName();

        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Garuda CSV Manager (" + dir.getName() + ")")
                .setItems(names, (d, idx) -> showSingleCsvActionDialog(files[idx]))
                .setNegativeButton("Close", (d, w) -> d.dismiss())
                .create();
        activeDialog.show();
    }

    private void showSingleCsvActionDialog(final File targetFile) {
        dismissActiveDialogSafely();
        String[] actions = {
                "Load Vehicle From This CSV",
                "Backup CSV",
                "Rename CSV File",
                "Delete CSV File",
                "Share / Export CSV"
        };
        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(targetFile.getName())
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        parseAdvancedVehicleCSV(targetFile);
                        appendTerminal("LOADED CSV: " + targetFile.getName());
                        Toast.makeText(this, "Loaded profile: " + regNumber, Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        backupCsvFile(targetFile);
                    } else if (which == 2) {
                        renameCsvFilePrompt(targetFile);
                    } else if (which == 3) {
                        deleteCsvFilePrompt(targetFile);
                    } else if (which == 4) {
                        shareSingleCsvFile(targetFile);
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .create();
        activeDialog.show();
    }

    private void backupCsvFile(File sourceFile) {
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            String baseName = sourceFile.getName().replace(".csv", "");
            File backupFile = new File(sourceFile.getParentFile(), baseName + "_BACKUP_" + stamp + ".csv");
            try (FileInputStream in = new FileInputStream(sourceFile);
                 FileOutputStream out = new FileOutputStream(backupFile)) {
                byte[] buf = new byte[4096];
                int len;
                while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
            }
            appendTerminal("BACKUP: " + backupFile.getName());
            Toast.makeText(this, "Backup created: " + backupFile.getName(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Backup failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void renameCsvFilePrompt(File sourceFile) {
        dismissActiveDialogSafely();
        final EditText etNewName = new EditText(this);
        etNewName.setText(sourceFile.getName().replace(".csv", ""));
        etNewName.setTextColor(Color.WHITE);
        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Rename CSV File")
                .setView(etNewName)
                .setPositiveButton("Rename", (d, w) -> {
                    String clean = etNewName.getText().toString().trim().replaceAll("[^A-Za-z0-9_-]", "");
                    if (clean.isEmpty()) return;
                    File destFile = new File(sourceFile.getParentFile(), clean + ".csv");
                    if (sourceFile.renameTo(destFile)) {
                        if (clean.startsWith("garuda_yana_") && !clean.equals("garuda_yana_TEMPLATE")) {
                            regNumber = clean.replace("garuda_yana_", "").toUpperCase(Locale.US);
                            prefs.edit().putString("selectedVehicleReg", regNumber).apply();
                            refreshUi();
                        }
                        Toast.makeText(this, "Renamed to " + destFile.getName(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .create();
        activeDialog.show();
    }

    private void deleteCsvFilePrompt(File targetFile) {
        dismissActiveDialogSafely();
        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Delete File?")
                .setMessage("Permanently delete " + targetFile.getName() + "?")
                .setPositiveButton("Delete", (d, w) -> {
                    if (targetFile.delete()) {
                        Toast.makeText(this, "Deleted " + targetFile.getName(), Toast.LENGTH_SHORT).show();
                        ensureDemoAndTemplateCsvFilesExist();
                        loadSelectedVehicleProfileFromCsv();
                        refreshUi();
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .create();
        activeDialog.show();
    }

    private void confirmAndExecuteFullReset() {
        dismissActiveDialogSafely();
        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Confirm Full Reset")
                .setMessage("Reset shift counters and restore Demo CSV profiles?")
                .setPositiveButton("Reset Everything", (d, w) -> {
                    SharedPreferences.Editor ed = prefs.edit()
                            .putString("accumulatedDistanceKm", "0.0")
                            .putString("dryRunDistanceKm", "0.0")
                            .putString("dailyEarningsSum", "0.0")
                            .putString("dailySpotExpenses", "0.0")
                            .putString("selectedVehicleReg", "KL01DEMO01");
                    for (String p : speechPlatformsList) {
                        ed.putString("platform_total_" + p, "0.0");
                    }
                    ed.apply();
                    lastRemoteKm = 0.0;
                    ensureDemoAndTemplateCsvFilesExist();
                    loadDemoVehicle1Cab();
                    refreshUi();
                })
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .create();
        activeDialog.show();
    }

    private File getStorageDirectory() {
        try {
            if (hasFullFileAccessPermission()) {
                File docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                File appDir = new File(docsDir, "GarudaYaana");
                if (!appDir.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    appDir.mkdirs();
                }
                if (appDir.exists() && appDir.canWrite()) return appDir;
            }
        } catch (Exception ignored) { }
        File extFallback = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (extFallback != null) {
            if (!extFallback.exists()) {
                //noinspection ResultOfMethodCallIgnored
                extFallback.mkdirs();
            }
            if (extFallback.exists() && extFallback.canWrite()) return extFallback;
        }
        return getFilesDir();
    }

    private boolean hasFullFileAccessPermission() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return Environment.isExternalStorageManager();
            }
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            return false;
        }
    }

    private void promptForAllFilesAccessPermission() {
        dismissActiveDialogSafely();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            AlertDialog.Builder b = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                    .setTitle("Allow File Management Permission")
                    .setMessage("To read, write, rename, backup, and delete vehicle CSV files in Documents/GarudaYaana, enable 'Allow access to manage all files' for GarudaYaana.")
                    .setPositiveButton("Open File Settings", (d, w) -> {
                        try {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            intent.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        } catch (Exception e) {
                            try {
                                Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                                startActivity(intent);
                            } catch (Exception ignored) { }
                        }
                    })
                    .setNegativeButton("Close", (d, w) -> d.dismiss());
            activeDialog = b.create();
            activeDialog.show();
        } else {
            Toast.makeText(this, "File storage access is already active.", Toast.LENGTH_SHORT).show();
        }
    }

    private EditText createDialogEditText(Context ctx, String labelText, String text, LinearLayout container) {
        TextView tvLabel = new TextView(ctx);
        tvLabel.setText(labelText);
        tvLabel.setTextColor(Color.WHITE);
        tvLabel.setPadding(8, 12, 8, 2);
        container.addView(tvLabel);

        EditText et = new EditText(ctx);
        et.setText(text);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0xFFCFD8DC);
        container.addView(et);
        return et;
    }

    // =========================================================================================
    // 5. MATHEMATICAL FIXED COST (IDLE STANDING COST) & RUNNING COST CALCULATIONS FROM CSV
    // =========================================================================================
    private double calculateDailyIdleStandingCost() {
        double dailyInsurance = insuranceAmount / 360.0;
        double dailyRoadTax = roadTaxAmount / 360.0;
        double dailyPollution = pollutionAmount / 360.0;
        double dailyDepreciation = (exShowroomPrice * ((double) depreciationPercent / 100.0)) / 360.0;

        double customExpensesSum = 0.0;
        for (CustomExpense entry : expenseFleetList) {
            if (entry.amount <= 0) continue;
            if (entry.period.equalsIgnoreCase("Daily")) {
                customExpensesSum += entry.amount;
            } else if (entry.period.equalsIgnoreCase("Monthly")) {
                customExpensesSum += entry.amount / 30.0;
            } else if (entry.period.equalsIgnoreCase("Yearly")) {
                customExpensesSum += entry.amount / 360.0;
            }
        }

        dailyStandingCost = dailyInsurance + dailyRoadTax + dailyPollution + dailyDepreciation + customExpensesSum;
        return dailyStandingCost;
    }

    private double getPerKmFuelCost() {
        if (maxExpectedRangeKm <= 0) return 0.0;
        return (fuelCapacity * fuelRatePerUnit) / maxExpectedRangeKm;
    }

    private double getPerKmTyreCost() {
        if (tyreReplacementKm <= 0) return 0.0;
        return (tyreCount * tyreUnitPrice) / tyreReplacementKm;
    }

    private double getVariableRunningCostPerKm() {
        return getPerKmFuelCost() + getPerKmTyreCost();
    }

    // =========================================================================================
    // 6. PLATFORM INCOME, DAILY LEDGER CSV & SHARE
    // =========================================================================================
    private void applyPlatformTotalIncomeUpdate() {
        if (etTotalRevenueInput == null) return;
        String raw = etTotalRevenueInput.getText().toString().trim();
        if (raw.isEmpty()) return;
        double platformTotalAmt = Math.max(0.0, parseDouble(raw, 0.0));

        String selectedPlatform = (spnQuickPlatform != null && spnQuickPlatform.getSelectedItem() != null)
                ? spnQuickPlatform.getSelectedItem().toString()
                : "DIRECT";

        prefs.edit()
                .putString("platform_total_" + selectedPlatform, String.format(Locale.US, "%.2f", platformTotalAmt))
                .apply();

        double totalTodayIncome = computeTotalPlatformIncome();
        prefs.edit()
                .putString("dailyEarningsSum", String.format(Locale.US, "%.2f", totalTodayIncome))
                .apply();

        etTotalRevenueInput.setText("");
        appendTerminal(String.format(Locale.US,
                "SET [%s] TOTAL = ₹%.0f | TODAY ALL INCOME = ₹%.0f",
                selectedPlatform, platformTotalAmt, totalTodayIncome));
        refreshUi();
    }

    private double computeTotalPlatformIncome() {
        double sum = 0.0;
        if (speechPlatformsList.isEmpty()) {
            refreshQuickPlatformSpinner();
        }
        for (String p : speechPlatformsList) {
            sum += parseDouble(prefs.getString("platform_total_" + p, "0.0"), 0.0);
        }
        return sum;
    }

    private String formatPlatformBreakdown() {
        double u = parseDouble(prefs.getString("platform_total_UBER", "0.0"), 0.0);
        double r = parseDouble(prefs.getString("platform_total_RAPIDO", "0.0"), 0.0);
        double s = parseDouble(prefs.getString("platform_total_KERALA SAVARI", "0.0"), 0.0);
        double d = parseDouble(prefs.getString("platform_total_DIRECT", "0.0"), 0.0);
        return String.format(Locale.US, "UBER:₹%.0f | RAPIDO:₹%.0f | SAVARI:₹%.0f | DIRECT:₹%.0f",
                u, r, s, d);
    }

    private void saveDailyLedgerCsvAndResetDay() {
        double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
        double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);
        double shiftKm = accKm + dryKm;
        double liveOdo = vehicleOdoBaseline + shiftKm;

        double idleStandingCost = calculateDailyIdleStandingCost();
        double varRunCost = shiftKm * getVariableRunningCostPerKm();
        double spotExp = parseDouble(prefs.getString("dailySpotExpenses", "0.0"), 0.0);
        double earnings = computeTotalPlatformIncome();
        double totalRequired = idleStandingCost + dailyNetIncomeGoal + varRunCost + spotExp;
        double netVsTarget = earnings - totalRequired;

        String dateStr = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
        double u = parseDouble(prefs.getString("platform_total_UBER", "0.0"), 0.0);
        double r = parseDouble(prefs.getString("platform_total_RAPIDO", "0.0"), 0.0);
        double s = parseDouble(prefs.getString("platform_total_KERALA SAVARI", "0.0"), 0.0);
        double d = parseDouble(prefs.getString("platform_total_DIRECT", "0.0"), 0.0);

        File csvOut = getDailyLedgerCsvFile();
        boolean fileExists = csvOut.exists() && csvOut.length() > 0;
        String header = "date_time,vehicle_reg,odo,km,income,idle_fixed_cost,var_run_cost,spot_exp,daily_goal,net_profit_or_deficit,uber,rapido,savari,direct\n";
        String row = String.format(Locale.US,
                "%s,%s,%.1f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f\n",
                dateStr, regNumber, liveOdo, shiftKm, earnings, idleStandingCost, varRunCost, spotExp, dailyNetIncomeGoal, netVsTarget, u, r, s, d);

        try (FileOutputStream fos = new FileOutputStream(csvOut, true)) {
            if (!fileExists) {
                fos.write(header.getBytes(StandardCharsets.UTF_8));
            }
            fos.write(row.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            appendTerminal(String.format(Locale.US, "SAVED LEDGER -> %s | Net: %.2f", csvOut.getName(), netVsTarget));
            Toast.makeText(this, "Saved to " + csvOut.getName(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            appendTerminal("CSV write err: " + e.getMessage());
            Toast.makeText(this, "CSV save error", Toast.LENGTH_SHORT).show();
        }

        vehicleOdoBaseline = liveOdo;
        saveAdvancedProfileToCSV();

        SharedPreferences.Editor ed = prefs.edit()
                .putString("vehicleOdoBaseline", String.format(Locale.US, "%.2f", liveOdo))
                .putString("accumulatedDistanceKm", "0.0")
                .putString("dryRunDistanceKm", "0.0")
                .putString("dailyEarningsSum", "0.0")
                .putString("dailySpotExpenses", "0.0");
        for (String p : speechPlatformsList) {
            ed.putString("platform_total_" + p, "0.0");
        }
        ed.apply();
        lastRemoteKm = 0.0;
        refreshUi();
    }

    private File getDailyLedgerCsvFile() {
        File dir = getStorageDirectory();
        return new File(dir, DAILY_DEFICIT_CSV_NAME);
    }

    private void showShareCsvChooserDialog() {
        File dir = getStorageDirectory();
        File vehicleCsv = new File(dir, "garuda_yana_" + regNumber + ".csv");
        File ledgerCsv = getDailyLedgerCsvFile();

        List<String> labels = new ArrayList<>();
        final List<File> files = new ArrayList<>();
        if (vehicleCsv.exists()) {
            labels.add("Vehicle Config CSV (" + vehicleCsv.getName() + ")");
            files.add(vehicleCsv);
        }
        if (ledgerCsv.exists()) {
            labels.add("Daily Profit/Deficit CSV (" + ledgerCsv.getName() + ")");
            files.add(ledgerCsv);
        }

        if (files.isEmpty()) {
            Toast.makeText(this, "No CSV files found yet", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Share CSV")
                .setItems(labels.toArray(new String[0]), (d, w) -> shareSingleCsvFile(files.get(w)))
                .show();
    }

    private void shareSingleCsvFile(File csvFile) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", csvFile);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/csv");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Share CSV"));
        } catch (Exception e) {
            Toast.makeText(this, "Share failed", Toast.LENGTH_SHORT).show();
        }
    }

    // =========================================================================================
    // 7. LIVE DASHBOARD REFRESH (LARGE SINGLE-LINE DATA + BOTTOM COMPACT BAR + FULL VIEWS)
    // =========================================================================================
    private void refreshUi() {
        if (MODE_SENDER.equals(deviceRole)) {
            return;
        }
        double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
        double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);
        double shiftKm = accKm + dryKm;

        double liveOdo = vehicleOdoBaseline + shiftKm;
        double spotExp = parseDouble(prefs.getString("dailySpotExpenses", "0.0"), 0.0);
        double earnings = computeTotalPlatformIncome();

        double idleStandingCost = calculateDailyIdleStandingCost();
        double varRunCostPerKm = getVariableRunningCostPerKm();
        double todayVariableRunCost = shiftKm * varRunCostPerKm;

        double safeDailyKm = Math.max(1.0, dailyTargetKm);
        double fixedPlusGoalPerKm = (idleStandingCost + dailyNetIncomeGoal) / safeDailyKm;
        double baselineReqPerKm = varRunCostPerKm + fixedPlusGoalPerKm;

        double totalRequiredForProfit = idleStandingCost + dailyNetIncomeGoal + todayVariableRunCost + spotExp;
        double netProfitOrDeficit = earnings - totalRequiredForProfit;
        double currentAvgPerKm = (shiftKm > 0.01) ? (earnings / shiftKm) : 0.0;

        double remainingTargetKm = Math.max(1.0, safeDailyKm - shiftKm);
        double liveReqCostPerKm = (netProfitOrDeficit < 0.0)
                ? ((Math.abs(netProfitOrDeficit) / remainingTargetKm) + varRunCostPerKm)
                : baselineReqPerKm;

        String ipNow = getDeviceIpAddress();

        // Large Single-Line Readouts filling screen width cleanly with large fonts
        if (tvBigSingleLinePrimary != null) {
            tvBigSingleLinePrimary.setText(String.format(Locale.US,
                    "SPD:%.0fkm/h | KM:%.2f | ODO:%.1f",
                    latestSpeedKmh, shiftKm, liveOdo));
        }
        if (tvBigSingleLineSecondary != null) {
            tvBigSingleLineSecondary.setText(String.format(Locale.US,
                    "AVG:₹%.2f/km | REQ:₹%.2f/km | INC:₹%.0f",
                    currentAvgPerKm, liveReqCostPerKm, earnings));
        }

        // Bottom Centered Compact Details Strip (includes SHOW/HIDE button)
        if (tvBottomCompactInfo != null) {
            tvBottomCompactInfo.setText(String.format(Locale.US,
                    "%s | IP:%s | FIX:₹%.0f/d",
                    regNumber, ipNow, idleStandingCost));
        }

        // Profit / Loss Card inside Show/Hide drawer
        if (tvProfitLossStatus != null && tvMeterSummary != null && tvPlatformBreakdown != null) {
            View card = (View) tvProfitLossStatus.getParent();
            if (netProfitOrDeficit < 0.0) {
                if (card != null) card.setBackgroundColor(Color.parseColor("#2A080C"));
                tvProfitLossStatus.setTextColor(Color.parseColor("#FF4D4D"));
                tvProfitLossStatus.setText(String.format(Locale.US,
                        "LOSS / DEFICIT: -₹%.0f", Math.ceil(Math.abs(netProfitOrDeficit))));
                tvMeterSummary.setTextColor(Color.parseColor("#FCA5A5"));
            } else {
                if (card != null) card.setBackgroundColor(Color.parseColor("#062814"));
                tvProfitLossStatus.setTextColor(Color.parseColor("#22C55E"));
                tvProfitLossStatus.setText(String.format(Locale.US,
                        "PROFIT / SURPLUS: +₹%.0f", Math.floor(netProfitOrDeficit)));
                tvMeterSummary.setTextColor(Color.parseColor("#86EFAC"));
            }

            tvMeterSummary.setText(String.format(Locale.US,
                    "INC: ₹%.0f | AVG: ₹%.2f/km | REQ: ₹%.2f/km (Idle:₹%.0f/d)",
                    earnings, currentAvgPerKm, liveReqCostPerKm, idleStandingCost));
            tvPlatformBreakdown.setText(formatPlatformBreakdown());
        }

        // Full Reinstated Views from activity_main.xml
        if (tvVehicleStatus != null) {
            tvVehicleStatus.setText(String.format(Locale.US,
                    "%s [%s] | RX:%s IP:%s | IdleFix:₹%.0f/d",
                    vehicleName, regNumber, receiverGpsSource, ipNow, idleStandingCost));
        }
        if (tvRunningCostPerKm != null) {
            tvRunningCostPerKm.setText(String.format(Locale.US,
                    "RUN(F+T): ₹%.2f/km | REQ: ₹%.2f/km", varRunCostPerKm, liveReqCostPerKm));
        }
        if (tvTodayTotalCost != null) {
            tvTodayTotalCost.setText(String.format(Locale.US,
                    "IDLE+RUN COST: ₹%.2f", idleStandingCost + todayVariableRunCost));
        }
        if (tvKmReadDisplay != null) {
            tvKmReadDisplay.setText(String.format(Locale.US,
                    "KM: %.2f | ODO: %.1f", shiftKm, liveOdo));
        }
        if (tvCurrentAvg != null) {
            tvCurrentAvg.setText(String.format(Locale.US,
                    "Req/km: ₹%.2f", liveReqCostPerKm));
        }

        if (tvOdoMeter != null) tvOdoMeter.setText(String.format(Locale.US, "Odo: %.1f", liveOdo));
        if (tvTotalDist != null) tvTotalDist.setText(String.format(Locale.US, "Km: %.2f", shiftKm));
        if (tvMinReqAvg != null) tvMinReqAvg.setText(String.format(Locale.US, "IdleFix: ₹%.0f/d", idleStandingCost));
        if (tvDryRun != null) tvDryRun.setText(String.format(Locale.US, "Dry: %.1f", dryKm));
        if (tvEarnings != null) tvEarnings.setText(String.format(Locale.US, "Inc: ₹%.0f", earnings));
        if (tvAvgFuelCons != null) tvAvgFuelCons.setText(String.format(Locale.US, "Run(F+T): ₹%.2f/km", varRunCostPerKm));
        if (tvAvailFuel != null) tvAvailFuel.setText(String.format(Locale.US, "Spot Exp: ₹%.0f", spotExp));

        double packCost = etPlatformPassCost != null ? parseDouble(etPlatformPassCost.getText().toString(), 0.0) : 0.0;
        double tripKm = etTripKmCheck != null ? parseDouble(etTripKmCheck.getText().toString(), 0.0) : 0.0;
        double fareVal = etFlashFareCheck != null ? parseDouble(etFlashFareCheck.getText().toString(), 0.0) : 0.0;

        if (tvFlashOfferGuide != null) {
            tvFlashOfferGuide.setText(String.format(Locale.US,
                    "RUN: ₹%.2f/km | BASE REQ: ₹%.2f/km | LIVE REQ: ₹%.2f/km",
                    varRunCostPerKm, baselineReqPerKm, liveReqCostPerKm));
        }

        if (tvFlashFareResult != null) {
            double estTripCost = tripKm * varRunCostPerKm;
            double estNet = fareVal - estTripCost - packCost;
            tvFlashFareResult.setText(String.format(Locale.US,
                    "Trip Run Cost: ₹%.1f | Net (after run & pack): ₹%.1f", estTripCost, estNet));
        }

        if (tvRange1to3 != null) {
            tvRange1to3.setText(String.format(Locale.US, "1-3 km\nReq: ₹%.0f-%.0f",
                    1 * liveReqCostPerKm, 3 * liveReqCostPerKm));
        }
        if (tvRange4to6 != null) {
            tvRange4to6.setText(String.format(Locale.US, "4-6 km\nReq: ₹%.0f-%.0f",
                    4 * liveReqCostPerKm, 6 * liveReqCostPerKm));
        }
        if (tvRange7to10 != null) {
            tvRange7to10.setText(String.format(Locale.US, "7-10 km\nReq: ₹%.0f-%.0f",
                    7 * liveReqCostPerKm, 10 * liveReqCostPerKm));
        }
        if (tvLiveNetProfit != null) {
            tvLiveNetProfit.setText(String.format(Locale.US, "Net vs Goal: ₹%.0f", netProfitOrDeficit));
        }
        if (tvTargetGap != null) {
            tvTargetGap.setText(String.format(Locale.US, "Goal: ₹%.0f + Idle: ₹%.0f", dailyNetIncomeGoal, idleStandingCost));
        }
    }

    // =========================================================================================
    // 8. DUAL-DEVICE ROLE, AUTO-HANDSHAKE, GPS & NETWORKING
    // =========================================================================================
    private void promptRoleSelectionDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Select Device Role");
        builder.setMessage("Run this device as SENDER (Command-Only GPS Stream) or RECEIVER (Full Display & Garuda CSV)?");
        builder.setCancelable(false);

        builder.setPositiveButton("SENDER (GPS)", (dialog, which) -> {
            deviceRole = MODE_SENDER;
            prefs.edit().putString("deviceRole", MODE_SENDER).apply();
            buildSenderCommandOnlyUi();
            activateRoleRuntime();
        });

        builder.setNegativeButton("RECEIVER (Display)", (dialog, which) -> {
            deviceRole = MODE_RECEIVER;
            prefs.edit().putString("deviceRole", MODE_RECEIVER).apply();
            promptReceiverGpsSourceDialog();
        });

        builder.show();
    }

    private void showRoleSwitchDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Switch Role / GPS Source")
                .setMessage("Role: " + deviceRole + "\nIP: " + getDeviceIpAddress() + "\nMAC: " + getDeviceMacAddress())
                .setPositiveButton("Use as SENDER (Cmd Only)", (d, w) -> {
                    deviceRole = MODE_SENDER;
                    prefs.edit().putString("deviceRole", MODE_SENDER).apply();
                    buildSenderCommandOnlyUi();
                    activateRoleRuntime();
                })
                .setNegativeButton("Use as RECEIVER", (d, w) -> {
                    stopSenderUpdatesSafe();
                    deviceRole = MODE_RECEIVER;
                    prefs.edit().putString("deviceRole", MODE_RECEIVER).apply();
                    buildReceiverUiWithShowHideWrapper();
                    promptReceiverGpsSourceDialog();
                })
                .setNeutralButton("Edit TGT IP / Mask", (d, w) -> showTargetAndMaskDialog())
                .show();
    }

    private void showTargetAndMaskDialog() {
        senderTargetIp = prefs.getString("senderTargetIp", senderTargetIp);
        senderTargetPort = prefs.getInt("senderTargetPort", DEFAULT_PORT);
        customSubnetMask = prefs.getString("customSubnetMask", "255.255.255.0");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, p);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Live DHCP IP: " + getDeviceIpAddress() + " | Port: " + DEFAULT_PORT);
        tvInfo.setPadding(0, 0, 0, dp(8));
        box.addView(tvInfo);

        EditText etIp = new EditText(this);
        etIp.setHint("Target IP (e.g. 192.168.43.50)");
        etIp.setText(senderTargetIp);
        box.addView(etIp);

        EditText etMask = new EditText(this);
        etMask.setHint("Subnet Mask (e.g. 255.255.255.0)");
        etMask.setText(customSubnetMask);
        box.addView(etMask);

        EditText etPort = new EditText(this);
        etPort.setHint("Port (8085)");
        etPort.setInputType(InputType.TYPE_CLASS_NUMBER);
        etPort.setText(String.valueOf(senderTargetPort));
        box.addView(etPort);

        new AlertDialog.Builder(this)
                .setTitle("Target IP & Subnet Mask")
                .setView(box)
                .setPositiveButton("Save & Apply", (d, w) -> {
                    String ip = etIp.getText().toString().trim();
                    String mask = etMask.getText().toString().trim();
                    if (isValidIpv4(ip)) {
                        senderTargetIp = ip;
                    }
                    if (isValidIpv4(mask)) {
                        customSubnetMask = mask;
                    }
                    try {
                        senderTargetPort = Integer.parseInt(etPort.getText().toString().trim());
                    } catch (Exception ignored) {
                        senderTargetPort = DEFAULT_PORT;
                    }
                    isHandshakeSynced = false;
                    prefs.edit()
                            .putString("senderTargetIp", senderTargetIp)
                            .putString("customSubnetMask", customSubnetMask)
                            .putInt("senderTargetPort", senderTargetPort)
                            .apply();
                    appendTerminal("UPDATED -> TGT_IP:" + senderTargetIp + " | MASK:" + customSubnetMask + " | PORT:" + senderTargetPort);
                    if (MODE_SENDER.equals(deviceRole)) {
                        activateRoleRuntime();
                    } else {
                        refreshUi();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptReceiverGpsSourceDialog() {
        String[] sources = {"Inbuilt GPS (Device Own GPS)", "External GPS (Sender / Central Machine)"};
        int checked = GPS_SOURCE_EXTERNAL.equals(receiverGpsSource) ? 1 : 0;

        new AlertDialog.Builder(this)
                .setTitle("Receiver GPS Source")
                .setSingleChoiceItems(sources, checked, (dialog, which) -> {
                    receiverGpsSource = (which == 1) ? GPS_SOURCE_EXTERNAL : GPS_SOURCE_INBUILT;
                })
                .setCancelable(false)
                .setPositiveButton("Apply", (dialog, which) -> {
                    prefs.edit().putString("receiverGpsSource", receiverGpsSource).apply();
                    activateRoleRuntime();
                })
                .show();
    }

    private void activateRoleRuntime() {
        stopSenderUpdatesSafe();
        stopReceiverLocalGpsSafe();
        requestLocationPermissions();
        promptIgnoreBatteryOptimizationsIfNeeded();

        if (MODE_SENDER.equals(deviceRole)) {
            String savedIp = prefs.getString("senderTargetIp", senderTargetIp);
            if ("192.168.43.1".equals(savedIp)) {
                savedIp = "192.168.43.50";
                prefs.edit().putString("senderTargetIp", savedIp).apply();
            }
            senderTargetIp = savedIp;
            senderTargetPort = prefs.getInt("senderTargetPort", DEFAULT_PORT);
            customSubnetMask = prefs.getString("customSubnetMask", "255.255.255.0");

            appendTerminal("=== SENDER FOREGROUND SERVICE STARTING ===");
            appendTerminal(buildNetworkDetailsSummary(senderTargetPort));
            appendTerminal("DEVICE IP : " + getDeviceIpAddress());
            appendTerminal("TGT IP    : " + senderTargetIp + ":" + senderTargetPort);
            startOrSyncForegroundService();
        } else {
            appendTerminal("=== RECEIVER FOREGROUND SERVICE [" + regNumber + "] ===");
            appendTerminal(buildNetworkDetailsSummary(DEFAULT_PORT));
            appendTerminal("DEVICE IP : " + getDeviceIpAddress() + ":" + DEFAULT_PORT);
            appendTerminal("GPS MODE  : " + receiverGpsSource);
            startOrSyncForegroundService();
            refreshUi();
        }
    }

    private void startSenderMode() {
        String savedIp = prefs.getString("senderTargetIp", senderTargetIp);
        if ("192.168.43.1".equals(savedIp)) {
            savedIp = "192.168.43.50";
            prefs.edit().putString("senderTargetIp", savedIp).apply();
        }
        senderTargetIp = savedIp;
        senderTargetPort = prefs.getInt("senderTargetPort", DEFAULT_PORT);
        customSubnetMask = prefs.getString("customSubnetMask", "255.255.255.0");
        isHandshakeSynced = false;
        lastAutoScanMs = 0L;

        String localIp = getDeviceIpAddress();
        String localMac = getDeviceMacAddress();

        appendTerminal("=== SENDER AUTO-HANDSHAKE STARTED ===");
        appendTerminal(buildNetworkDetailsSummary(senderTargetPort));
        appendTerminal("DEVICE IP : " + localIp);
        appendTerminal("DEVICE MAC: " + localMac);
        appendTerminal("TGT IP    : " + senderTargetIp + ":" + senderTargetPort);
        appendTerminal("SUBNET    : " + customSubnetMask);
        appendTerminal("GPS STATE : " + senderGpsStatus);

        requestLocationPermissions();
        startLocationUpdatesSafe();

        if (senderLoopRunnable != null) {
            mainHandler.removeCallbacks(senderLoopRunnable);
        }
        senderLoopRunnable = new Runnable() {
            @Override
            public void run() {
                if (!MODE_SENDER.equals(deviceRole)) return;
                postLocationToReceiverAsync(lastSenderLocation, senderSessionKm);
                mainHandler.postDelayed(this, SEND_INTERVAL_MS);
            }
        };
        mainHandler.post(senderLoopRunnable);
    }

    private void startReceiverMode() {
        String localIp = getDeviceIpAddress();
        String localMac = getDeviceMacAddress();

        appendTerminal("=== RECEIVER READY [" + regNumber + "] ===");
        appendTerminal(buildNetworkDetailsSummary(DEFAULT_PORT));
        appendTerminal("DEVICE IP : " + localIp + ":" + DEFAULT_PORT);
        appendTerminal("DEVICE MAC: " + localMac);
        appendTerminal("GPS MODE  : " + receiverGpsSource);

        if (GPS_SOURCE_INBUILT.equals(receiverGpsSource)) {
            receiverGpsStatus = "SEARCHING";
            startReceiverLocalGpsSafe();
        } else {
            receiverGpsStatus = "WAITING EXT";
            stopReceiverLocalGpsSafe();
        }

        if (isReceiverServerRunning) return;
        isReceiverServerRunning = true;

        receiverExecutor.execute(() -> {
            try {
                receiverServerSocket = new ServerSocket();
                receiverServerSocket.setReuseAddress(true);
                receiverServerSocket.bind(new InetSocketAddress(DEFAULT_PORT));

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
                appendTerminal("Server err: " + e.getMessage());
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
                        appendTerminal("AUTO-HANDSHAKE SYNCED -> " + senderTargetIp + ":" + senderTargetPort);
                    }
                    appendTerminal(String.format(Locale.US,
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
                            appendTerminal("AUTO-SYNC FOUND RECEIVER -> " + senderTargetIp + ":" + senderTargetPort);
                            appendTerminal(String.format(Locale.US,
                                    "TX #%d [CONN OK -> %s] GPS:%s | %.5f,%.5f | km:%.3f | spd:%.1f",
                                    seq, senderTargetIp, (hasFix ? "YES" : "NO-FIX"), lat, lon, distKm, spd));
                            return;
                        }
                    }
                }

                isHandshakeSynced = false;
                appendTerminal(String.format(Locale.US,
                        "TX #%d [SCANNING / NO CONN -> %s:%d] GPS:%s | km:%.3f",
                        seq, senderTargetIp, senderTargetPort,
                        (hasFix ? "YES" : "NO-FIX"), distKm));
            } catch (Exception e) {
                appendTerminal("TX err: " + e.getMessage());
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
                appendTerminal(String.format(Locale.US,
                        "RX #%d from %s (IGNORED - INBUILT GPS ACTIVE)", seq, remoteIp));
                return;
            }

            receiverGpsStatus = hasFix ? "EXT LOCKED" : "EXT NO-FIX";
            latestSpeedKmh = (float) Math.max(0.0, spd);

            double deltaKm = (incomingKm >= lastRemoteKm) ? (incomingKm - lastRemoteKm) : incomingKm;
            lastRemoteKm = incomingKm;

            boolean isAppStarted = "true".equalsIgnoreCase(prefs.getString("isAppStarted", "true"));
            boolean isTripStarted = "true".equalsIgnoreCase(prefs.getString("isTripStarted", "false"));

            double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
            double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);

            if (isAppStarted && deltaKm > 0) {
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

            String reportedSenderIp = obj.optString("sender_ip", remoteIp);
            appendTerminal(String.format(Locale.US,
                    "RX #%d [SRC_IP:%s / REMOTE:%s :%d] GPS:%s | %.5f,%.5f | km:%.3f | spd:%.1f",
                    seq, reportedSenderIp, remoteIp, DEFAULT_PORT, (hasFix ? "YES" : "NO-FIX"), lat, lon, incomingKm, spd));

            mainHandler.post(() -> {
                if (tvGpsNavStatus != null) {
                    tvGpsNavStatus.setText("RX: " + receiverGpsStatus + " (" + remoteIp + ")");
                }
                refreshUi();
            });
        } catch (Exception ignored) { }
    }

    private String prefixLengthToSubnetMask(int prefixLen) {
        if (prefixLen < 0 || prefixLen > 32) return "255.255.255.0";
        long mask = (prefixLen == 0) ? 0L : ((-1L) << (32 - prefixLen)) & 0xFFFFFFFFL;
        return String.format(Locale.US, "%d.%d.%d.%d",
                (mask >> 24) & 0xFF, (mask >> 16) & 0xFF, (mask >> 8) & 0xFF, mask & 0xFF);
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

    private String guessGatewayIp(String localIp, int prefixLen) {
        long ipLong = ipv4ToLong(localIp);
        if (ipLong < 0) return "192.168.43.1";
        long mask = (prefixLen <= 0 || prefixLen >= 32) ? 0xFFFFFF00L : ((-1L) << (32 - prefixLen)) & 0xFFFFFFFFL;
        long netStart = ipLong & mask;
        long gw = netStart + 1L;
        if (gw == ipLong) {
            gw = netStart + 254L;
        }
        return longToIpv4(gw);
    }

    private String buildNetworkDetailsSummary(int port) {
        String ip = "0.0.0.0";
        String ifaceName = "none";
        int prefixLen = 24;
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                if (!intf.isUp() || intf.isLoopback()) continue;
                for (java.net.InterfaceAddress ia : intf.getInterfaceAddresses()) {
                    InetAddress addr = ia.getAddress();
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                        ip = addr.getHostAddress();
                        ifaceName = intf.getName();
                        prefixLen = ia.getNetworkPrefixLength();
                        if (prefixLen <= 0 || prefixLen > 32) prefixLen = 24;
                        break;
                    }
                }
                if (!"0.0.0.0".equals(ip)) break;
            }
        } catch (Exception ignored) { }

        String maskStr = prefixLengthToSubnetMask(prefixLen);
        String gwStr = guessGatewayIp(ip, prefixLen);
        long ipLong = ipv4ToLong(ip);
        String rangeStr = "192.168.43.1 - 192.168.43.254";
        if (ipLong >= 0) {
            long maskLong = (prefixLen <= 0 || prefixLen >= 32) ? 0xFFFFFF00L : ((-1L) << (32 - prefixLen)) & 0xFFFFFFFFL;
            long netStart = ipLong & maskLong;
            long netEnd = netStart | (~maskLong & 0xFFFFFFFFL);
            long firstHost = (prefixLen < 31) ? (netStart + 1L) : netStart;
            long lastHost = (prefixLen < 31) ? (netEnd - 1L) : netEnd;
            rangeStr = longToIpv4(firstHost) + " - " + longToIpv4(lastHost);
        }

        return "IFACE:" + ifaceName
                + " | IP:" + ip
                + " | PORT:" + port
                + " | GW:" + gwStr
                + " | MASK:" + maskStr + " (/" + prefixLen + ")"
                + " | RANGE:" + rangeStr;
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

    private String getDeviceMacAddress() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                if (intf.isLoopback()) continue;
                byte[] mac = intf.getHardwareAddress();
                if (mac != null && mac.length > 0) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < mac.length; i++) {
                        sb.append(String.format(Locale.US, "%02X%s", mac[i], (i < mac.length - 1) ? ":" : ""));
                    }
                    String macStr = sb.toString();
                    if (!"02:00:00:00:00:00".equals(macStr)) {
                        return macStr + " (" + intf.getName() + ")";
                    }
                }
            }
        } catch (Exception ignored) { }
        return "02:00:00:00:00:00 (Android Masked)";
    }

    private void requestLocationPermissions() {
        List<String> needed = new ArrayList<>();
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_LOCATION_PERM);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_LOCATION_PERM + 1);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION_PERM) {
            startOrSyncForegroundService();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this,
                            new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_LOCATION_PERM + 1);
                }
            }
        } else if (requestCode == REQ_LOCATION_PERM + 1) {
            startOrSyncForegroundService();
        }
    }

    @SuppressLint("MissingPermission")
    private void startLocationUpdatesSafe() {
        if (locationManager == null) return;
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1.0f, senderLocationListener);
        } catch (Exception ignored) { }
    }

    @SuppressLint("MissingPermission")
    private void startReceiverLocalGpsSafe() {
        if (locationManager == null) return;
        requestLocationPermissions();
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1.0f, receiverLocalLocationListener);
        } catch (Exception ignored) { }
    }

    private void stopReceiverLocalGpsSafe() {
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(receiverLocalLocationListener);
            } catch (Exception ignored) { }
        }
    }

    private void stopSenderUpdatesSafe() {
        if (senderLoopRunnable != null) {
            mainHandler.removeCallbacks(senderLoopRunnable);
        }
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(senderLocationListener);
            } catch (Exception ignored) { }
        }
    }

    private interface DoubleCallback {
        void onValue(double val);
    }

    private void showSingleValueInputDialog(String title, String defaultText, DoubleCallback cb) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(defaultText);

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("OK", (d, w) -> cb.onValue(parseDouble(input.getText().toString(), 0.0)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void appendTerminal(String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        appendRawTerminalLine(ts + " " + msg + "\n");
    }

    private void appendRawTerminalLine(final String line) {
        mainHandler.post(() -> {
            if (MODE_SENDER.equals(deviceRole) && tvSenderCommandOutput != null) {
                if (tvSenderCommandOutput.getText().length() > 12000) {
                    tvSenderCommandOutput.setText("");
                }
                tvSenderCommandOutput.append(line);
                if (svSenderCommand != null) {
                    svSenderCommand.post(() -> svSenderCommand.fullScroll(View.FOCUS_DOWN));
                }
            } else {
                if (tvAlwaysLiveCommandWindow != null) {
                    if (tvAlwaysLiveCommandWindow.getText().length() > 12000) {
                        tvAlwaysLiveCommandWindow.setText("");
                    }
                    tvAlwaysLiveCommandWindow.append(line);
                    if (svAlwaysLiveCommand != null) {
                        svAlwaysLiveCommand.post(() -> svAlwaysLiveCommand.fullScroll(View.FOCUS_DOWN));
                    }
                }
                if (tvTerminalLog != null) {
                    if (tvTerminalLog.getText().length() > 12000) {
                        tvTerminalLog.setText("");
                    }
                    tvTerminalLog.append(line);
                    if (svTerminal != null) {
                        svTerminal.post(() -> svTerminal.fullScroll(View.FOCUS_DOWN));
                    }
                }
            }
        });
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
    protected void onDestroy() {
        unregisterServiceReceiversSafe();
        dismissActiveDialogSafely();
        stopSenderUpdatesSafe();
        stopReceiverLocalGpsSafe();
        isReceiverServerRunning = false;
        try {
            if (receiverServerSocket != null) receiverServerSocket.close();
        } catch (Exception ignored) { }
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception ignored) { }
        }
        senderExecutor.shutdownNow();
        receiverExecutor.shutdownNow();
        super.onDestroy();
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }
}
