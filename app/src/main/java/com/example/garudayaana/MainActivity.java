package com.example.garudayaana;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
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

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {

    private static final int PERMISSION_MASTER_CODE = 105;
    private static final String PREFS_NAME = "GarudaYaanaFleetPrefsV4";
    private static final String TEMPLATE_FILE_NAME = "garuda_yana_TEMPLATE.csv";

    // Unified App Modes: CLIENT (A71 Head Unit), GPS_SENDER (Pixel 8 Pro), STANDALONE (Inbuilt GPS)
    public static final String MODE_CLIENT = "CLIENT";
    public static final String MODE_GPS_SENDER = "GPS_SENDER";
    public static final String MODE_STANDALONE = "STANDALONE";

    // Standard SPP UUID for Bluetooth RFCOMM GPS Bridge
    private static final String BT_SERVICE_NAME = "GarudaYaanaGPSBridge";
    private static final UUID BT_SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private TextView tvRunningCostPerKm, tvTodayTotalCost, tvKmReadDisplay, tvGpsNavStatus;
    private TextView tvVehicleStatus, tvLiveNetProfit, tvTargetGap, tvMinReqAvg, tvCurrentAvg;
    private TextView tvOdoMeter, tvTotalDist, tvWaitTime, tvDryRun;
    private TextView tvAvgFuelCons, tvAvailFuel, tvEarnings, tvTerminalLog;
    private TextView tvPlatformFeasibility, tvFlashOfferGuide, tvFlashFareResult, tvRange1to3, tvRange4to6, tvRange7to10;

    private EditText etTotalRevenueInput, etFlashFareCheck, etTripKmCheck, etPlatformPassCost;
    private Spinner spnQuickPlatform, spnPassDuration;
    private Button btnAppToggle, btnTripToggle, btnUpdateRevenue, btnCalcPlatformTrip;
    private ScrollView svTerminal;

    private LocationManager locationManager;
    private LocationListener locationListener;
    private Location previousLocation = null;
    private Location lastIdleRecordedLocation = null;
    private SharedPreferences shiftPrefs;
    private AlertDialog activeDialog = null;

    // Mode & Bluetooth Engine State
    private String currentAppMode = "";
    private BluetoothAdapter bluetoothAdapter;
    private volatile boolean isBtRunning = false;
    private BluetoothServerSocket btServerSocket = null;
    private BluetoothSocket btActiveSocket = null;
    private OutputStream btSenderOutputStream = null;
    private Thread btWorkerThread = null;
    private String lastConnectedBtAddress = "";
    private String lastConnectedBtName = "";
    private boolean isDiscoveryReceiverRegistered = false;

    private final ArrayList<BluetoothDevice> discoveredBtDevices = new ArrayList<>();
    private final ArrayList<String> discoveredBtLabels = new ArrayList<>();
    private ArrayAdapter<String> btScanListAdapter = null;

    private boolean isAppStarted = false;
    private boolean isTripStarted = false;

    private double accumulatedDistanceKm = 0.0;
    private double dryRunDistanceKm = 0.0;
    private double dailyEarningsSum = 0.0;
    private double dailySpotExpenses = 0.0;

    private double dailyNetIncomeGoal = 2000.0;
    private double shiftStartFuelValueRs = 0.0;
    private double currentFuelPercent = 100.0;
    private double minOperatingExpenditure = 0.0;
    private double dailyStandingCost = 0.0;

    private long tripStopTimestamp = 0;
    private long totalWaitingTimeMs = 0;
    private long lastMoveTimestamp = 0;

    private String regNumber = "";
    private String vehicleName = "";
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

    private final ArrayList<String> speechPlatformsList = new ArrayList<>();
    private final ArrayList<CustomExpense> expenseFleetList = new ArrayList<>();
    private final HashMap<String, Double> platformRevenueMap = new HashMap<>();
    private final HashMap<String, Double> platformExpenseMap = new HashMap<>();
    private final HashMap<String, Double> platformPackFeeMap = new HashMap<>();
    private final HashMap<String, String> platformPackHoursMap = new HashMap<>();

    public static class CustomExpense {
        String name;
        double amount;
        String period;

        public CustomExpense(String name, double amount, String period) {
            this.name = name;
            this.amount = amount;
            this.period = period;
        }
    }

    private ArrayAdapter<String> createWhiteSpinnerAdapter(List<String> items) {
        return new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(0xFFFFFFFF);
                }
                return v;
            }

            @Override
            public View getDropDownView(int position, View convertView, @NonNull ViewGroup parent) {
                View v = super.getDropDownView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(0xFFFFFFFF);
                    v.setBackgroundColor(0xFF1E1E1E);
                }
                return v;
            }
        };
    }

    private void dismissActiveDialogSafely() {
        try {
            if (activeDialog != null && activeDialog.isShowing()) {
                activeDialog.dismiss();
            }
        } catch (Exception ignored) {
        }
        activeDialog = null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        try {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) {
        }

        try {
            shiftPrefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        } catch (Exception ignored) {
        }

        mapViewsSafely();

        try {
            locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        } catch (Exception ignored) {
        }

        try {
            BluetoothManager btManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            bluetoothAdapter = btManager != null ? btManager.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        } catch (Exception ignored) {
        }

        ensureDefaultPlatforms();
        loadSavedAppMode();

        try {
            restoreShiftStateFromStorage();
        } catch (Exception ignored) {
        }

        try {
            ensureTemplateAndLoadVehicleProfile();
        } catch (Exception ignored) {
            setInMemoryDefaultProfile();
        }

        refreshQuickPlatformSpinner();
        refreshPassDurationSpinner();

        try {
            if (isAppStarted) {
                startTrackingForCurrentMode();
            }
            updateWaitingTimeDisplayField();
            updateLiveDashboardMetrics();
            refreshSystemButtonUI();
        } catch (Exception ignored) {
        }

        attachClickListenersSafely();

        View rootView = findViewById(android.R.id.content);
        if (rootView != null) {
            rootView.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    try {
                        triggerDynamicSystemPermissionsScan();
                        if (currentAppMode.isEmpty()) {
                            showAppModeSelectionDialog(true);
                        } else if (MODE_GPS_SENDER.equals(currentAppMode)) {
                            startBluetoothGpsSenderEngine();
                        } else if (MODE_CLIENT.equals(currentAppMode) && !lastConnectedBtAddress.isEmpty()) {
                            connectToBluetoothGpsServer(lastConnectedBtAddress, lastConnectedBtName);
                        }
                    } catch (Exception ignored) {
                    }
                }
            });
        }
    }

    // ==================== MODE SELECTION & BLUETOOTH BRIDGE ====================

    private void loadSavedAppMode() {
        currentAppMode = readPrefAsString("selected_app_mode", "").trim();
        lastConnectedBtAddress = readPrefAsString("last_bt_address", "").trim();
        lastConnectedBtName = readPrefAsString("last_bt_name", "").trim();
    }

    private void saveAppMode(String mode) {
        currentAppMode = mode;
        if (shiftPrefs != null) {
            shiftPrefs.edit().putString("selected_app_mode", mode).apply();
        }
        refreshSystemButtonUI();
    }

    private String getModeReadableLabel() {
        if (MODE_CLIENT.equals(currentAppMode)) return "CLIENT (External BT GPS)";
        if (MODE_GPS_SENDER.equals(currentAppMode)) return "GPS SENDER (Pixel Source)";
        if (MODE_STANDALONE.equals(currentAppMode)) return "STANDALONE (Inbuilt GPS)";
        return "MODE NOT SET";
    }

    private void showAppModeSelectionDialog(boolean isInitialPrompt) {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("Select GarudaYaana Device Mode");
        builder.setCancelable(!isInitialPrompt);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 25, 40, 25);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Choose how this device will operate (You can change this anytime in Fleet Config):");
        tvInfo.setTextColor(0xFFCFD8DC);
        tvInfo.setPadding(0, 0, 0, 20);
        layout.addView(tvInfo);

        addConfigButton(layout, "1. Client Mode (Head Unit / A71 - External BT GPS)", 0xFF00695C, v -> {
            dismissActiveDialogSafely();
            stopAllLocationAndBtEngines();
            saveAppMode(MODE_CLIENT);
            triggerDynamicSystemPermissionsScan();
            logToTerminal("MODE: CLIENT (External BT GPS)");
            if (isAppStarted) startTrackingForCurrentMode();
            showBluetoothDeviceSearchDialog();
        });

        addConfigButton(layout, "2. GPS Sender Only (Pixel 8 Pro - Send GPS via BT)", 0xFF1565C0, v -> {
            dismissActiveDialogSafely();
            stopAllLocationAndBtEngines();
            saveAppMode(MODE_GPS_SENDER);
            triggerDynamicSystemPermissionsScan();
            logToTerminal("MODE: GPS SENDER (Pixel Source)");
            startBluetoothGpsSenderEngine();
        });

        addConfigButton(layout, "3. Standalone Mode (Full App + Inbuilt Phone GPS)", 0xFF4527A0, v -> {
            dismissActiveDialogSafely();
            stopAllLocationAndBtEngines();
            saveAppMode(MODE_STANDALONE);
            triggerDynamicSystemPermissionsScan();
            logToTerminal("MODE: STANDALONE (Inbuilt GPS)");
            if (isAppStarted) startTrackingForCurrentMode();
        });

        builder.setView(layout);
        if (!isInitialPrompt) {
            builder.setNegativeButton("Close", (d, w) -> d.dismiss());
        }
        activeDialog = builder.create();
        activeDialog.show();
    }

    private boolean hasBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                    && ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
        }
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void showBluetoothDeviceSearchDialog() {
        dismissActiveDialogSafely();
        if (bluetoothAdapter == null) {
            Toast.makeText(this, "Bluetooth not supported on this device.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!hasBluetoothPermissions()) {
            triggerDynamicSystemPermissionsScan();
            Toast.makeText(this, "Please allow Bluetooth permissions first, then search again.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            try {
                startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            } catch (Exception ignored) {
            }
            Toast.makeText(this, "Turn ON Bluetooth and open Device Search again.", Toast.LENGTH_LONG).show();
            return;
        }

        discoveredBtDevices.clear();
        discoveredBtLabels.clear();

        Set<BluetoothDevice> pairedDevices = bluetoothAdapter.getBondedDevices();
        if (pairedDevices != null) {
            for (BluetoothDevice device : pairedDevices) {
                discoveredBtDevices.add(device);
                String name = device.getName() != null ? device.getName() : "Unknown Device";
                discoveredBtLabels.add("[Paired] " + name + " (" + device.getAddress() + ")");
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("Search & Connect GPS Sender (Bluetooth)");

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(35, 20, 35, 20);

        TextView tvHint = new TextView(this);
        tvHint.setText("Tap your Pixel 8 Pro (running in GPS Sender Mode) from the list below, or tap Scan Nearby:");
        tvHint.setTextColor(0xFFCFD8DC);
        tvHint.setPadding(0, 0, 0, 12);
        container.addView(tvHint);

        btScanListAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, discoveredBtLabels) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(0xFFFFFFFF);
                }
                return v;
            }
        };

        android.widget.ListView lvDevices = new android.widget.ListView(this);
        lvDevices.setAdapter(btScanListAdapter);
        lvDevices.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 420));
        lvDevices.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < discoveredBtDevices.size()) {
                BluetoothDevice selected = discoveredBtDevices.get(position);
                stopBtDiscoverySafely();
                dismissActiveDialogSafely();
                String devName = selected.getName() != null ? selected.getName() : "Pixel GPS";
                connectToBluetoothGpsServer(selected.getAddress(), devName);
            }
        });
        container.addView(lvDevices);

        Button btnScan = new Button(this);
        btnScan.setText("Scan Nearby Devices");
        btnScan.setBackgroundTintList(ColorStateList.valueOf(0xFF00838F));
        btnScan.setTextColor(0xFFFFFFFF);
        btnScan.setOnClickListener(v -> startBtDiscoveryScan());
        container.addView(btnScan);

        builder.setView(container);
        builder.setNegativeButton("Close", (d, w) -> {
            stopBtDiscoverySafely();
            d.dismiss();
        });
        activeDialog = builder.create();
        activeDialog.setOnDismissListener(d -> stopBtDiscoverySafely());
        activeDialog.show();
    }

    @SuppressLint("MissingPermission")
    private void startBtDiscoveryScan() {
        if (bluetoothAdapter == null || !hasBluetoothPermissions()) return;
        try {
            if (!isDiscoveryReceiverRegistered) {
                IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
                registerReceiver(btDiscoveryReceiver, filter);
                isDiscoveryReceiverRegistered = true;
            }
            if (bluetoothAdapter.isDiscovering()) {
                bluetoothAdapter.cancelDiscovery();
            }
            bluetoothAdapter.startDiscovery();
            Toast.makeText(this, "Scanning for nearby Bluetooth devices...", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Scan error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void stopBtDiscoverySafely() {
        try {
            if (bluetoothAdapter != null && hasBluetoothPermissions() && bluetoothAdapter.isDiscovering()) {
                bluetoothAdapter.cancelDiscovery();
            }
        } catch (Exception ignored) {
        }
        try {
            if (isDiscoveryReceiverRegistered) {
                unregisterReceiver(btDiscoveryReceiver);
                isDiscoveryReceiverRegistered = false;
            }
        } catch (Exception ignored) {
        }
    }

    private final BroadcastReceiver btDiscoveryReceiver = new BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        @Override
        public void onReceive(Context context, Intent intent) {
            if (BluetoothDevice.ACTION_FOUND.equals(intent.getAction())) {
                BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (device != null && device.getAddress() != null) {
                    for (BluetoothDevice existing : discoveredBtDevices) {
                        if (device.getAddress().equals(existing.getAddress())) return;
                    }
                    discoveredBtDevices.add(device);
                    String name = device.getName() != null ? device.getName() : "Nearby Device";
                    discoveredBtLabels.add("[Found] " + name + " (" + device.getAddress() + ")");
                    if (btScanListAdapter != null) {
                        btScanListAdapter.notifyDataSetChanged();
                    }
                }
            }
        }
    };

    @SuppressLint("MissingPermission")
    private void connectToBluetoothGpsServer(final String macAddress, final String deviceName) {
        stopBluetoothEngineOnly();
        if (bluetoothAdapter == null || !hasBluetoothPermissions() || macAddress == null || macAddress.isEmpty()) {
            return;
        }

        lastConnectedBtAddress = macAddress;
        lastConnectedBtName = deviceName;
        if (shiftPrefs != null) {
            shiftPrefs.edit()
                    .putString("last_bt_address", macAddress)
                    .putString("last_bt_name", deviceName)
                    .apply();
        }

        isBtRunning = true;
        updateGpsStatusBanner("BT GPS: Connecting to " + deviceName + "...", 0xFFFFAB40);
        logToTerminal("BT CLIENT: Connecting to " + deviceName);

        btWorkerThread = new Thread(() -> {
            while (isBtRunning && MODE_CLIENT.equals(currentAppMode)) {
                try {
                    if (bluetoothAdapter.isDiscovering()) {
                        bluetoothAdapter.cancelDiscovery();
                    }
                    BluetoothDevice remoteDevice = bluetoothAdapter.getRemoteDevice(macAddress);
                    btActiveSocket = remoteDevice.createRfcommSocketToServiceRecord(BT_SPP_UUID);
                    btActiveSocket.connect();

                    runOnUiThread(() -> {
                        updateGpsStatusBanner("BT GPS CONNECTED: " + deviceName, 0xFF00E676);
                        logToTerminal("BT GPS LINKED: " + deviceName);
                        Toast.makeText(MainActivity.this, "Connected to GPS: " + deviceName, Toast.LENGTH_SHORT).show();
                    });

                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(btActiveSocket.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while (isBtRunning && (line = reader.readLine()) != null) {
                        parseAndFeedExternalBtGpsLine(line);
                    }
                } catch (Exception e) {
                    closeBtSocketsSilently();
                    if (isBtRunning) {
                        runOnUiThread(() -> updateGpsStatusBanner("BT GPS: Retrying " + deviceName + "...", 0xFFFF5252));
                        try {
                            Thread.sleep(3500);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
        });
        btWorkerThread.start();
    }

    private void parseAndFeedExternalBtGpsLine(String line) {
        // Expected packet format: GYGPS,lat,lon,speed,accuracy
        if (line == null || !line.startsWith("GYGPS,")) return;
        try {
            String[] parts = line.trim().split(",");
            if (parts.length >= 4) {
                double lat = Double.parseDouble(parts[1]);
                double lon = Double.parseDouble(parts[2]);
                float speed = Float.parseFloat(parts[3]);
                float acc = parts.length >= 5 ? Float.parseFloat(parts[4]) : 5.0f;

                Location externalLoc = new Location("BLUETOOTH_EXTERNAL_GPS");
                externalLoc.setLatitude(lat);
                externalLoc.setLongitude(lon);
                externalLoc.setSpeed(speed);
                externalLoc.setAccuracy(acc);
                externalLoc.setTime(System.currentTimeMillis());

                runOnUiThread(() -> {
                    if (!isAppStarted) {
                        updateGpsStatusBanner(
                                String.format(Locale.US, "BT GPS READY: %.4f,%.4f (Press App Start)", lat, lon),
                                0xFF00E676);
                    } else {
                        processLiveLocationTelemetry(externalLoc, isTripStarted);
                    }
                });
            }
        } catch (Exception ignored) {
        }
    }

    @SuppressLint("MissingPermission")
    private void startBluetoothGpsSenderEngine() {
        stopAllLocationAndBtEngines();
        if (bluetoothAdapter == null) {
            Toast.makeText(this, "Bluetooth unavailable on this phone.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!hasBluetoothPermissions()) {
            triggerDynamicSystemPermissionsScan();
            Toast.makeText(this, "Grant Location & Bluetooth permissions for GPS Sender.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            try {
                startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            } catch (Exception ignored) {
            }
            return;
        }

        isBtRunning = true;
        updateGpsStatusBanner("GPS SENDER: Waiting for A71 Client...", 0xFF40C4FF);
        logToTerminal("GPS SENDER READY: Waiting for Client...");

        // Start high-accuracy local GPS listener on Pixel 8 Pro to broadcast coordinates
        try {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    && locationManager != null) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500, 1, senderGpsListener);
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000, 3, senderGpsListener);
            }
        } catch (Exception ignored) {
        }

        btWorkerThread = new Thread(() -> {
            while (isBtRunning && MODE_GPS_SENDER.equals(currentAppMode)) {
                try {
                    btServerSocket = bluetoothAdapter.listenUsingRfcommWithServiceRecord(BT_SERVICE_NAME, BT_SPP_UUID);
                    BluetoothSocket accepted = btServerSocket.accept();
                    if (accepted != null) {
                        btActiveSocket = accepted;
                        btSenderOutputStream = accepted.getOutputStream();
                        String clientName = accepted.getRemoteDevice() != null && accepted.getRemoteDevice().getName() != null
                                ? accepted.getRemoteDevice().getName() : "Client Head Unit";
                        runOnUiThread(() -> {
                            updateGpsStatusBanner("GPS SENDING -> " + clientName, 0xFF00E676);
                            logToTerminal("CLIENT CONNECTED: " + clientName);
                            Toast.makeText(MainActivity.this, "Sending GPS to " + clientName, Toast.LENGTH_SHORT).show();
                        });

                        // Keep connection alive until client disconnects
                        while (isBtRunning && btActiveSocket != null && btActiveSocket.isConnected()) {
                            Thread.sleep(2000);
                        }
                    }
                } catch (Exception e) {
                    btSenderOutputStream = null;
                    closeBtSocketsSilently();
                    if (isBtRunning) {
                        runOnUiThread(() -> updateGpsStatusBanner("GPS SENDER: Waiting for Client...", 0xFFFFAB40));
                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
        });
        btWorkerThread.start();
    }

    private final LocationListener senderGpsListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location loc) {
            if (!MODE_GPS_SENDER.equals(currentAppMode)) return;
            double lat = loc.getLatitude();
            double lon = loc.getLongitude();
            float speed = loc.getSpeed();
            float acc = loc.getAccuracy();

            String payload = String.format(Locale.US, "GYGPS,%.6f,%.6f,%.2f,%.1f
", lat, lon, speed, acc);
            OutputStream out = btSenderOutputStream;
            if (out != null) {
                new Thread(() -> {
                    try {
                        out.write(payload.getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    } catch (Exception e) {
                        btSenderOutputStream = null;
                        closeBtSocketsSilently();
                    }
                }).start();
                updateGpsStatusBanner(String.format(Locale.US, "SENDING GPS: %.4f,%.4f", lat, lon), 0xFF00E676);
            } else {
                updateGpsStatusBanner(String.format(Locale.US, "GPS LOCKED (No Client): %.4f,%.4f", lat, lon), 0xFF40C4FF);
            }
        }

        @Override public void onProviderDisabled(@NonNull String p) {}
        @Override public void onProviderEnabled(@NonNull String p) {}
    };

    private void updateGpsStatusBanner(String text, int colorHex) {
        if (tvGpsNavStatus != null) {
            tvGpsNavStatus.setTextColor(colorHex);
            tvGpsNavStatus.setText(text);
        }
    }

    private void closeBtSocketsSilently() {
        try {
            if (btActiveSocket != null) btActiveSocket.close();
        } catch (Exception ignored) {
        }
        btActiveSocket = null;
        try {
            if (btServerSocket != null) btServerSocket.close();
        } catch (Exception ignored) {
        }
        btServerSocket = null;
    }

    private void stopBluetoothEngineOnly() {
        isBtRunning = false;
        btSenderOutputStream = null;
        closeBtSocketsSilently();
        if (btWorkerThread != null) {
            try {
                btWorkerThread.interrupt();
            } catch (Exception ignored) {
            }
            btWorkerThread = null;
        }
    }

    private void stopAllLocationAndBtEngines() {
        stopBluetoothEngineOnly();
        try {
            if (locationManager != null) {
                if (locationListener != null) locationManager.removeUpdates(locationListener);
                locationManager.removeUpdates(passiveIdleListener);
                locationManager.removeUpdates(senderGpsListener);
            }
        } catch (Exception ignored) {
        }
    }

    private void startTrackingForCurrentMode() {
        if (MODE_GPS_SENDER.equals(currentAppMode)) {
            startBluetoothGpsSenderEngine();
        } else if (MODE_CLIENT.equals(currentAppMode)) {
            if (!lastConnectedBtAddress.isEmpty() && !isBtRunning) {
                connectToBluetoothGpsServer(lastConnectedBtAddress, lastConnectedBtName);
            } else if (lastConnectedBtAddress.isEmpty()) {
                showBluetoothDeviceSearchDialog();
            }
        } else {
            startIdlePassiveTrackingEngine();
            if (isTripStarted) {
                resumeActiveTripListener();
            }
        }
    }

    // ==================== EXISTING FLEET & UI LOGIC ====================

    private void ensureDefaultPlatforms() {
        if (speechPlatformsList.isEmpty()) {
            speechPlatformsList.add("UBER");
            speechPlatformsList.add("RAPIDO");
            speechPlatformsList.add("KERALA SAVARI");
            speechPlatformsList.add("DIRECT");
        }
    }

    private void mapViewsSafely() {
        tvRunningCostPerKm = findOptionalTextView("tvRunningCostPerKm");
        tvTodayTotalCost = findOptionalTextView("tvTodayTotalCost");
        tvKmReadDisplay = findOptionalTextView("tvKmReadDisplay");
        tvGpsNavStatus = findOptionalTextView("tvGpsNavStatus");

        etTripKmCheck = findOptionalEditText("etTripKmCheck");
        etPlatformPassCost = findOptionalEditText("etPlatformPassCost");
        spnPassDuration = findOptionalSpinner("spnPassDuration");
        btnCalcPlatformTrip = findOptionalButton("btnCalcPlatformTrip");

        tvVehicleStatus = findOptionalTextView("tvVehicleStatus");
        tvLiveNetProfit = findOptionalTextView("tvLiveNetProfit");
        tvTargetGap = findOptionalTextView("tvTargetGap");
        tvMinReqAvg = findOptionalTextView("tvMinReqAvg");
        tvCurrentAvg = findOptionalTextView("tvCurrentAvg");
        tvOdoMeter = findOptionalTextView("tvOdoMeter");
        tvTotalDist = findOptionalTextView("tvTotalDist");
        tvWaitTime = findOptionalTextView("tvWaitTime");
        tvDryRun = findOptionalTextView("tvDryRun");
        tvAvgFuelCons = findOptionalTextView("tvAvgFuelCons");
        tvAvailFuel = findOptionalTextView("tvAvailFuel");
        tvEarnings = findOptionalTextView("tvEarnings");
        tvTerminalLog = findOptionalTextView("tvTerminalLog");
        svTerminal = findOptionalScrollView("svTerminal");

        tvPlatformFeasibility = findOptionalTextView("tvPlatformFeasibility");
        tvFlashOfferGuide = findOptionalTextView("tvFlashOfferGuide");
        tvFlashFareResult = findOptionalTextView("tvFlashFareResult");
        tvRange1to3 = findOptionalTextView("tvRange1to3");
        tvRange4to6 = findOptionalTextView("tvRange4to6");
        tvRange7to10 = findOptionalTextView("tvRange7to10");

        spnQuickPlatform = findOptionalSpinner("spnQuickPlatform");
        etTotalRevenueInput = findOptionalEditText("etTotalRevenueInput");
        etFlashFareCheck = findOptionalEditText("etFlashFareCheck");
        btnUpdateRevenue = findOptionalButton("btnUpdateRevenue");

        btnAppToggle = findOptionalButton("btnAppToggle");
        btnTripToggle = findOptionalButton("btnTripToggle");

        TextView[] whiteViews = {
                tvRunningCostPerKm, tvTodayTotalCost, tvKmReadDisplay, tvGpsNavStatus,
                tvVehicleStatus, tvMinReqAvg, tvCurrentAvg, tvOdoMeter, tvTotalDist,
                tvWaitTime, tvDryRun, tvAvgFuelCons, tvAvailFuel,
                tvEarnings, tvTerminalLog, tvFlashOfferGuide, tvFlashFareResult,
                tvRange1to3, tvRange4to6, tvRange7to10
        };
        for (TextView tv : whiteViews) {
            if (tv != null) tv.setTextColor(0xFFFFFFFF);
        }

        EditText[] whiteInputs = {etTotalRevenueInput, etFlashFareCheck, etTripKmCheck, etPlatformPassCost};
        for (EditText et : whiteInputs) {
            if (et != null) {
                et.setTextColor(0xFFFFFFFF);
                et.setHintTextColor(0xFFCFD8DC);
            }
        }
    }

    private TextView findOptionalTextView(String name) {
        int id = getResources().getIdentifier(name, "id", getPackageName());
        return id != 0 ? findViewById(id) : null;
    }

    private EditText findOptionalEditText(String name) {
        int id = getResources().getIdentifier(name, "id", getPackageName());
        return id != 0 ? findViewById(id) : null;
    }

    private Spinner findOptionalSpinner(String name) {
        int id = getResources().getIdentifier(name, "id", getPackageName());
        return id != 0 ? findViewById(id) : null;
    }

    private Button findOptionalButton(String name) {
        int id = getResources().getIdentifier(name, "id", getPackageName());
        return id != 0 ? findViewById(id) : null;
    }

    private ScrollView findOptionalScrollView(String name) {
        int id = getResources().getIdentifier(name, "id", getPackageName());
        return id != 0 ? findViewById(id) : null;
    }

    private void refreshPassDurationSpinner() {
        if (spnPassDuration == null) return;
        List<String> packs = new ArrayList<>();
        packs.add("4H PACK");
        packs.add("6H PACK");
        packs.add("8H PACK");
        packs.add("24H PACK");
        packs.add("PER TRIP / NO PACK");
        spnPassDuration.setAdapter(createWhiteSpinnerAdapter(packs));
    }

    private void attachClickListenersSafely() {
        Button btnExitApp = findOptionalButton("btnExitApp");
        Button btnVehicleConfig = findOptionalButton("btnVehicleConfig");
        Button btnSubPlan = findOptionalButton("btnSubPlan");
        Button btnShareCSV = findOptionalButton("btnShareCSV");
        Button btnTips = findOptionalButton("btnTips");
        Button btnExpense = findOptionalButton("btnExpense");

        Button[] allButtons = {
                btnExitApp, btnVehicleConfig, btnSubPlan, btnShareCSV,
                btnTips, btnExpense, btnUpdateRevenue, btnAppToggle, btnTripToggle, btnCalcPlatformTrip
        };
        for (Button b : allButtons) {
            if (b != null) b.setTextColor(0xFFFFFFFF);
        }

        if (tvGpsNavStatus != null) {
            tvGpsNavStatus.setOnClickListener(v -> {
                if (MODE_CLIENT.equals(currentAppMode)) {
                    showBluetoothDeviceSearchDialog();
                } else {
                    showAppModeSelectionDialog(false);
                }
            });
        }

        TextWatcher tripCalcWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateFlashFareInstantResult();
            }
            @Override public void afterTextChanged(Editable s) {}
        };

        if (etFlashFareCheck != null) etFlashFareCheck.addTextChangedListener(tripCalcWatcher);
        if (etTripKmCheck != null) etTripKmCheck.addTextChangedListener(tripCalcWatcher);
        if (etPlatformPassCost != null) etPlatformPassCost.addTextChangedListener(tripCalcWatcher);

        if (btnCalcPlatformTrip != null) {
            btnCalcPlatformTrip.setOnClickListener(v -> {
                savePlatformPackSelectionFromInputs();
                updateFlashFareInstantResult();
                Toast.makeText(this, "Platform calculation updated!", Toast.LENGTH_SHORT).show();
            });
        }

        if (btnAppToggle != null) {
            btnAppToggle.setOnClickListener(v -> {
                try {
                    if (currentAppMode.isEmpty()) {
                        showAppModeSelectionDialog(true);
                        return;
                    }
                    if (MODE_GPS_SENDER.equals(currentAppMode)) {
                        if (!isBtRunning) {
                            startBluetoothGpsSenderEngine();
                        } else {
                            stopAllLocationAndBtEngines();
                            updateGpsStatusBanner("GPS SENDER STOPPED", 0xFFFF5252);
                            logToTerminal("GPS SENDER STOPPED");
                        }
                        refreshSystemButtonUI();
                        return;
                    }
                    if (regNumber.isEmpty()) {
                        setInMemoryDefaultProfile();
                    }
                    if (!isAppStarted) {
                        showShiftStartDialog();
                    } else {
                        if (isTripStarted) stopGPSTrackingEngine();
                        double shiftTotalKm = getTotalShiftKm();
                        appendTripRecordToCSVFile("DAY_SHIFT_END", dailyEarningsSum);
                        vehicleOdoBaseline += shiftTotalKm;

                        isAppStarted = false;
                        isTripStarted = false;
                        accumulatedDistanceKm = 0.0;
                        dryRunDistanceKm = 0.0;
                        dailyEarningsSum = 0.0;
                        dailySpotExpenses = 0.0;
                        totalWaitingTimeMs = 0;
                        tripStopTimestamp = 0;
                        previousLocation = null;
                        platformRevenueMap.clear();
                        platformExpenseMap.clear();
                        platformPackFeeMap.clear();
                        platformPackHoursMap.clear();

                        saveAdvancedProfileToCSV();
                        clearPersistedShiftState();
                        stopIdlePassiveTrackingEngine();
                        updateWaitingTimeDisplayField();
                        updateLiveDashboardMetrics();
                        refreshSystemButtonUI();
                        logToTerminal("APP STOP: Odo & CSV saved.");
                    }
                } catch (Exception ignored) {
                }
            });
        }

        if (btnUpdateRevenue != null) {
            btnUpdateRevenue.setOnClickListener(v -> {
                try {
                    String rawRev = etTotalRevenueInput != null ? etTotalRevenueInput.getText().toString().trim() : "";
                    if (rawRev.isEmpty()) {
                        Toast.makeText(this, "Enter income amount to update!", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double platformAmt = Double.parseDouble(rawRev);
                    String selectedPlatform = (spnQuickPlatform != null && spnQuickPlatform.getSelectedItem() != null)
                            ? spnQuickPlatform.getSelectedItem().toString() : "DIRECT";

                    double prevForPlat = platformRevenueMap.containsKey(selectedPlatform)
                            ? platformRevenueMap.get(selectedPlatform) : 0.0;
                    platformRevenueMap.put(selectedPlatform, prevForPlat + platformAmt);

                    double sum = 0.0;
                    for (double val : platformRevenueMap.values()) sum += val;
                    dailyEarningsSum = sum;

                    if (etTotalRevenueInput != null) etTotalRevenueInput.setText("");

                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null && etTotalRevenueInput != null) {
                        imm.hideSoftInputFromWindow(etTotalRevenueInput.getWindowToken(), 0);
                    }

                    updateLiveDashboardMetrics();
                    persistShiftStateToStorage();
                    appendTripRecordToCSVFile("INCOME_" + selectedPlatform, platformAmt);
                    logToTerminal("INC [" + selectedPlatform + "] +₹" + String.format(Locale.US, "%.0f", platformAmt));
                } catch (Exception e) {
                    Toast.makeText(this, "Invalid income amount.", Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (btnExitApp != null) {
            btnExitApp.setOnClickListener(v -> {
                dismissActiveDialogSafely();
                stopAllLocationAndBtEngines();
                try {
                    saveAdvancedProfileToCSV();
                    persistShiftStateToStorage();
                } catch (Exception ignored) {
                }
                finishAffinity();
            });
        }

        if (btnTripToggle != null) {
            btnTripToggle.setOnClickListener(v -> {
                if (!isAppStarted) {
                    Toast.makeText(this, "Press App Start first!", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!isTripStarted) startTripSequence();
                else stopGPSTrackingEngine();
            });
        }

        if (btnSubPlan != null) btnSubPlan.setOnClickListener(v -> showPlatformPackConfigDialog());
        if (btnExpense != null) btnExpense.setOnClickListener(v -> showSpotOrHiddenExpenseDialog());
        if (btnVehicleConfig != null) btnVehicleConfig.setOnClickListener(v -> showCentralConfigLandingMenu());
        if (btnShareCSV != null) btnShareCSV.setOnClickListener(v -> dispatchShareMasterSheet());

        if (btnTips != null) {
            btnTips.setOnClickListener(v -> {
                dismissActiveDialogSafely();
                AlertDialog.Builder b = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
                b.setTitle("Add Tip / Bonus Received (₹)");
                final EditText etTip = new EditText(this);
                etTip.setHint("Tip Amount (₹)");
                etTip.setTextColor(0xFFFFFFFF);
                etTip.setHintTextColor(0xFFCFD8DC);
                etTip.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                b.setView(etTip);
                b.setPositiveButton("Add", (d, w) -> {
                    try {
                        double tip = Double.parseDouble(etTip.getText().toString().trim());
                        double curTips = platformRevenueMap.containsKey("TIPS") ? platformRevenueMap.get("TIPS") : 0.0;
                        platformRevenueMap.put("TIPS", curTips + tip);
                        dailyEarningsSum += tip;
                        updateLiveDashboardMetrics();
                        persistShiftStateToStorage();
                        logToTerminal("TIP: +₹" + String.format(Locale.US, "%.0f", tip));
                        appendTripRecordToCSVFile("TIP_INCOME", tip);
                    } catch (Exception ignored) {
                    }
                });
                b.setNegativeButton("Cancel", (d, w) -> d.dismiss());
                activeDialog = b.create();
                activeDialog.show();
            });
        }
    }

    private void savePlatformPackSelectionFromInputs() {
        String plat = (spnQuickPlatform != null && spnQuickPlatform.getSelectedItem() != null)
                ? spnQuickPlatform.getSelectedItem().toString() : "UBER";
        String pack = (spnPassDuration != null && spnPassDuration.getSelectedItem() != null)
                ? spnPassDuration.getSelectedItem().toString() : "24H PACK";
        double fee = 0.0;
        if (etPlatformPassCost != null) {
            fee = parseDoubleSafe(etPlatformPassCost.getText().toString().trim(), 0.0);
        }
        platformPackHoursMap.put(plat, pack);
        platformPackFeeMap.put(plat, fee);
        persistShiftStateToStorage();
        appendTripRecordToCSVFile("PACK_" + plat + "_" + pack.replace(" ", "_"), fee);
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            saveAdvancedProfileToCSV();
            persistShiftStateToStorage();
        } catch (Exception ignored) {
        }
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
                    .setMessage("To store and load fleet vehicle CSV logs in Documents/GarudaYaana, enable 'Allow access to manage all files'.")
                    .setPositiveButton("Open File Settings", (d, w) -> {
                        try {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            intent.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        } catch (Exception e) {
                            try {
                                Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                                startActivity(intent);
                            } catch (Exception ignored) {
                            }
                        }
                    })
                    .setNegativeButton("Close", (d, w) -> d.dismiss());
            activeDialog = b.create();
            activeDialog.show();
        } else {
            Toast.makeText(this, "File storage access is already active.", Toast.LENGTH_SHORT).show();
        }
    }

    private void triggerDynamicSystemPermissionsScan() {
        try {
            ArrayList<String> perms = new ArrayList<>();
            // Only request device GPS permission if NOT in Client Mode (A71 has no GPS)
            if (!MODE_CLIENT.equals(currentAppMode)) {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.BLUETOOTH_CONNECT);
                }
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.BLUETOOTH_SCAN);
                }
            } else {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
                }
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                }
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.READ_EXTERNAL_STORAGE);
                }
            }
            if (!perms.isEmpty()) {
                ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), PERMISSION_MASTER_CODE);
            }
        } catch (Exception ignored) {
        }
    }

    private void ensureTemplateAndLoadVehicleProfile() {
        try {
            File dir = getStorageDirectory();
            File templateFile = new File(dir, TEMPLATE_FILE_NAME);
            if (!templateFile.exists() || templateFile.length() == 0) {
                writeDefaultTemplateCsv(templateFile);
            }

            File[] vehicleFiles = dir.listFiles((d, name) ->
                    name.startsWith("garuda_yana_")
                            && name.endsWith(".csv")
                            && !name.contains("_BACKUP_")
                            && !name.equals(TEMPLATE_FILE_NAME));

            if (vehicleFiles != null && vehicleFiles.length > 0) {
                String preferredReg = readPrefAsString("selectedVehicleReg", "").trim().toUpperCase();
                File chosen = vehicleFiles[0];
                if (!preferredReg.isEmpty()) {
                    for (File vf : vehicleFiles) {
                        if (vf.getName().equals("garuda_yana_" + preferredReg + ".csv")) {
                            chosen = vf;
                            break;
                        }
                    }
                }
                parseAdvancedVehicleCSV(chosen);
            } else if (templateFile.exists() && templateFile.length() > 0) {
                parseAdvancedVehicleCSV(templateFile);
            }
        } catch (Exception ignored) {
        }

        if (regNumber.isEmpty()) {
            setInMemoryDefaultProfile();
        }
    }

    private void writeDefaultTemplateCsv(File targetFile) {
        String header = "RegNumber,VehicleName,VehicleType,Ownership,FuelCap,FuelType,FuelRate,ExShowroom,VehicleOdoBaseline,MaxRangeKm,BalanceInHand,InsAmt,InsExp,TaxAmt,TaxExp,PolAmt,PolExp,DepPct,BatDate,FuelMarker,AppsList,SerializedExpenses,TyreCount,TyreUnitPrice,TyreLifeKm,DailyNetTarget
";
        String defaultRow = "KL01DEMO01,Demo WagonR CNG,Cab-CNG,Commercial,9.0,CNG,92.0,750000.0,45000.0,210.0,5000.0,24000.0,31/12/2027,8000.0,31/12/2027,500.0,30/06/2027,10,01/01/2026,45000.0,UBER;RAPIDO;KERALA SAVARI;DIRECT,Cab EMI#14500.0#Monthly|Mobile & Data#600.0#Monthly|Routine Service#1500.0#Monthly,5,5500.0,30000.0,2000.0
";
        try (FileOutputStream fos = new FileOutputStream(targetFile, false)) {
            fos.write((header + defaultRow).getBytes());
        } catch (Exception ignored) {
        }
    }

    private void setInMemoryDefaultProfile() {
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

        ensureDefaultPlatforms();

        if (shiftStartFuelValueRs <= 0) {
            shiftStartFuelValueRs = fuelCapacity * fuelRatePerUnit;
        }
    }

    private void applyDemoProfileSetup() {
        try {
            setInMemoryDefaultProfile();
            if (shiftPrefs != null) {
                shiftPrefs.edit().putString("selectedVehicleReg", regNumber).apply();
            }
            saveAdvancedProfileToCSV();
            refreshQuickPlatformSpinner();
            updateLiveDashboardMetrics();
            persistShiftStateToStorage();
            refreshSystemButtonUI();
            logToTerminal("DEMO LOADED: KL01DEMO01");
            Toast.makeText(this, "Demo Vehicle Profile Loaded!", Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {
        }
    }

    private void showPlatformPackConfigDialog() {
        dismissActiveDialogSafely();
        AlertDialog.Builder b = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        b.setTitle("Platform Pack / Commission Fee (4H / 6H / 8H / 24H)");

        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(35, 15, 35, 15);

        TextView tvP = new TextView(this);
        tvP.setText("Select Platform:");
        tvP.setTextColor(0xFFFFFFFF);
        l.addView(tvP);

        final Spinner spnPlat = new Spinner(this);
        spnPlat.setAdapter(createWhiteSpinnerAdapter(speechPlatformsList));
        l.addView(spnPlat);

        TextView tvH = new TextView(this);
        tvH.setText("Pack Duration:");
        tvH.setTextColor(0xFFFFFFFF);
        l.addView(tvH);

        List<String> packs = new ArrayList<>();
        packs.add("4H PACK");
        packs.add("6H PACK");
        packs.add("8H PACK");
        packs.add("24H PACK");
        packs.add("PER TRIP / NO PACK");
        final Spinner spnPack = new Spinner(this);
        spnPack.setAdapter(createWhiteSpinnerAdapter(packs));
        l.addView(spnPack);

        final EditText etFee = createDialogEditText(this, "Pack / Platform Fee Amount (₹):", "165", l);
        etFee.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        b.setView(l);
        b.setPositiveButton("Save Platform Pack", (d, w) -> {
            try {
                String plat = spnPlat.getSelectedItem().toString();
                String pack = spnPack.getSelectedItem().toString();
                double fee = Double.parseDouble(etFee.getText().toString().trim());

                platformPackHoursMap.put(plat, pack);
                platformPackFeeMap.put(plat, fee);

                double prevExp = platformExpenseMap.containsKey(plat) ? platformExpenseMap.get(plat) : 0.0;
                platformExpenseMap.put(plat, prevExp + fee);
                dailySpotExpenses += fee;

                if (spnQuickPlatform != null) {
                    for (int i = 0; i < speechPlatformsList.size(); i++) {
                        if (speechPlatformsList.get(i).equals(plat)) {
                            spnQuickPlatform.setSelection(i);
                            break;
                        }
                    }
                }
                if (etPlatformPassCost != null) {
                    etPlatformPassCost.setText(String.format(Locale.US, "%.0f", fee));
                }

                updateLiveDashboardMetrics();
                persistShiftStateToStorage();
                appendTripRecordToCSVFile("PACK_" + plat + "_" + pack.replace(" ", "_"), fee);
                logToTerminal("PACK [" + plat + " | " + pack + "] ₹" + String.format(Locale.US, "%.0f", fee));
            } catch (Exception e) {
                Toast.makeText(this, "Check pack fee input.", Toast.LENGTH_SHORT).show();
            }
        });
        b.setNegativeButton("Cancel", (d, w) -> d.dismiss());
        activeDialog = b.create();
        activeDialog.show();
    }

    private void showSpotOrHiddenExpenseDialog() {
        dismissActiveDialogSafely();
        AlertDialog.Builder b = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        b.setTitle("Add Expense / Platform Fee (₹)");

        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(35, 15, 35, 15);

        ArrayList<String> cats = new ArrayList<>(speechPlatformsList);
        cats.add("GENERAL / TOLL / TEA");
        final Spinner spnCat = new Spinner(this);
        spnCat.setAdapter(createWhiteSpinnerAdapter(cats));
        l.addView(spnCat);

        final EditText etLabel = createDialogEditText(this, "Expense Head (e.g. Toll, Tea, Pass):", "", l);
        final EditText etAmt = createDialogEditText(this, "Amount (₹):", "", l);
        etAmt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        b.setView(l);
        b.setPositiveButton("Save Expense", (d, w) -> {
            try {
                String cat = spnCat.getSelectedItem().toString();
                String lbl = etLabel.getText().toString().trim();
                if (lbl.isEmpty()) lbl = "EXPENSE";
                double amt = Double.parseDouble(etAmt.getText().toString().trim());

                dailySpotExpenses += amt;
                if (speechPlatformsList.contains(cat)) {
                    double curPExp = platformExpenseMap.containsKey(cat) ? platformExpenseMap.get(cat) : 0.0;
                    platformExpenseMap.put(cat, curPExp + amt);
                }

                updateLiveDashboardMetrics();
                persistShiftStateToStorage();
                logToTerminal("EXP [" + cat + ":" + lbl + "] ₹" + String.format(Locale.US, "%.0f", amt));
                appendTripRecordToCSVFile("EXP_" + cat, amt);
            } catch (Exception ignored) {
            }
        });
        b.setNegativeButton("Cancel", (d, w) -> d.dismiss());
        activeDialog = b.create();
        activeDialog.show();
    }

    private void showShiftStartDialog() {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("Start Vehicle Shift: Live Odometer & Fuel");
        builder.setCancelable(true);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 20);

        double estimatedFuelPct = estimateCurrentFuelPercentage();

        final EditText etStartOdo = createDialogEditText(this, "Start Odometer Reading (km):",
                String.format(Locale.US, "%.0f", vehicleOdoBaseline), layout);
        etStartOdo.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        final EditText etFuelLevelPct = createDialogEditText(this, "Current Tank Level % (100 = Full Tank):",
                String.format(Locale.US, "%.0f", estimatedFuelPct), layout);
        etFuelLevelPct.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        final EditText etTargetProfit = createDialogEditText(this, "Daily Net Income Goal (₹):",
                String.format(Locale.US, "%.0f", dailyNetIncomeGoal), layout);
        etTargetProfit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        builder.setView(layout);
        builder.setPositiveButton("Start Live Tracking", (dialog, which) -> {
            try {
                vehicleOdoBaseline = parseDoubleSafe(etStartOdo.getText().toString().trim(), vehicleOdoBaseline);
                currentFuelPercent = parseDoubleSafe(etFuelLevelPct.getText().toString().trim(), estimatedFuelPct);
                if (currentFuelPercent > 100.0) currentFuelPercent = 100.0;
                if (currentFuelPercent < 0.0) currentFuelPercent = 0.0;
                dailyNetIncomeGoal = parseDoubleSafe(etTargetProfit.getText().toString().trim(), dailyNetIncomeGoal);

                double fullTankValueRs = fuelCapacity * fuelRatePerUnit;
                shiftStartFuelValueRs = fullTankValueRs * (currentFuelPercent / 100.0);
                double usedRangeKm = maxExpectedRangeKm * (1.0 - (currentFuelPercent / 100.0));
                fuelResetOdoMarker = vehicleOdoBaseline - usedRangeKm;

                accumulatedDistanceKm = 0.0;
                dryRunDistanceKm = 0.0;
                dailyEarningsSum = 0.0;
                dailySpotExpenses = 0.0;
                totalWaitingTimeMs = 0;
                previousLocation = null;
                platformRevenueMap.clear();
                platformExpenseMap.clear();
                isAppStarted = true;
                isTripStarted = false;
                lastMoveTimestamp = System.currentTimeMillis();

                saveAdvancedProfileToCSV();
                startTrackingForCurrentMode();
                updateLiveDashboardMetrics();
                persistShiftStateToStorage();
                refreshSystemButtonUI();

                appendTripRecordToCSVFile("SHIFT_START", vehicleOdoBaseline);
                logToTerminal("SHIFT START | Odo:" + String.format(Locale.US, "%.1f", vehicleOdoBaseline));
            } catch (Exception e) {
                Toast.makeText(this, "Please check numeric inputs.", Toast.LENGTH_SHORT).show();
            }
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    private double getTotalShiftKm() {
        return accumulatedDistanceKm + dryRunDistanceKm;
    }

    private double getPerKmFuelCost() {
        if (maxExpectedRangeKm <= 0) return 0.0;
        return (fuelCapacity * fuelRatePerUnit) / maxExpectedRangeKm;
    }

    private double getPerKmTyreCost() {
        if (tyreReplacementKm <= 0) return 0.0;
        return (tyreCount * tyreUnitPrice) / tyreReplacementKm;
    }

    private double getTotalPerKmWearAndFuelCost() {
        return getPerKmFuelCost() + getPerKmTyreCost();
    }

    private double estimateCurrentFuelPercentage() {
        if (fuelCapacity <= 0 || maxExpectedRangeKm <= 0) return 100.0;
        double distanceSinceRefill = vehicleOdoBaseline - fuelResetOdoMarker;
        if (distanceSinceRefill < 0) distanceSinceRefill = 0;
        double remainingFuelL = fuelCapacity - (distanceSinceRefill * (fuelCapacity / maxExpectedRangeKm));
        if (remainingFuelL < 0) remainingFuelL = 0;
        if (remainingFuelL > fuelCapacity) remainingFuelL = fuelCapacity;
        return (remainingFuelL / fuelCapacity) * 100.0;
    }

    private void calculateMathematicalDailyStandingCost30Day() {
        double dailyInsurance = insuranceAmount / 360.0;
        double dailyRoadTax = roadTaxAmount / 360.0;
        double dailyPollution = pollutionAmount / 360.0;
        double dailyDepreciation = (exShowroomPrice * ((double) depreciationPercent / 100.0)) / 360.0;

        double customExpensesSum = 0.0;
        for (CustomExpense entry : expenseFleetList) {
            if (entry.amount <= 0) continue;
            if (entry.period.equalsIgnoreCase("Daily")) customExpensesSum += entry.amount;
            else if (entry.period.equalsIgnoreCase("Monthly")) customExpensesSum += entry.amount / 30.0;
            else if (entry.period.equalsIgnoreCase("Yearly")) customExpensesSum += entry.amount / 360.0;
        }

        dailyStandingCost = dailyInsurance + dailyRoadTax + dailyPollution + dailyDepreciation + customExpensesSum;
    }

    private double getRealTimeRunningCostPerKm() {
        calculateMathematicalDailyStandingCost30Day();
        double runWearFuelPerKm = getTotalPerKmWearAndFuelCost();
        double totalShiftKm = getTotalShiftKm();
        double standingPerKm = (totalShiftKm > 0.5) ? (dailyStandingCost / totalShiftKm) : (dailyStandingCost / 120.0);
        double rate = runWearFuelPerKm + standingPerKm;
        return rate > 0.1 ? rate : 12.0;
    }

    private void updateLiveDashboardMetrics() {
        try {
            calculateMathematicalDailyStandingCost30Day();

            double totalShiftKm = getTotalShiftKm();
            double liveOdo = vehicleOdoBaseline + totalShiftKm;
            double perKmFuelCost = getPerKmFuelCost();
            double perKmTyreCost = getPerKmTyreCost();
            double totalRunCostPerKm = perKmFuelCost + perKmTyreCost;

            double liveFuelExpense = totalShiftKm * perKmFuelCost;
            double liveTyreWearExpense = totalShiftKm * perKmTyreCost;

            double remainingFuelValueRs = shiftStartFuelValueRs - liveFuelExpense;
            if (remainingFuelValueRs < 0) remainingFuelValueRs = 0;

            minOperatingExpenditure = dailyStandingCost + liveFuelExpense + liveTyreWearExpense + dailySpotExpenses;
            double realTimeCostPerKm = getRealTimeRunningCostPerKm();

            if (tvRunningCostPerKm != null) {
                tvRunningCostPerKm.setTextColor(0xFF00E676);
                tvRunningCostPerKm.setText(String.format(Locale.US, "RUNNING COST: ₹%.2f / km", realTimeCostPerKm));
            }
            if (tvTodayTotalCost != null) {
                tvTodayTotalCost.setTextColor(0xFFFFAB40);
                tvTodayTotalCost.setText(String.format(Locale.US, "TODAY EXPENSE: ₹%.0f", minOperatingExpenditure));
            }
            if (tvKmReadDisplay != null) {
                tvKmReadDisplay.setTextColor(0xFFFFFFFF);
                tvKmReadDisplay.setText(String.format(Locale.US, "KM READ: %.1f km | ODO: %.1f", totalShiftKm, liveOdo));
            }

            double liveNetProfit = dailyEarningsSum - minOperatingExpenditure;
            double targetGap = dailyNetIncomeGoal - liveNetProfit;

            if (tvLiveNetProfit != null) {
                tvLiveNetProfit.setText("Net Profit: ₹" + String.format(Locale.US, "%.0f", liveNetProfit));
                tvLiveNetProfit.setTextColor(liveNetProfit >= 0 ? 0xFF00E676 : 0xFFFF5252);
            }

            if (tvTargetGap != null) {
                if (targetGap > 0) {
                    tvTargetGap.setText("Target Gap: ₹" + String.format(Locale.US, "%.0f", targetGap));
                    tvTargetGap.setTextColor(0xFFFFAB40);
                } else {
                    tvTargetGap.setText("Target Hit: +₹" + String.format(Locale.US, "%.0f", Math.abs(targetGap)));
                    tvTargetGap.setTextColor(0xFF00E676);
                }
            }

            if (tvMinReqAvg != null) {
                tvMinReqAvg.setTextColor(0xFFFFFFFF);
                tvMinReqAvg.setText("Today Cost: ₹" + String.format(Locale.US, "%.0f", minOperatingExpenditure));
            }
            if (tvCurrentAvg != null) {
                tvCurrentAvg.setTextColor(0xFFFFFFFF);
                tvCurrentAvg.setText("Avg Cost/km: ₹" + String.format(Locale.US, "%.2f/km", realTimeCostPerKm));
            }

            if (tvOdoMeter != null) {
                tvOdoMeter.setTextColor(0xFFFFFFFF);
                tvOdoMeter.setText("Odo: " + String.format(Locale.US, "%.1f", liveOdo));
            }
            if (tvTotalDist != null) {
                tvTotalDist.setTextColor(0xFFFFFFFF);
                tvTotalDist.setText("Km Read: " + String.format(Locale.US, "%.1f", totalShiftKm));
            }
            if (tvDryRun != null) {
                tvDryRun.setTextColor(0xFFFFFFFF);
                tvDryRun.setText("Dry Km: " + String.format(Locale.US, "%.1f", dryRunDistanceKm));
            }
            if (tvEarnings != null) {
                tvEarnings.setTextColor(0xFFFFFFFF);
                tvEarnings.setText("Income: ₹" + String.format(Locale.US, "%.0f", dailyEarningsSum));
            }
            if (tvAvgFuelCons != null) {
                tvAvgFuelCons.setTextColor(0xFFFFFFFF);
                tvAvgFuelCons.setText("Run Cost: ₹" + String.format(Locale.US, "%.2f/km", realTimeCostPerKm));
            }
            if (tvAvailFuel != null) {
                tvAvailFuel.setTextColor(0xFFFFFFFF);
                tvAvailFuel.setText("Rem Fuel Val: ₹" + String.format(Locale.US, "%.0f", remainingFuelValueRs));
            }

            updatePlatformFeasibilityBanner(totalShiftKm, totalRunCostPerKm);
            updateFeasibilityRangeChart();
            updateFlashFareInstantResult();
        } catch (Exception ignored) {
        }
    }

    private void updatePlatformFeasibilityBanner(double totalShiftKm, double totalRunCostPerKm) {
        if (tvPlatformFeasibility == null) return;
        if (platformRevenueMap.isEmpty() && platformExpenseMap.isEmpty() && platformPackFeeMap.isEmpty()) {
            tvPlatformFeasibility.setText("PLATFORM COST & INCOME: Update Income or Pack");
            tvPlatformFeasibility.setTextColor(0xFFFFFFFF);
            return;
        }

        StringBuilder sb = new StringBuilder();
        double totalPlatformRev = 0.0;
        for (double r : platformRevenueMap.values()) totalPlatformRev += r;

        for (String plat : speechPlatformsList) {
            double rev = platformRevenueMap.containsKey(plat) ? platformRevenueMap.get(plat) : 0.0;
            double exp = platformExpenseMap.containsKey(plat) ? platformExpenseMap.get(plat) : 0.0;
            double packFee = platformPackFeeMap.containsKey(plat) ? platformPackFeeMap.get(plat) : 0.0;
            String packName = platformPackHoursMap.containsKey(plat) ? platformPackHoursMap.get(plat) : "";
            if (rev <= 0 && exp <= 0 && packFee <= 0) continue;

            double shareRatio = (totalPlatformRev > 0) ? (rev / totalPlatformRev) : 1.0;
            double allocatedRunCost = (totalShiftKm * totalRunCostPerKm) * shareRatio;
            double totalPlatCost = exp + allocatedRunCost;
            double platNet = rev - totalPlatCost;

            if (sb.length() > 0) sb.append(" | ");
            sb.append(plat);
            if (!packName.isEmpty()) sb.append("[").append(packName).append("]");
            sb.append(": Cost ₹").append(String.format(Locale.US, "%.0f", totalPlatCost))
              .append(" | Net ₹").append(String.format(Locale.US, "%.0f", platNet));
        }

        tvPlatformFeasibility.setTextColor(0xFFFFFFFF);
        tvPlatformFeasibility.setText(sb.length() == 0 ? "PLATFORM COST: Ready" : sb.toString());
    }

    private void updateFeasibilityRangeChart() {
        double costPerKm = getRealTimeRunningCostPerKm();
        double maxKm150 = 150.0 / costPerKm;
        double maxKm280 = 280.0 / costPerKm;
        double maxKm350 = 350.0 / costPerKm;
        double maxKm500 = 500.0 / costPerKm;

        if (tvFlashOfferGuide != null) {
            tvFlashOfferGuide.setTextColor(0xFFFFFFFF);
            tvFlashOfferGuide.setText(String.format(Locale.US,
                    "COST: ₹%.2f/km | MAX KM -> ₹150: %.1fkm | ₹280: %.1fkm | ₹350: %.1fkm | ₹500: %.1fkm",
                    costPerKm, maxKm150, maxKm280, maxKm350, maxKm500));
        }

        double min1to3 = Math.max(1.0, Math.ceil(1.0 * costPerKm));
        double max1to3 = Math.max(min1to3 + 1.0, Math.ceil(3.0 * costPerKm));
        double min4to6 = Math.max(1.0, Math.ceil(4.0 * costPerKm));
        double max4to6 = Math.max(min4to6 + 1.0, Math.ceil(6.0 * costPerKm));
        double min7to10 = Math.max(1.0, Math.ceil(7.0 * costPerKm));
        double max7to10 = Math.max(min7to10 + 1.0, Math.ceil(10.0 * costPerKm));

        if (tvRange1to3 != null) {
            tvRange1to3.setTextColor(0xFFFFFFFF);
            tvRange1to3.setText(String.format(Locale.US, "1-3 km (₹%.2f/km)
Min Cost: ₹%.0f–%.0f", costPerKm, min1to3, max1to3));
        }
        if (tvRange4to6 != null) {
            tvRange4to6.setTextColor(0xFFFFFFFF);
            tvRange4to6.setText(String.format(Locale.US, "4-6 km (₹%.2f/km)
Min Cost: ₹%.0f–%.0f", costPerKm, min4to6, max4to6));
        }
        if (tvRange7to10 != null) {
            tvRange7to10.setTextColor(0xFFFFFFFF);
            tvRange7to10.setText(String.format(Locale.US, "7-10 km (₹%.2f/km)
Min Cost: ₹%.0f–%.0f", costPerKm, min7to10, max7to10));
        }
    }

    private void updateFlashFareInstantResult() {
        if (tvFlashFareResult == null) return;
        tvFlashFareResult.setTextColor(0xFFFFFFFF);

        String rawFare = etFlashFareCheck != null ? etFlashFareCheck.getText().toString().trim() : "";
        String rawKm = etTripKmCheck != null ? etTripKmCheck.getText().toString().trim() : "";
        String rawPackFee = etPlatformPassCost != null ? etPlatformPassCost.getText().toString().trim() : "";

        String plat = (spnQuickPlatform != null && spnQuickPlatform.getSelectedItem() != null)
                ? spnQuickPlatform.getSelectedItem().toString() : "UBER";
        String pack = (spnPassDuration != null && spnPassDuration.getSelectedItem() != null)
                ? spnPassDuration.getSelectedItem().toString()
                : (platformPackHoursMap.containsKey(plat) ? platformPackHoursMap.get(plat) : "24H PACK");

        double costPerKm = getRealTimeRunningCostPerKm();
        double packFee = !rawPackFee.isEmpty()
                ? parseDoubleSafe(rawPackFee, 0.0)
                : (platformPackFeeMap.containsKey(plat) ? platformPackFeeMap.get(plat) : 0.0);

        if (rawFare.isEmpty()) {
            tvFlashFareResult.setText(String.format(Locale.US,
                    "%s [%s] | Avg Cost: ₹%.2f/km | Pack Fee: ₹%.0f", plat, pack, costPerKm, packFee));
            return;
        }

        try {
            double tripFare = Double.parseDouble(rawFare);
            double tripKm = !rawKm.isEmpty() ? Double.parseDouble(rawKm) : (tripFare / costPerKm);
            double vehicleRunCost = tripKm * costPerKm;
            double totalPlatformCutAndCost = vehicleRunCost + packFee;
            double netAfterCost = tripFare - totalPlatformCutAndCost;

            tvFlashFareResult.setText(String.format(Locale.US,
                    "%s [%s] Fare ₹%.0f (%.1fkm) | Run Cost: ₹%.0f + Pack: ₹%.0f | Net: ₹%.0f",
                    plat, pack, tripFare, tripKm, vehicleRunCost, packFee, netAfterCost));
        } catch (Exception e) {
            tvFlashFareResult.setText(String.format(Locale.US,
                    "%s [%s] | Avg Cost: ₹%.2f/km", plat, pack, costPerKm));
        }
    }

    private void showCentralConfigLandingMenu() {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("GarudaYaana: Fleet Config & Mode");

        ScrollView scroll = new ScrollView(this);
        LinearLayout mainLayout = new LinearLayout(this);
        mainLayout.setOrientation(LinearLayout.VERTICAL);
        mainLayout.setPadding(40, 25, 40, 25);
        scroll.addView(mainLayout);

        addConfigButton(mainLayout, "0. Device Mode: " + getModeReadableLabel(), 0xFF004D40, v -> showAppModeSelectionDialog(false));
        if (MODE_CLIENT.equals(currentAppMode)) {
            addConfigButton(mainLayout, "0B. Search & Connect BT GPS Sender (Pixel)", 0xFF0277BD, v -> showBluetoothDeviceSearchDialog());
        }
        addConfigButton(mainLayout, "1. Configure Vehicle (Reg, Odo, Tank, Taxes)", 0xFF006064, v -> showVehicleManagerWizard(false));
        addConfigButton(mainLayout, "2. Add New Fleet Vehicle (New CSV Log)", 0xFF00838F, v -> showVehicleManagerWizard(true));
        addConfigButton(mainLayout, "3. Fixed Expenses & EMIs (30-Day Split)", 0xFF388E3C, v -> showExpensesManagerWizard());
        addConfigButton(mainLayout, "4. Manage Platforms (Uber, Rapido, Kerala Savari...)", 0xFFE65100, v -> showPlatformsManagerWizard());
        addConfigButton(mainLayout, "5. Fleet CSV Files (Load / Switch Vehicle / Backup)", 0xFF4527A0, v -> showCsvFileManagerDialog());
        addConfigButton(mainLayout, hasFullFileAccessPermission() ? "6. File Access: GRANTED" : "6. Grant All Files Permission",
                hasFullFileAccessPermission() ? 0xFF2E7D32 : 0xFFD84315, v -> promptForAllFilesAccessPermission());
        addConfigButton(mainLayout, "7. Load Demo Vehicle Config", 0xFF283593, v -> {
            dismissActiveDialogSafely();
            applyDemoProfileSetup();
        });
        addConfigButton(mainLayout, "8. Full Reset (Delete All CSV & Shift Data)", 0xFFB71C1C, v -> confirmAndExecuteFullReset());

        builder.setView(scroll);
        builder.setNegativeButton("Close", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    private void addConfigButton(LinearLayout parent, String text, int colorHex, View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setBackgroundTintList(ColorStateList.valueOf(colorHex));
        btn.setTextColor(0xFFFFFFFF);
        btn.setOnClickListener(listener);
        parent.addView(btn);
    }

    private void showCsvFileManagerDialog() {
        dismissActiveDialogSafely();
        File dir = getStorageDirectory();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".csv"));
        if (files == null || files.length == 0) {
            Toast.makeText(this, "No CSV files found.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) names[i] = files[i].getName();

        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Fleet CSV Files (" + dir.getName() + ")")
                .setItems(names, (d, idx) -> showSingleCsvActionDialog(files[idx]))
                .setNegativeButton("Close", (d, w) -> d.dismiss())
                .create();
        activeDialog.show();
    }

    private void showSingleCsvActionDialog(final File targetFile) {
        dismissActiveDialogSafely();
        String[] actions = {"Load Vehicle Config From CSV", "Backup CSV", "Rename CSV File", "Delete CSV File", "Share / Export CSV"};
        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(targetFile.getName())
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        parseAdvancedVehicleCSV(targetFile);
                        logToTerminal("LOADED CSV: " + targetFile.getName());
                        Toast.makeText(this, "Loaded vehicle: " + regNumber, Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        backupCsvFile(targetFile);
                    } else if (which == 2) {
                        renameCsvFilePrompt(targetFile);
                    } else if (which == 3) {
                        deleteCsvFilePrompt(targetFile);
                    } else if (which == 4) {
                        shareSpecificFile(targetFile);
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
            logToTerminal("BACKUP: " + backupFile.getName());
            Toast.makeText(this, "Backup created: " + backupFile.getName(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Backup failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void renameCsvFilePrompt(File sourceFile) {
        dismissActiveDialogSafely();
        final EditText etNewName = new EditText(this);
        etNewName.setText(sourceFile.getName().replace(".csv", ""));
        etNewName.setTextColor(0xFFFFFFFF);
        activeDialog = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Rename CSV File")
                .setView(etNewName)
                .setPositiveButton("Rename", (d, w) -> {
                    String clean = etNewName.getText().toString().trim().replaceAll("[^A-Za-z0-9_-]", "");
                    if (clean.isEmpty()) return;
                    File destFile = new File(sourceFile.getParentFile(), clean + ".csv");
                    if (sourceFile.renameTo(destFile)) {
                        if (clean.startsWith("garuda_yana_") && !clean.equals("garuda_yana_TEMPLATE")) {
                            regNumber = clean.replace("garuda_yana_", "").toUpperCase();
                            if (shiftPrefs != null) shiftPrefs.edit().putString("selectedVehicleReg", regNumber).apply();
                            refreshSystemButtonUI();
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
                        if (targetFile.getName().equals("garuda_yana_" + regNumber + ".csv")) {
                            regNumber = "";
                            vehicleName = "";
                            ensureTemplateAndLoadVehicleProfile();
                        }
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
                .setMessage("Delete all CSV files and reset shift metrics?")
                .setPositiveButton("Reset Everything", (d, w) -> {
                    if (isTripStarted) stopGPSTrackingEngine();
                    stopIdlePassiveTrackingEngine();
                    isAppStarted = false;
                    isTripStarted = false;
                    accumulatedDistanceKm = 0.0;
                    dryRunDistanceKm = 0.0;
                    dailyEarningsSum = 0.0;
                    dailySpotExpenses = 0.0;
                    totalWaitingTimeMs = 0;
                    platformRevenueMap.clear();
                    platformExpenseMap.clear();
                    platformPackFeeMap.clear();
                    platformPackHoursMap.clear();
                    expenseFleetList.clear();

                    File dir = getStorageDirectory();
                    File[] files = dir.listFiles((dir1, name) -> name.endsWith(".csv"));
                    if (files != null) {
                        for (File f : files) {
                            //noinspection ResultOfMethodCallIgnored
                            f.delete();
                        }
                    }
                    clearPersistedShiftState();
                    regNumber = "";
                    vehicleName = "";
                    ensureTemplateAndLoadVehicleProfile();
                    updateLiveDashboardMetrics();
                    refreshSystemButtonUI();
                })
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .create();
        activeDialog.show();
    }

    private void showVehicleManagerWizard(final boolean forceNewRegistration) {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle(forceNewRegistration ? "Add New Fleet Vehicle" : "Configure Vehicle & Taxes");
        builder.setCancelable(true);

        ScrollView scrollWrapper = new ScrollView(this);
        LinearLayout mainContainer = new LinearLayout(this);
        mainContainer.setOrientation(LinearLayout.VERTICAL);
        mainContainer.setPadding(40, 25, 40, 25);
        scrollWrapper.addView(mainContainer);

        final EditText etReg = createDialogEditText(this, "Vehicle Number (e.g. KL07CD1234):", forceNewRegistration ? "" : regNumber, mainContainer);
        final EditText etName = createDialogEditText(this, "Vehicle Name:", forceNewRegistration ? "" : vehicleName, mainContainer);
        final EditText etOdoBase = createDialogEditText(this, "Current Odometer Reading (km):", String.format(Locale.US, "%.1f", vehicleOdoBaseline + getTotalShiftKm()), mainContainer);
        final EditText etFuelCap = createDialogEditText(this, "Tank / Fuel Capacity:", String.valueOf(fuelCapacity), mainContainer);
        final EditText etMaxRange = createDialogEditText(this, "Expected Range per Full Tank (km):", String.valueOf(maxExpectedRangeKm), mainContainer);
        final EditText etFuelRate = createDialogEditText(this, "Fuel / CNG Rate per Unit (₹):", String.valueOf(fuelRatePerUnit), mainContainer);
        final EditText etExShowroom = createDialogEditText(this, "Vehicle Price / Ex-Showroom (₹):", String.valueOf(exShowroomPrice), mainContainer);
        final EditText etRoadTax = createDialogEditText(this, "Annual Road Tax (₹):", String.valueOf(roadTaxAmount), mainContainer);
        final EditText etInsurance = createDialogEditText(this, "Annual Insurance / Taxes (₹):", String.valueOf(insuranceAmount), mainContainer);
        final EditText etPollution = createDialogEditText(this, "Annual Pollution (₹):", String.valueOf(pollutionAmount), mainContainer);
        final EditText etDep = createDialogEditText(this, "Annual Depreciation (%):", String.valueOf(depreciationPercent), mainContainer);
        final EditText etTyreCount = createDialogEditText(this, "Tyre Count:", String.valueOf(tyreCount), mainContainer);
        final EditText etTyrePrice = createDialogEditText(this, "Tyre Price (₹):", String.valueOf(tyreUnitPrice), mainContainer);
        final EditText etTyreLifeKm = createDialogEditText(this, "Tyre Life (km):", String.valueOf(tyreReplacementKm), mainContainer);
        final EditText etDailyGoal = createDialogEditText(this, "Daily Net Income Goal (₹):", String.format(Locale.US, "%.0f", dailyNetIncomeGoal), mainContainer);

        builder.setView(scrollWrapper);
        builder.setPositiveButton("Save Vehicle CSV", (dialog, which) -> {
            String inputReg = etReg.getText().toString().trim().toUpperCase().replaceAll("[^A-Z0-9_-]", "");
            String inputName = etName.getText().toString().trim();
            if (inputReg.isEmpty()) inputReg = "KL01CAB01";
            if (inputName.isEmpty()) inputName = "Fleet Cab";

            if (forceNewRegistration) {
                expenseFleetList.clear();
            }
            regNumber = inputReg;
            vehicleName = inputName;
            vehicleOdoBaseline = parseDoubleSafe(etOdoBase.getText().toString().trim(), vehicleOdoBaseline);
            accumulatedDistanceKm = 0.0;
            dryRunDistanceKm = 0.0;

            fuelCapacity = parseDoubleSafe(etFuelCap.getText().toString().trim(), fuelCapacity);
            maxExpectedRangeKm = parseDoubleSafe(etMaxRange.getText().toString().trim(), maxExpectedRangeKm);
            fuelRatePerUnit = parseDoubleSafe(etFuelRate.getText().toString().trim(), fuelRatePerUnit);
            exShowroomPrice = parseDoubleSafe(etExShowroom.getText().toString().trim(), exShowroomPrice);
            roadTaxAmount = parseDoubleSafe(etRoadTax.getText().toString().trim(), roadTaxAmount);
            insuranceAmount = parseDoubleSafe(etInsurance.getText().toString().trim(), insuranceAmount);
            pollutionAmount = parseDoubleSafe(etPollution.getText().toString().trim(), pollutionAmount);
            depreciationPercent = parseIntSafe(etDep.getText().toString().trim(), depreciationPercent);
            tyreCount = parseIntSafe(etTyreCount.getText().toString().trim(), tyreCount);
            tyreUnitPrice = parseDoubleSafe(etTyrePrice.getText().toString().trim(), tyreUnitPrice);
            tyreReplacementKm = parseDoubleSafe(etTyreLifeKm.getText().toString().trim(), tyreReplacementKm);
            dailyNetIncomeGoal = parseDoubleSafe(etDailyGoal.getText().toString().trim(), dailyNetIncomeGoal);

            if (shiftPrefs != null) shiftPrefs.edit().putString("selectedVehicleReg", regNumber).apply();
            shiftStartFuelValueRs = (fuelCapacity * fuelRatePerUnit) * (estimateCurrentFuelPercentage() / 100.0);
            updateLiveDashboardMetrics();
            persistShiftStateToStorage();
            saveAdvancedProfileToCSV();
            refreshSystemButtonUI();
            logToTerminal("SAVED VEHICLE: " + regNumber);
            Toast.makeText(this, "Saved: " + regNumber, Toast.LENGTH_SHORT).show();
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    private void showExpensesManagerWizard() {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("Fixed Expenses & EMIs (30-Day Split)");

        ScrollView scrollWrapper = new ScrollView(this);
        LinearLayout mainContainer = new LinearLayout(this);
        mainContainer.setOrientation(LinearLayout.VERTICAL);
        mainContainer.setPadding(40, 25, 40, 25);
        scrollWrapper.addView(mainContainer);

        final LinearLayout expenseContainerLayout = new LinearLayout(this);
        expenseContainerLayout.setOrientation(LinearLayout.VERTICAL);
        mainContainer.addView(expenseContainerLayout);

        for (CustomExpense existingExpense : expenseFleetList) {
            addDynamicExpenseRowEntry(this, expenseContainerLayout, existingExpense);
        }

        Button btnAddNewRow = new Button(this);
        btnAddNewRow.setText("+ Add EMI / Fixed Expense Item");
        btnAddNewRow.setBackgroundTintList(ColorStateList.valueOf(0xFF388E3C));
        btnAddNewRow.setTextColor(0xFFFFFFFF);
        btnAddNewRow.setOnClickListener(v -> addDynamicExpenseRowEntry(this, expenseContainerLayout, new CustomExpense("", 0.0, "Monthly")));
        mainContainer.addView(btnAddNewRow);

        builder.setView(scrollWrapper);
        builder.setPositiveButton("Save Expense Changes", (dialog, which) -> {
            ArrayList<CustomExpense> bufferList = new ArrayList<>();
            for (int i = 0; i < expenseContainerLayout.getChildCount(); i++) {
                LinearLayout row = (LinearLayout) expenseContainerLayout.getChildAt(i);
                String n = ((EditText) row.getChildAt(0)).getText().toString().trim();
                String aStr = ((EditText) row.getChildAt(1)).getText().toString().trim();
                String p = ((Spinner) row.getChildAt(2)).getSelectedItem().toString();
                if (!n.isEmpty() && !aStr.isEmpty()) {
                    bufferList.add(new CustomExpense(n, parseDoubleSafe(aStr, 0.0), p));
                }
            }
            expenseFleetList.clear();
            expenseFleetList.addAll(bufferList);
            updateLiveDashboardMetrics();
            persistShiftStateToStorage();
            saveAdvancedProfileToCSV();
            refreshSystemButtonUI();
        });
        builder.setNegativeButton("Close", (dialog, which) -> dialog.dismiss());
        activeDialog = builder.create();
        activeDialog.show();
    }

    private void showPlatformsManagerWizard() {
        dismissActiveDialogSafely();
        AlertDialog.Builder builder = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle("Manage Platforms (Uber, Rapido...)");

        ScrollView scrollWrapper = new ScrollView(this);
        LinearLayout mainContainer = new LinearLayout(this);
        mainContainer.setOrientation(LinearLayout.VERTICAL);
        mainContainer.setPadding(40, 25, 40, 25);
        scrollWrapper.addView(mainContainer);

        final EditText etNewAppInput = createDialogEditText(this, "Add Platform (e.g. UBER, RAPIDO):", "", mainContainer);
        Button btnAddApp = new Button(this);
        btnAddApp.setText("+ Insert New Platform");
        btnAddApp.setBackgroundTintList(ColorStateList.valueOf(0xFF006064));
        btnAddApp.setTextColor(0xFFFFFFFF);
        btnAddApp.setOnClickListener(v -> {
            String appLabel = etNewAppInput.getText().toString().trim().toUpperCase();
            if (!appLabel.isEmpty() && !speechPlatformsList.contains(appLabel)) {
                speechPlatformsList.add(appLabel);
                saveAdvancedProfileToCSV();
                refreshQuickPlatformSpinner();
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

    private void refreshQuickPlatformSpinner() {
        ensureDefaultPlatforms();
        if (spnQuickPlatform == null) return;
        spnQuickPlatform.setAdapter(createWhiteSpinnerAdapter(speechPlatformsList));
    }

    private void addDynamicExpenseRowEntry(Context ctx, LinearLayout container, CustomExpense expenseData) {
        final LinearLayout rowLine = new LinearLayout(ctx);
        rowLine.setOrientation(LinearLayout.HORIZONTAL);
        rowLine.setPadding(0, 8, 0, 8);

        final EditText etNameInput = new EditText(ctx);
        etNameInput.setHint("Label (EMI)");
        etNameInput.setText(expenseData.name);
        etNameInput.setTextColor(0xFFFFFFFF);
        etNameInput.setHintTextColor(0xFFCFD8DC);
        etNameInput.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        rowLine.addView(etNameInput);

        final EditText etAmtInput = new EditText(ctx);
        etAmtInput.setHint("₹");
        etAmtInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        etAmtInput.setText(expenseData.amount <= 0 ? "" : String.valueOf(expenseData.amount));
        etAmtInput.setTextColor(0xFFFFFFFF);
        etAmtInput.setHintTextColor(0xFFCFD8DC);
        etAmtInput.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        rowLine.addView(etAmtInput);

        final Spinner spnPeriodInput = new Spinner(ctx);
        ArrayList<String> opts = new ArrayList<>();
        opts.add("Daily");
        opts.add("Monthly");
        opts.add("Yearly");
        spnPeriodInput.setAdapter(createWhiteSpinnerAdapter(opts));
        for (int i = 0; i < opts.size(); i++) {
            if (opts.get(i).equalsIgnoreCase(expenseData.period)) spnPeriodInput.setSelection(i);
        }
        spnPeriodInput.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f));
        rowLine.addView(spnPeriodInput);

        container.addView(rowLine);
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
        } catch (Exception ignored) {
        }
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

    private void appendTripRecordToCSVFile(String appLabel, double value) {
        if (regNumber.isEmpty()) return;
        File targetFile = new File(getStorageDirectory(), "garuda_yana_" + regNumber + ".csv");
        String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        double liveOdo = vehicleOdoBaseline + getTotalShiftKm();
        String dataLine = "LOG_EVENT," + timestamp + "," + regNumber + "," + appLabel + "," + value + "," + liveOdo + "," + getTotalShiftKm() + "," + getRealTimeRunningCostPerKm() + "
";
        try (FileOutputStream fos = new FileOutputStream(targetFile, true)) {
            fos.write(dataLine.getBytes());
        } catch (Exception ignored) {
        }
    }

    private void recordIdleLocationToCSV(double latitude, double longitude, String categoryHeader) {
        if (regNumber.isEmpty()) return;
        File targetFile = new File(getStorageDirectory(), "garuda_yana_" + regNumber + ".csv");
        String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        String dataLine = categoryHeader + "," + timestamp + "," + latitude + "," + longitude + "," + (vehicleOdoBaseline + getTotalShiftKm()) + "
";
        try (FileOutputStream fos = new FileOutputStream(targetFile, true)) {
            fos.write(dataLine.getBytes());
        } catch (Exception ignored) {
        }
    }

    private void dispatchShareMasterSheet() {
        File targetFile = new File(getStorageDirectory(), "garuda_yana_" + regNumber + ".csv");
        if (!targetFile.exists()) {
            Toast.makeText(this, "No CSV file found.", Toast.LENGTH_SHORT).show();
            return;
        }
        shareSpecificFile(targetFile);
    }

    private void shareSpecificFile(File targetFile) {
        try {
            Uri pathUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", targetFile);
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/csv");
            shareIntent.putExtra(Intent.EXTRA_STREAM, pathUri);
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(shareIntent, "Export GarudaYaana CSV Report"));
        } catch (Exception e) {
            Toast.makeText(this, "CSV stored at: " + targetFile.getAbsolutePath(), Toast.LENGTH_LONG).show();
        }
    }

    private void saveAdvancedProfileToCSV() {
        if (regNumber.isEmpty()) return;
        File targetFile = new File(getStorageDirectory(), "garuda_yana_" + regNumber + ".csv");
        StringBuilder csv = new StringBuilder();
        csv.append("RegNumber,VehicleName,VehicleType,Ownership,FuelCap,FuelType,FuelRate,ExShowroom,VehicleOdoBaseline,MaxRangeKm,BalanceInHand,InsAmt,InsExp,TaxAmt,TaxExp,PolAmt,PolExp,DepPct,BatDate,FuelMarker,AppsList,SerializedExpenses,TyreCount,TyreUnitPrice,TyreLifeKm,DailyNetTarget
");
        csv.append(regNumber).append(",").append(vehicleName).append(",").append(vehicleType).append(",").append(ownership).append(",")
                .append(fuelCapacity).append(",").append(fuelType).append(",").append(fuelRatePerUnit).append(",").append(exShowroomPrice).append(",")
                .append(vehicleOdoBaseline + getTotalShiftKm()).append(",").append(maxExpectedRangeKm).append(",").append(balanceInHandNow).append(",")
                .append(insuranceAmount).append(",").append(insuranceExpiry).append(",").append(roadTaxAmount).append(",").append(roadTaxExpiry).append(",")
                .append(pollutionAmount).append(",").append(pollutionExpiry).append(",").append(depreciationPercent).append(",").append(batteryInstallDate).append(",")
                .append(fuelResetOdoMarker).append(",");
        for (String node : speechPlatformsList) csv.append(node).append(";");
        csv.append(speechPlatformsList.isEmpty() ? "EMPTY," : ",");
        for (CustomExpense exp : expenseFleetList) csv.append(exp.name).append("#").append(exp.amount).append("#").append(exp.period).append("|");
        csv.append(expenseFleetList.isEmpty() ? "EMPTY," : ",");
        csv.append(tyreCount).append(",").append(tyreUnitPrice).append(",").append(tyreReplacementKm).append(",")
                .append(dailyNetIncomeGoal).append("
");

        try (FileOutputStream fos = new FileOutputStream(targetFile, false)) {
            fos.write(csv.toString().getBytes());
        } catch (Exception ignored) {
        }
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
                    fuelCapacity = parseDoubleSafe(tokens[4].trim(), fuelCapacity);
                    fuelType = tokens[5].trim();
                    fuelRatePerUnit = parseDoubleSafe(tokens[6].trim(), fuelRatePerUnit);
                    exShowroomPrice = parseDoubleSafe(tokens[7].trim(), exShowroomPrice);
                    vehicleOdoBaseline = parseDoubleSafe(tokens[8].trim(), vehicleOdoBaseline);
                    maxExpectedRangeKm = parseDoubleSafe(tokens[9].trim(), maxExpectedRangeKm);
                    balanceInHandNow = parseDoubleSafe(tokens[10].trim(), balanceInHandNow);
                    insuranceAmount = parseDoubleSafe(tokens[11].trim(), insuranceAmount);
                    insuranceExpiry = tokens[12].trim();
                    roadTaxAmount = parseDoubleSafe(tokens[13].trim(), roadTaxAmount);
                    roadTaxExpiry = tokens[14].trim();
                    pollutionAmount = parseDoubleSafe(tokens[15].trim(), pollutionAmount);
                    pollutionExpiry = tokens[16].trim();
                    depreciationPercent = parseIntSafe(tokens[17].trim(), depreciationPercent);
                    batteryInstallDate = tokens[18].trim();
                    fuelResetOdoMarker = parseDoubleSafe(tokens[19].trim(), fuelResetOdoMarker);
                    speechPlatformsList.clear();
                    String rawApps = tokens[20].trim();
                    if (!rawApps.equals("EMPTY") && !rawApps.isEmpty()) {
                        for (String node : rawApps.split(";")) {
                            if (!node.trim().isEmpty()) speechPlatformsList.add(node.trim());
                        }
                    }
                    ensureDefaultPlatforms();

                    expenseFleetList.clear();
                    if (tokens.length >= 22) {
                        String rawExpenses = tokens[21].trim();
                        if (!rawExpenses.equals("EMPTY") && !rawExpenses.isEmpty()) {
                            for (String item : rawExpenses.split("\|")) {
                                String[] sub = item.split("#");
                                if (sub.length >= 3) {
                                    expenseFleetList.add(new CustomExpense(sub[0], parseDoubleSafe(sub[1], 0.0), sub[2]));
                                }
                            }
                        }
                    }
                    if (tokens.length >= 25) {
                        tyreCount = parseIntSafe(tokens[22].trim(), tyreCount);
                        tyreUnitPrice = parseDoubleSafe(tokens[23].trim(), tyreUnitPrice);
                        tyreReplacementKm = parseDoubleSafe(tokens[24].trim(), tyreReplacementKm);
                    }
                    if (tokens.length >= 26) {
                        dailyNetIncomeGoal = parseDoubleSafe(tokens[25].trim(), dailyNetIncomeGoal);
                    }
                    if (!regNumber.isEmpty() && shiftPrefs != null) {
                        shiftPrefs.edit().putString("selectedVehicleReg", regNumber).apply();
                    }
                    shiftStartFuelValueRs = (fuelCapacity * fuelRatePerUnit) * (estimateCurrentFuelPercentage() / 100.0);
                    refreshQuickPlatformSpinner();
                    updateLiveDashboardMetrics();
                    refreshSystemButtonUI();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void persistShiftStateToStorage() {
        if (shiftPrefs == null) return;
        try {
            shiftPrefs.edit()
                    .putString("isAppStarted", String.valueOf(isAppStarted))
                    .putString("isTripStarted", String.valueOf(isTripStarted))
                    .putString("accumulatedDistanceKm", String.valueOf(accumulatedDistanceKm))
                    .putString("dryRunDistanceKm", String.valueOf(dryRunDistanceKm))
                    .putString("dailyEarningsSum", String.valueOf(dailyEarningsSum))
                    .putString("dailySpotExpenses", String.valueOf(dailySpotExpenses))
                    .putString("dailyNetIncomeGoal", String.valueOf(dailyNetIncomeGoal))
                    .putString("shiftStartFuelValueRs", String.valueOf(shiftStartFuelValueRs))
                    .putString("currentFuelPercent", String.valueOf(currentFuelPercent))
                    .putString("vehicleOdoBaseline", String.valueOf(vehicleOdoBaseline))
                    .putString("fuelResetOdoMarker", String.valueOf(fuelResetOdoMarker))
                    .putString("totalWaitingTimeMs", String.valueOf(totalWaitingTimeMs))
                    .putString("tripStopTimestamp", String.valueOf(tripStopTimestamp))
                    .putString("terminalLog", tvTerminalLog != null ? tvTerminalLog.getText().toString() : "")
                    .apply();
        } catch (Exception ignored) {
        }
    }

    private void restoreShiftStateFromStorage() {
        if (shiftPrefs == null) return;
        try {
            String appStartedStr = readPrefAsString("isAppStarted", "false").trim().toLowerCase(Locale.US);
            if (!"true".equals(appStartedStr)) return;

            isAppStarted = true;
            String tripStartedStr = readPrefAsString("isTripStarted", "false").trim().toLowerCase(Locale.US);
            isTripStarted = "true".equals(tripStartedStr);

            accumulatedDistanceKm = parseDoubleSafe(readPrefAsString("accumulatedDistanceKm", "0.0"), 0.0);
            dryRunDistanceKm = parseDoubleSafe(readPrefAsString("dryRunDistanceKm", "0.0"), 0.0);
            dailyEarningsSum = parseDoubleSafe(readPrefAsString("dailyEarningsSum", "0.0"), 0.0);
            dailySpotExpenses = parseDoubleSafe(readPrefAsString("dailySpotExpenses", "0.0"), 0.0);
            dailyNetIncomeGoal = parseDoubleSafe(readPrefAsString("dailyNetIncomeGoal", "2000.0"), 2000.0);
            shiftStartFuelValueRs = parseDoubleSafe(readPrefAsString("shiftStartFuelValueRs", "0.0"), 0.0);
            currentFuelPercent = parseDoubleSafe(readPrefAsString("currentFuelPercent", "100.0"), 100.0);
            vehicleOdoBaseline = parseDoubleSafe(readPrefAsString("vehicleOdoBaseline", String.valueOf(vehicleOdoBaseline)), vehicleOdoBaseline);
            fuelResetOdoMarker = parseDoubleSafe(readPrefAsString("fuelResetOdoMarker", String.valueOf(fuelResetOdoMarker)), fuelResetOdoMarker);
            totalWaitingTimeMs = parseLongSafe(readPrefAsString("totalWaitingTimeMs", "0"), 0L);
            tripStopTimestamp = parseLongSafe(readPrefAsString("tripStopTimestamp", "0"), 0L);

            String savedLog = readPrefAsString("terminalLog", "");
            if (!savedLog.isEmpty() && tvTerminalLog != null) {
                tvTerminalLog.setTextColor(0xFFFFFFFF);
                tvTerminalLog.setText(savedLog);
            }
        } catch (Exception ignored) {
            clearPersistedShiftState();
        }
    }

    private void clearPersistedShiftState() {
        if (shiftPrefs == null) return;
        try {
            shiftPrefs.edit()
                    .putString("isAppStarted", "false")
                    .putString("isTripStarted", "false")
                    .putString("accumulatedDistanceKm", "0.0")
                    .putString("dryRunDistanceKm", "0.0")
                    .putString("dailyEarningsSum", "0.0")
                    .putString("dailySpotExpenses", "0.0")
                    .putString("totalWaitingTimeMs", "0")
                    .putString("tripStopTimestamp", "0")
                    .apply();
        } catch (Exception ignored) {
        }
    }

    private String readPrefAsString(String key, String fallback) {
        try {
            if (shiftPrefs == null || shiftPrefs.getAll() == null) return fallback;
            Object val = shiftPrefs.getAll().get(key);
            return val != null ? String.valueOf(val) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private int parseIntSafe(String val, int fallback) {
        try {
            if (val == null || val.trim().isEmpty()) return fallback;
            return (int) Double.parseDouble(val.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private long parseLongSafe(String val, long fallback) {
        try {
            if (val == null || val.trim().isEmpty()) return fallback;
            return (long) Double.parseDouble(val.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private double parseDoubleSafe(String val, double fallback) {
        try {
            if (val == null || val.trim().isEmpty()) return fallback;
            return Double.parseDouble(val.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private void startTripSequence() {
        isTripStarted = true;
        if (tripStopTimestamp > 0) {
            totalWaitingTimeMs += (System.currentTimeMillis() - tripStopTimestamp);
            updateWaitingTimeDisplayField();
        }
        persistShiftStateToStorage();
        logToTerminal("TRIP START");
        refreshSystemButtonUI();
        if (!MODE_CLIENT.equals(currentAppMode)) {
            resumeActiveTripListener();
        }
    }

    private void resumeActiveTripListener() {
        if (MODE_CLIENT.equals(currentAppMode)) return;
        try {
            if (locationManager != null && locationListener != null) {
                locationManager.removeUpdates(locationListener);
            }
            locationListener = new LocationListener() {
                @Override public void onLocationChanged(@NonNull Location location) { processLiveLocationTelemetry(location, true); }
                @Override public void onProviderDisabled(@NonNull String p) {}
                @Override public void onProviderEnabled(@NonNull String p) {}
            };
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && locationManager != null) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2500, 5, locationListener);
            }
        } catch (Exception ignored) {
        }
    }

    private void stopGPSTrackingEngine() {
        isTripStarted = false;
        tripStopTimestamp = System.currentTimeMillis();
        if (locationManager != null && locationListener != null) {
            locationManager.removeUpdates(locationListener);
        }
        persistShiftStateToStorage();
        logToTerminal("TRIP STOP");
        refreshSystemButtonUI();
        saveAdvancedProfileToCSV();
    }

    private void startIdlePassiveTrackingEngine() {
        if (MODE_CLIENT.equals(currentAppMode)) return;
        try {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && locationManager != null) {
                locationManager.removeUpdates(passiveIdleListener);
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 4000, 5, passiveIdleListener);
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 8000, 10, passiveIdleListener);
            }
        } catch (Exception ignored) {
        }
    }

    private void stopIdlePassiveTrackingEngine() {
        try {
            if (locationManager != null) {
                locationManager.removeUpdates(passiveIdleListener);
            }
        } catch (Exception ignored) {
        }
    }

    private final LocationListener passiveIdleListener = new LocationListener() {
        @Override public void onLocationChanged(@NonNull Location loc) { processLiveLocationTelemetry(loc, false); }
        @Override public void onProviderDisabled(@NonNull String p) {}
        @Override public void onProviderEnabled(@NonNull String p) {}
    };

    private void processLiveLocationTelemetry(Location location, boolean isInsideActiveTrip) {
        try {
            if (!isAppStarted || location == null) return;
            if (!isInsideActiveTrip && isTripStarted) return;

            double lat = location.getLatitude();
            double lon = location.getLongitude();
            String locStamp = String.format(Locale.US, "%.4f,%.4f", lat, lon);
            String srcTag = MODE_CLIENT.equals(currentAppMode) ? "BT-GPS: " : "GPS: ";

            if (tvGpsNavStatus != null) {
                tvGpsNavStatus.setTextColor(0xFF00E676);
                tvGpsNavStatus.setText(srcTag + locStamp + (isInsideActiveTrip ? " [TRIP]" : " [IDLE]"));
            }

            if (previousLocation != null) {
                double deltaMeters = location.distanceTo(previousLocation);
                double deltaKm = deltaMeters / 1000.0;
                if (deltaMeters >= 5.0 && deltaKm <= 25.0) {
                    if (isInsideActiveTrip) accumulatedDistanceKm += deltaKm;
                    else dryRunDistanceKm += deltaKm;
                    previousLocation = location;

                    appendTripRecordToCSVFile(isInsideActiveTrip ? "ODO_TRIP_STEP" : "ODO_IDLE_STEP", deltaKm);
                    saveAdvancedProfileToCSV();
                    updateLiveDashboardMetrics();
                    persistShiftStateToStorage();
                    logToTerminal((isInsideActiveTrip ? "TR:" : "DR:") + locStamp + " +" + String.format(Locale.US, "%.2f", deltaKm) + "km");
                }
            } else {
                previousLocation = location;
                logToTerminal(srcTag + locStamp);
            }

            if (lastIdleRecordedLocation == null) {
                lastIdleRecordedLocation = location;
                lastMoveTimestamp = System.currentTimeMillis();
            } else {
                if (location.distanceTo(lastIdleRecordedLocation) > 12) {
                    lastIdleRecordedLocation = location;
                    lastMoveTimestamp = System.currentTimeMillis();
                } else {
                    long idleDelta = System.currentTimeMillis() - lastMoveTimestamp;
                    if (idleDelta >= 60000) {
                        totalWaitingTimeMs += idleDelta;
                        updateWaitingTimeDisplayField();
                        persistShiftStateToStorage();
                        recordIdleLocationToCSV(lat, lon, isInsideActiveTrip ? "DURING_TRIP_IDLE" : "WITHOUT_TRIP_IDLE");
                        logToTerminal("IDL:" + locStamp);
                        lastMoveTimestamp = System.currentTimeMillis();
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void updateWaitingTimeDisplayField() {
        if (tvWaitTime == null) return;
        tvWaitTime.setTextColor(0xFFFFFFFF);
        long min = (totalWaitingTimeMs / 1000) / 60;
        tvWaitTime.setText("Idle: " + (min / 60) + "H " + (min % 60) + "M");
    }

    private void refreshSystemButtonUI() {
        try {
            if (btnAppToggle != null && btnTripToggle != null) {
                btnAppToggle.setTextColor(0xFFFFFFFF);
                btnTripToggle.setTextColor(0xFFFFFFFF);

                if (MODE_GPS_SENDER.equals(currentAppMode)) {
                    btnAppToggle.setText(isBtRunning ? "Stop GPS Sender" : "Start GPS Sender");
                    btnAppToggle.setBackgroundTintList(ColorStateList.valueOf(isBtRunning ? 0xFFCC0000 : 0xFF1565C0));
                    btnTripToggle.setEnabled(false);
                    btnTripToggle.setAlpha(0.4f);
                    btnTripToggle.setText("SENDER MODE");
                } else if (isAppStarted) {
                    btnAppToggle.setText("App Stop");
                    btnAppToggle.setBackgroundTintList(ColorStateList.valueOf(0xFFCC0000));
                    btnTripToggle.setEnabled(true);
                    btnTripToggle.setAlpha(1.0f);
                } else {
                    btnAppToggle.setText("App Start");
                    btnAppToggle.setBackgroundTintList(ColorStateList.valueOf(0xFF008800));
                    btnTripToggle.setEnabled(false);
                    btnTripToggle.setAlpha(0.4f);
                }

                if (!MODE_GPS_SENDER.equals(currentAppMode)) {
                    if (isTripStarted) {
                        btnTripToggle.setText("TRIP STOP");
                        btnTripToggle.setBackgroundTintList(ColorStateList.valueOf(0xFFFF3300));
                    } else {
                        btnTripToggle.setText("TRIP START");
                        btnTripToggle.setBackgroundTintList(ColorStateList.valueOf(0xFFFF8C00));
                    }
                }
            }
            if (tvVehicleStatus != null) {
                String modeTag = MODE_CLIENT.equals(currentAppMode) ? " [BT-CLIENT]"
                        : (MODE_GPS_SENDER.equals(currentAppMode) ? " [GPS-SENDER]" : "");
                String label = !regNumber.isEmpty() ? ("LIVE METER | " + regNumber + modeTag) : ("GARUDAYAANA" + modeTag);
                tvVehicleStatus.setText(label);
                tvVehicleStatus.setTextColor((isAppStarted || isBtRunning) ? 0xFF00E676 : 0xFFFFFFFF);
            }
        } catch (Exception ignored) {
        }
    }

    private void logToTerminal(String message) {
        try {
            if (tvTerminalLog == null) return;
            tvTerminalLog.setTextColor(0xFFFFFFFF);
            String timestamp = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
            tvTerminalLog.append(timestamp + " " + message + "\n");
            if (svTerminal != null) {
                svTerminal.post(() -> svTerminal.fullScroll(View.FOCUS_DOWN));
            }
        } catch (Exception ignored) {
        }
    }

    private EditText createDialogEditText(Context ctx, String labelText, String text, LinearLayout container) {
        TextView tvLabel = new TextView(ctx);
        tvLabel.setText(labelText);
        tvLabel.setTextColor(0xFFFFFFFF);
        tvLabel.setPadding(10, 12, 10, 2);
        container.addView(tvLabel);
        EditText et = new EditText(ctx);
        et.setText(text);
        et.setTextColor(0xFFFFFFFF);
        et.setHintTextColor(0xFFCFD8DC);
        container.addView(et);
        return et;
    }

    @Override
    protected void onDestroy() {
        dismissActiveDialogSafely();
        stopBtDiscoverySafely();
        stopAllLocationAndBtEngines();
        super.onDestroy();
    }
}
