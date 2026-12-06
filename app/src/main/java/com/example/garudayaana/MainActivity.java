package com.example.garudayaana;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.text.InputType;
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
import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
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

    private static final String READONLY_CSV_NAME = "garudayana_vehicle_cost.csv";
    private static final String DAILY_DEFICIT_CSV_NAME = "garudayana_daily_ledger.csv";

    private static final String[] PLATFORMS = {"Uber", "Rapido", "Kerala Savari", "Direct"};

    private SharedPreferences prefs;
    private String deviceRole = MODE_UNSET;
    private PowerManager.WakeLock wakeLock;

    // Compact Always-Visible Header Bar (IP, Live Odometer, Live KM, Required Cost/KM + SHOW/HIDE)
    private TextView tvCompactMainBar;
    private Button btnToggleShowHide;
    private LinearLayout llCollapsibleFullMenu;
    private boolean isFullMenuVisible = false;

    // Profit / Loss Status Card (Moved inside Show/Hide drawer)
    private TextView tvProfitLossStatus;
    private TextView tvMeterSummary;
    private TextView tvPlatformBreakdown;

    // Legacy / Full Working Views from activity_main.xml + Reinstate All Controls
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

    private LocationManager locationManager;
    private Location lastSenderLocation;
    private double senderSessionKm = 0.0;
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
    private double readOnlyCsvCostPerKm = 6.50;

    private final LocationListener receiverLocalLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            if (!MODE_RECEIVER.equals(deviceRole) || !GPS_SOURCE_INBUILT.equals(receiverGpsSource)) {
                return;
            }
            float acc = location.hasAccuracy() ? location.getAccuracy() : 999f;
            receiverGpsStatus = String.format(Locale.US, "LOCKED (±%.0fm)", acc);

            if (lastLocalReceiverLocation != null && acc <= 50f) {
                float deltaMeters = lastLocalReceiverLocation.distanceTo(location);
                if (deltaMeters >= 2.0f) {
                    double deltaKm = deltaMeters / 1000.0;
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
            appendTerminal(String.format(Locale.US, "INBUILT GPS: %.5f,%.5f | acc %.0fm",
                    location.getLatitude(), location.getLongitude(), acc));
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

            if (lastSenderLocation != null && acc <= 50f) {
                float deltaMeters = lastSenderLocation.distanceTo(location);
                if (deltaMeters >= 2.0f) {
                    senderSessionKm += (deltaMeters / 1000.0);
                }
            }
            lastSenderLocation = location;
            appendTerminal(String.format(Locale.US, "GPS LOCK: %.5f,%.5f | acc %.0fm | dist %.3fkm",
                    location.getLatitude(), location.getLongitude(), acc, senderSessionKm));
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        acquireWakeLockSafe();

        deviceRole = prefs.getString("deviceRole", MODE_UNSET);
        receiverGpsSource = prefs.getString("receiverGpsSource", GPS_SOURCE_INBUILT);

        if (MODE_SENDER.equals(deviceRole)) {
            buildSenderCommandOnlyUi();
            activateRoleRuntime();
        } else if (MODE_RECEIVER.equals(deviceRole)) {
            buildReceiverUiWithShowHideWrapper();
            loadReadOnlyCsvCost();
            activateRoleRuntime();
        } else {
            buildReceiverUiWithShowHideWrapper();
            loadReadOnlyCsvCost();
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

    /**
     * Builds the compact always-visible header bar (IP, Odometer, Live KM, Required Cost/KM + SHOW/HIDE button)
     * and wraps the ENTIRE working menu (all XML views + Profit/Loss card + Ledger/Network tools) inside
     * a collapsible container controlled by SHOW / HIDE.
     */
    private void buildReceiverUiWithShowHideWrapper() {
        LinearLayout outerRoot = new LinearLayout(this);
        outerRoot.setOrientation(LinearLayout.VERTICAL);
        outerRoot.setBackgroundColor(Color.parseColor("#070A0F"));

        // 1. Always-visible Compact Strip: IP | ODO | KM | REQ COST/KM + SHOW/HIDE Button
        LinearLayout compactStrip = new LinearLayout(this);
        compactStrip.setOrientation(LinearLayout.HORIZONTAL);
        compactStrip.setGravity(Gravity.CENTER_VERTICAL);
        compactStrip.setBackgroundColor(Color.parseColor("#0F172A"));
        compactStrip.setPadding(dp(10), dp(8), dp(10), dp(8));

        tvCompactMainBar = new TextView(this);
        tvCompactMainBar.setTextColor(Color.parseColor("#38BDF8"));
        tvCompactMainBar.setTextSize(12f);
        tvCompactMainBar.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        compactStrip.addView(tvCompactMainBar, infoLp);

        btnToggleShowHide = new Button(this);
        btnToggleShowHide.setText(isFullMenuVisible ? "HIDE" : "SHOW");
        btnToggleShowHide.setTextSize(12f);
        btnToggleShowHide.setBackgroundColor(Color.parseColor("#0284C7"));
        btnToggleShowHide.setTextColor(Color.WHITE);
        btnToggleShowHide.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        btnToggleShowHide.setOnClickListener(v -> {
            isFullMenuVisible = !isFullMenuVisible;
            if (llCollapsibleFullMenu != null) {
                llCollapsibleFullMenu.setVisibility(isFullMenuVisible ? View.VISIBLE : View.GONE);
            }
            btnToggleShowHide.setText(isFullMenuVisible ? "HIDE" : "SHOW");
            refreshUi();
        });
        compactStrip.addView(btnToggleShowHide);

        outerRoot.addView(compactStrip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        cardLp.setMargins(dp(8), dp(6), dp(8), dp(4));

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
        tvPlatformBreakdown.setText("Uber: ₹0 | Rapido: ₹0 | Savari: ₹0 | Direct: ₹0");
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
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        outerRoot.addView(llCollapsibleFullMenu, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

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

    private void promptRoleSelectionDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Select Device Role");
        builder.setMessage("Run this device as SENDER (Command-Only GPS Stream) or RECEIVER (Full Display & File/CSV)?");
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
        etIp.setHint("Target IP (e.g. 10.248.214.1)");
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
        if (MODE_SENDER.equals(deviceRole)) {
            stopReceiverLocalGpsSafe();
            startSenderMode();
        } else {
            stopSenderUpdatesSafe();
            startReceiverMode();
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
        appendTerminal("DHCP IP   : " + localIp);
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

        appendTerminal("=== RECEIVER READY ===");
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

    private void loadReadOnlyCsvCost() {
        File[] files = new File[]{
                new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), READONLY_CSV_NAME),
                new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), READONLY_CSV_NAME),
                new File(getExternalFilesDir(null), READONLY_CSV_NAME)
        };

        for (File f : files) {
            if (f != null && f.exists() && f.canRead()) {
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    String line;
                    String lastDataRow = null;
                    while ((line = br.readLine()) != null) {
                        String t = line.trim();
                        if (!t.isEmpty() && !t.toLowerCase(Locale.US).startsWith("date")
                                && !t.toLowerCase(Locale.US).startsWith("timestamp")) {
                            lastDataRow = t;
                        }
                    }
                    if (lastDataRow != null) {
                        String[] cols = lastDataRow.split(",");
                        for (int i = cols.length - 1; i >= 0; i--) {
                            String cleaned = cols[i].replaceAll("[^0-9.]", "").trim();
                            if (!cleaned.isEmpty()) {
                                double val = parseDouble(cleaned, -1.0);
                                if (val > 0.5 && val < 250.0) {
                                    readOnlyCsvCostPerKm = val;
                                    appendTerminal("CSV read-only cost: ₹" + val + "/km");
                                    return;
                                }
                            }
                        }
                    }
                } catch (Exception ignored) { }
            }
        }
    }

    private void setupReceiverSpinnersAndButtons() {
        if (spnQuickPlatform != null) {
            ArrayAdapter<String> pAdapter = new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_item, PLATFORMS);
            pAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spnQuickPlatform.setAdapter(pAdapter);
        }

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
            btnExpense.setOnClickListener(v -> showSingleValueInputDialog("Add Today Expense (₹)",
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
                        double curDirect = parseDouble(prefs.getString("platform_total_Direct", "0.0"), 0.0);
                        prefs.edit().putString("platform_total_Direct",
                                String.format(Locale.US, "%.2f", curDirect + val)).apply();
                        double totalInc = computeTotalPlatformIncome();
                        prefs.edit().putString("dailyEarningsSum",
                                String.format(Locale.US, "%.2f", totalInc)).apply();
                        refreshUi();
                    }));
        }

        if (btnVehicleConfig != null) {
            btnVehicleConfig.setOnClickListener(v -> showVehicleConfigDialog());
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
            btnExitApp.setOnClickListener(v -> finishAffinity());
        }
    }

    private void applyPlatformTotalIncomeUpdate() {
        if (etTotalRevenueInput == null) return;
        String raw = etTotalRevenueInput.getText().toString().trim();
        if (raw.isEmpty()) return;
        double platformTotalAmt = Math.max(0.0, parseDouble(raw, 0.0));

        String selectedPlatform = (spnQuickPlatform != null && spnQuickPlatform.getSelectedItem() != null)
                ? spnQuickPlatform.getSelectedItem().toString()
                : "Direct";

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
        for (String p : PLATFORMS) {
            sum += parseDouble(prefs.getString("platform_total_" + p, "0.0"), 0.0);
        }
        return sum;
    }

    private String formatPlatformBreakdown() {
        double u = parseDouble(prefs.getString("platform_total_Uber", "0.0"), 0.0);
        double r = parseDouble(prefs.getString("platform_total_Rapido", "0.0"), 0.0);
        double s = parseDouble(prefs.getString("platform_total_Kerala Savari", "0.0"), 0.0);
        double d = parseDouble(prefs.getString("platform_total_Direct", "0.0"), 0.0);
        return String.format(Locale.US, "Uber:₹%.0f | Rapido:₹%.0f | Savari:₹%.0f | Direct:₹%.0f",
                u, r, s, d);
    }

    private void saveDailyLedgerCsvAndResetDay() {
        double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
        double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);
        double shiftKm = accKm + dryKm;
        double odoBase = parseDouble(prefs.getString("vehicleOdoBaseline", "45000.0"), 45000.0);
        double liveOdo = odoBase + shiftKm;

        double monthlyTarget = parseDouble(prefs.getString("monthlyIncomeTarget", "45000"), 45000.0);
        double spotExp = parseDouble(prefs.getString("dailySpotExpenses", "0.0"), 0.0);
        double earnings = computeTotalPlatformIncome();
        double dailyGoal = monthlyTarget / 26.0;
        double runningCost = shiftKm * readOnlyCsvCostPerKm;
        double totalRequired = dailyGoal + runningCost + spotExp;
        double netVsTarget = earnings - totalRequired;

        String dateStr = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
        double u = parseDouble(prefs.getString("platform_total_Uber", "0.0"), 0.0);
        double r = parseDouble(prefs.getString("platform_total_Rapido", "0.0"), 0.0);
        double s = parseDouble(prefs.getString("platform_total_Kerala Savari", "0.0"), 0.0);
        double d = parseDouble(prefs.getString("platform_total_Direct", "0.0"), 0.0);

        File csvOut = getDailyLedgerCsvFile();
        boolean fileExists = csvOut.exists() && csvOut.length() > 0;
        String header = "date_time,odo,km,income,run_cost,spot_exp,daily_goal,net_profit_or_deficit,uber,rapido,savari,direct\n";
        String row = String.format(Locale.US,
                "%s,%.1f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f\n",
                dateStr, liveOdo, shiftKm, earnings, runningCost, spotExp, dailyGoal, netVsTarget, u, r, s, d);

        try (FileOutputStream fos = new FileOutputStream(csvOut, true)) {
            if (!fileExists) {
                fos.write(header.getBytes(StandardCharsets.UTF_8));
            }
            fos.write(row.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            appendTerminal(String.format(Locale.US, "SAVED CSV -> %s | Net: %.2f", csvOut.getName(), netVsTarget));
            Toast.makeText(this, "Saved to " + csvOut.getName(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            appendTerminal("CSV write err: " + e.getMessage());
            Toast.makeText(this, "CSV save error", Toast.LENGTH_SHORT).show();
        }

        SharedPreferences.Editor ed = prefs.edit()
                .putString("vehicleOdoBaseline", String.format(Locale.US, "%.2f", liveOdo))
                .putString("accumulatedDistanceKm", "0.0")
                .putString("dryRunDistanceKm", "0.0")
                .putString("dailyEarningsSum", "0.0")
                .putString("dailySpotExpenses", "0.0");
        for (String p : PLATFORMS) {
            ed.putString("platform_total_" + p, "0.0");
        }
        ed.apply();
        lastRemoteKm = 0.0;
        refreshUi();
    }

    private File getDailyLedgerCsvFile() {
        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (dl != null && (dl.exists() || dl.mkdirs())) {
            return new File(dl, DAILY_DEFICIT_CSV_NAME);
        }
        return new File(getExternalFilesDir(null), DAILY_DEFICIT_CSV_NAME);
    }

    private void showShareCsvChooserDialog() {
        File ledger = getDailyLedgerCsvFile();
        File costCsv = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                READONLY_CSV_NAME);
        if (!costCsv.exists()) {
            costCsv = new File(getExternalFilesDir(null), READONLY_CSV_NAME);
        }

        List<String> labels = new ArrayList<>();
        final List<File> files = new ArrayList<>();
        if (ledger.exists()) {
            labels.add("Daily Profit/Deficit CSV (" + ledger.getName() + ")");
            files.add(ledger);
        }
        if (costCsv.exists()) {
            labels.add("Vehicle Cost CSV (" + costCsv.getName() + ")");
            files.add(costCsv);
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
                    loadReadOnlyCsvCost();
                    promptReceiverGpsSourceDialog();
                })
                .setNeutralButton("Edit TGT IP / Mask", (d, w) -> showTargetAndMaskDialog())
                .show();
    }

    private void showVehicleConfigDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, p);

        EditText etOdo = new EditText(this);
        etOdo.setHint("Odometer Baseline (km)");
        etOdo.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etOdo.setText(prefs.getString("vehicleOdoBaseline", "45000.0"));
        box.addView(etOdo);

        EditText etVehCost = new EditText(this);
        etVehCost.setHint("Vehicle Cost (₹)");
        etVehCost.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etVehCost.setText(prefs.getString("vehicleCostAmount", "850000"));
        box.addView(etVehCost);

        EditText etMonthlyTarget = new EditText(this);
        etMonthlyTarget.setHint("Monthly Income Target (₹)");
        etMonthlyTarget.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etMonthlyTarget.setText(prefs.getString("monthlyIncomeTarget", "45000"));
        box.addView(etMonthlyTarget);

        EditText etDailyKmTarget = new EditText(this);
        etDailyKmTarget.setHint("Daily Target KM (e.g. 120)");
        etDailyKmTarget.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etDailyKmTarget.setText(prefs.getString("dailyTargetKm", "120"));
        box.addView(etDailyKmTarget);

        new AlertDialog.Builder(this)
                .setTitle("Vehicle & Income Target")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.edit()
                            .putString("vehicleOdoBaseline", etOdo.getText().toString().trim())
                            .putString("vehicleCostAmount", etVehCost.getText().toString().trim())
                            .putString("monthlyIncomeTarget", etMonthlyTarget.getText().toString().trim())
                            .putString("dailyTargetKm", etDailyKmTarget.getText().toString().trim())
                            .apply();
                    refreshUi();
                })
                .setNegativeButton("Cancel", null)
                .show();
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

    private void refreshUi() {
        if (MODE_SENDER.equals(deviceRole)) {
            return;
        }
        double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
        double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);
        double shiftKm = accKm + dryKm;

        double odoBase = parseDouble(prefs.getString("vehicleOdoBaseline", "45000.0"), 45000.0);
        double liveOdo = odoBase + shiftKm;

        double vehicleCost = parseDouble(prefs.getString("vehicleCostAmount", "850000"), 850000.0);
        double monthlyTarget = parseDouble(prefs.getString("monthlyIncomeTarget", "45000"), 45000.0);
        double dailyTargetKm = Math.max(1.0, parseDouble(prefs.getString("dailyTargetKm", "120"), 120.0));
        double spotExp = parseDouble(prefs.getString("dailySpotExpenses", "0.0"), 0.0);
        double earnings = computeTotalPlatformIncome();

        double dailyIncomeGoal = monthlyTarget / 26.0;
        double incomePerKm = dailyIncomeGoal / dailyTargetKm;
        double rateWithIncome = readOnlyCsvCostPerKm + incomePerKm;
        double todayCumulativeCost = shiftKm * readOnlyCsvCostPerKm;

        // Live required cost/km to achieve daily profit target:
        // Total required = Daily Goal + Spot Expenses + (Daily Target KM * Vehicle Running Cost/km)
        // Required per-km rate based on target KM (or live progress)
        double totalRequiredForProfit = dailyIncomeGoal + todayCumulativeCost + spotExp;
        double netProfitOrDeficit = earnings - totalRequiredForProfit;
        double currentAvgPerKm = (shiftKm > 0.01) ? (earnings / shiftKm) : 0.0;

        // Dynamic required cost/km based on daily target:
        // If remaining target KM > 0, shows exact ₹/km needed to hit profit target; otherwise shows overall required ₹/km
        double remainingTargetKm = Math.max(1.0, dailyTargetKm - shiftKm);
        double liveReqCostPerKm = (netProfitOrDeficit < 0.0)
                ? ((Math.abs(netProfitOrDeficit) / remainingTargetKm) + readOnlyCsvCostPerKm)
                : rateWithIncome;

        String ipNow = getDeviceIpAddress();

        // 1. Update Always-Visible Compact Strip (IP | ODO | LIVE KM | LIVE REQ COST/KM)
        if (tvCompactMainBar != null) {
            tvCompactMainBar.setText(String.format(Locale.US,
                    "IP:%s | ODO:%.1f | KM:%.2f | REQ:₹%.2f/km",
                    ipNow, liveOdo, shiftKm, liveReqCostPerKm));
        }

        // 2. Update Profit/Loss Card inside Show/Hide drawer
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
                    "INC: ₹%.0f | AVG: ₹%.2f/km | TARGET REQ: ₹%.2f/km",
                    earnings, currentAvgPerKm, liveReqCostPerKm));
            tvPlatformBreakdown.setText(formatPlatformBreakdown());
        }

        // 3. Update All Reinstated Original Views from activity_main.xml
        if (tvVehicleStatus != null) {
            tvVehicleStatus.setText("RX [" + receiverGpsSource + "] IP:" + ipNow + " | VEH:₹" + String.format(Locale.US, "%.0f", vehicleCost));
        }
        if (tvRunningCostPerKm != null) {
            tvRunningCostPerKm.setText(String.format(Locale.US,
                    "BASE: ₹%.2f/km | REQ: ₹%.2f/km", readOnlyCsvCostPerKm, liveReqCostPerKm));
        }
        if (tvTodayTotalCost != null) {
            tvTodayTotalCost.setText(String.format(Locale.US,
                    "TODAY COST: ₹%.2f", todayCumulativeCost));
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
        if (tvMinReqAvg != null) tvMinReqAvg.setText(String.format(Locale.US, "Run Cost: ₹%.2f", todayCumulativeCost));
        if (tvDryRun != null) tvDryRun.setText(String.format(Locale.US, "Dry: %.1f", dryKm));
        if (tvEarnings != null) tvEarnings.setText(String.format(Locale.US, "Inc: ₹%.0f", earnings));
        if (tvAvgFuelCons != null) tvAvgFuelCons.setText(String.format(Locale.US, "CSV Cost: ₹%.2f/km", readOnlyCsvCostPerKm));
        if (tvAvailFuel != null) tvAvailFuel.setText(String.format(Locale.US, "Spot Exp: ₹%.0f", spotExp));

        double packCost = etPlatformPassCost != null ? parseDouble(etPlatformPassCost.getText().toString(), 0.0) : 0.0;
        double tripKm = etTripKmCheck != null ? parseDouble(etTripKmCheck.getText().toString(), 0.0) : 0.0;
        double fareVal = etFlashFareCheck != null ? parseDouble(etFlashFareCheck.getText().toString(), 0.0) : 0.0;

        if (tvFlashOfferGuide != null) {
            tvFlashOfferGuide.setText(String.format(Locale.US,
                    "BASE: ₹%.2f/km | LIVE REQ: ₹%.2f/km | TODAY COST: ₹%.2f",
                    readOnlyCsvCostPerKm, liveReqCostPerKm, todayCumulativeCost));
        }

        if (tvFlashFareResult != null) {
            double estTripCost = tripKm * readOnlyCsvCostPerKm;
            double estNet = fareVal - estTripCost - packCost;
            tvFlashFareResult.setText(String.format(Locale.US,
                    "Trip Cost: ₹%.1f | Net (after cost & pack): ₹%.1f", estTripCost, estNet));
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
            tvTargetGap.setText(String.format(Locale.US, "Target Goal: ₹%.0f / %.0f km", dailyIncomeGoal, dailyTargetKm));
        }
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
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_LOCATION_PERM);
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

    private void appendTerminal(String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        final String line = ts + " " + msg + "\n";
        mainHandler.post(() -> {
            if (MODE_SENDER.equals(deviceRole) && tvSenderCommandOutput != null) {
                if (tvSenderCommandOutput.getText().length() > 12000) {
                    tvSenderCommandOutput.setText("");
                }
                tvSenderCommandOutput.append(line);
                if (svSenderCommand != null) {
                    svSenderCommand.post(() -> svSenderCommand.fullScroll(View.FOCUS_DOWN));
                }
            } else if (tvTerminalLog != null) {
                if (tvTerminalLog.getText().length() > 12000) {
                    tvTerminalLog.setText("");
                }
                tvTerminalLog.append(line);
                if (svTerminal != null) {
                    svTerminal.post(() -> svTerminal.fullScroll(View.FOCUS_DOWN));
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
