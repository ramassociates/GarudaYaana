package com.example.tripoverlay;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_OVERLAY_PERMISSION = 1001;

    // Rate thresholds (per km)
    private static final double THRESHOLD_GREEN = 22.0;
    private static final double THRESHOLD_BLUE = 18.0;
    private static final double THRESHOLD_YELLOW = 14.0;

    // Colors
    private static final int COLOR_GREEN = Color.parseColor("#16A34A");
    private static final int COLOR_BLUE = Color.parseColor("#2563EB");
    private static final int COLOR_YELLOW = Color.parseColor("#EAB308");
    private static final int COLOR_RED = Color.parseColor("#DC2626");
    private static final int COLOR_NEUTRAL = Color.parseColor("#334155");

    private EditText etFare;
    private EditText etDistance;
    private RadioGroup rgPlatform;
    private TextView tvRatePreview;
    private TextView tvTierPreview;
    private View viewPreviewBanner;
    private Button btnToggleOverlay;

    private WindowManager windowManager;
    private View overlayView;
    private WindowManager.LayoutParams overlayParams;
    private boolean isOverlayShowing = false;
    private ValueAnimator colorAnimator;

    private double currentRate = 0.0;
    private int currentColor = COLOR_NEUTRAL;
    private String currentTierLabel = "WAITING FOR TRIP";
    private String currentPlatform = "Kerala Savari";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildUi();
        bindListeners();
        recalculateRate();
    }

    private void buildUi() {
        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.parseColor("#0F172A"));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Trip Rate Overlay Controller");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(20f);
        tvTitle.setPadding(0, 0, 0, dp(12));
        root.addView(tvTitle);

        // Live preview banner inside MainActivity
        viewPreviewBanner = new View(this);
        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        bannerLp.setMargins(0, 0, 0, dp(12));
        viewPreviewBanner.setLayoutParams(bannerLp);
        viewPreviewBanner.setBackgroundColor(COLOR_NEUTRAL);
        root.addView(viewPreviewBanner);

        tvRatePreview = new TextView(this);
        tvRatePreview.setText("₹0.00 / km");
        tvRatePreview.setTextColor(Color.WHITE);
        tvRatePreview.setTextSize(24f);
        root.addView(tvRatePreview);

        tvTierPreview = new TextView(this);
        tvTierPreview.setText("Enter fare and distance");
        tvTierPreview.setTextColor(Color.parseColor("#CBD5E1"));
        tvTierPreview.setTextSize(14f);
        tvTierPreview.setPadding(0, 0, 0, dp(16));
        root.addView(tvTierPreview);

        // Platform selector (Kerala Savari, Uber, Rapido)
        TextView tvPlatformLabel = new TextView(this);
        tvPlatformLabel.setText("Platform");
        tvPlatformLabel.setTextColor(Color.parseColor("#94A3B8"));
        tvPlatformLabel.setTextSize(13f);
        root.addView(tvPlatformLabel);

        rgPlatform = new RadioGroup(this);
        rgPlatform.setOrientation(RadioGroup.HORIZONTAL);
        String[] platforms = {"Kerala Savari", "Uber", "Rapido"};
        for (int i = 0; i < platforms.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(platforms[i]);
            rb.setTextColor(Color.WHITE);
            rb.setPadding(dp(4), dp(8), dp(12), dp(8));
            rgPlatform.addView(rb);
            if (i == 0) {
                rb.setChecked(true);
            }
        }
        LinearLayout.LayoutParams rgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rgLp.setMargins(0, 0, 0, dp(12));
        root.addView(rgPlatform, rgLp);

        // Fare input
        TextView tvFareLabel = new TextView(this);
        tvFareLabel.setText("Total Trip Amount (₹)");
        tvFareLabel.setTextColor(Color.parseColor("#94A3B8"));
        tvFareLabel.setTextSize(13f);
        root.addView(tvFareLabel);

        etFare = new EditText(this);
        etFare.setHint("e.g., 220");
        etFare.setHintTextColor(Color.parseColor("#64748B"));
        etFare.setTextColor(Color.WHITE);
        etFare.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        LinearLayout.LayoutParams fareLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        fareLp.setMargins(0, dp(4), 0, dp(12));
        root.addView(etFare, fareLp);

        // Distance input
        TextView tvDistLabel = new TextView(this);
        tvDistLabel.setText("Total Distance (km)");
        tvDistLabel.setTextColor(Color.parseColor("#94A3B8"));
        tvDistLabel.setTextSize(13f);
        root.addView(tvDistLabel);

        etDistance = new EditText(this);
        etDistance.setHint("e.g., 10");
        etDistance.setHintTextColor(Color.parseColor("#64748B"));
        etDistance.setTextColor(Color.WHITE);
        etDistance.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        LinearLayout.LayoutParams distLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        distLp.setMargins(0, dp(4), 0, dp(20));
        root.addView(etDistance, distLp);

        // Toggle persistent top overlay button
        btnToggleOverlay = new Button(this);
        btnToggleOverlay.setText("Show Top Overlay");
        btnToggleOverlay.setBackgroundColor(COLOR_BLUE);
        btnToggleOverlay.setTextColor(Color.WHITE);
        root.addView(btnToggleOverlay);

        // Quick preset test buttons for rapid field checks
        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams presetRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        presetRowLp.setMargins(0, dp(12), 0, 0);

        addPresetButton(presetRow, "Green (₹240/10km)", "240", "10");
        addPresetButton(presetRow, "Blue (₹190/10km)", "190", "10");
        addPresetButton(presetRow, "Yellow (₹150/10km)", "150", "10");
        addPresetButton(presetRow, "Red (₹110/10km)", "110", "10");
        root.addView(presetRow, presetRowLp);

        setContentView(root);
    }

    private void addPresetButton(LinearLayout parent, String label, String fare, String km) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(10f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            etFare.setText(fare);
            etDistance.setText(km);
            recalculateRate();
        });
        parent.addView(b);
    }

    private void bindListeners() {
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                recalculateRate();
            }

            @Override
            public void afterTextChanged(Editable s) { }
        };

        etFare.addTextChangedListener(watcher);
        etDistance.addTextChangedListener(watcher);

        rgPlatform.setOnCheckedChangeListener((group, checkedId) -> {
            RadioButton selected = findViewById(checkedId);
            if (selected != null) {
                currentPlatform = selected.getText().toString();
                updateOverlayText();
            }
        });

        btnToggleOverlay.setOnClickListener(v -> {
            if (isOverlayShowing) {
                hideOverlay();
            } else {
                ensureOverlayPermissionAndShow();
            }
        });
    }

    private void recalculateRate() {
        String fareStr = etFare.getText().toString().trim();
        String distStr = etDistance.getText().toString().trim();

        double fare = parsePositiveDouble(fareStr);
        double distance = parsePositiveDouble(distStr);

        if (fare > 0 && distance > 0) {
            currentRate = fare / distance;
            if (currentRate >= THRESHOLD_GREEN) {
                currentColor = COLOR_GREEN;
                currentTierLabel = "HIGH (≥ ₹22/km)";
            } else if (currentRate >= THRESHOLD_BLUE) {
                currentColor = COLOR_BLUE;
                currentTierLabel = "GOOD (₹18–21.9/km)";
            } else if (currentRate >= THRESHOLD_YELLOW) {
                currentColor = COLOR_YELLOW;
                currentTierLabel = "FAIR (₹14–17.9/km)";
            } else {
                currentColor = COLOR_RED;
                currentTierLabel = "LOW (< ₹14/km)";
            }

            String formattedRate = String.format(Locale.US, "₹%.2f / km", currentRate);
            tvRatePreview.setText(formattedRate);
            tvTierPreview.setText(currentPlatform + " • " + currentTierLabel);
        } else {
            currentRate = 0.0;
            currentColor = COLOR_NEUTRAL;
            currentTierLabel = "WAITING FOR TRIP";
            tvRatePreview.setText("₹0.00 / km");
            tvTierPreview.setText(currentPlatform + " • Enter valid fare & distance");
        }

        viewPreviewBanner.setBackgroundColor(currentColor);
        applyOverlayColor(currentColor);
        updateOverlayText();
    }

    private double parsePositiveDouble(String value) {
        if (value == null || value.isEmpty()) {
            return -1.0;
        }
        try {
            double d = Double.parseDouble(value);
            return Double.isFinite(d) ? d : -1.0;
        } catch (NumberFormatException e) {
            return -1.0;
        }
    }

    private void ensureOverlayPermissionAndShow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant 'Display over other apps' permission", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
            return;
        }
        showTopOverlay();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
                showTopOverlay();
            } else {
                Toast.makeText(this, "Overlay permission is required for top bar", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showTopOverlay() {
        if (isOverlayShowing) {
            updateOverlayText();
            applyOverlayColor(currentColor);
            return;
        }

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(6), dp(12), dp(6));
        bar.setBackgroundColor(currentColor);

        TextView tvOverlayMain = new TextView(this);
        tvOverlayMain.setTag("OVERLAY_MAIN");
        tvOverlayMain.setTextColor(currentColor == COLOR_YELLOW ? Color.BLACK : Color.WHITE);
        tvOverlayMain.setTextSize(14f);
        tvOverlayMain.setTypeface(tvOverlayMain.getTypeface(), android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams mainLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvOverlayMain.setLayoutParams(mainLp);
        bar.addView(tvOverlayMain);

        TextView tvClose = new TextView(this);
        tvClose.setText("✕");
        tvClose.setTextColor(currentColor == COLOR_YELLOW ? Color.BLACK : Color.WHITE);
        tvClose.setTextSize(15f);
        tvClose.setPadding(dp(10), dp(2), dp(4), dp(2));
        tvClose.setOnClickListener(v -> hideOverlay());
        bar.addView(tvClose);

        int layoutFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        // FLAG_NOT_FOCUSABLE + FLAG_NOT_TOUCH_MODAL lets taps pass through surrounding screen
        // while keeping the compact top bar responsive
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

        overlayParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                flags,
                PixelFormat.TRANSLUCENT
        );
        overlayParams.gravity = Gravity.TOP | Gravity.START;
        overlayParams.x = 0;
        overlayParams.y = 0;

        enableVerticalDrag(bar);

        overlayView = bar;
        windowManager.addView(overlayView, overlayParams);
        isOverlayShowing = true;
        btnToggleOverlay.setText("Hide Top Overlay");
        btnToggleOverlay.setBackgroundColor(COLOR_RED);
        updateOverlayText();
    }

    private void enableVerticalDrag(View target) {
        target.setOnTouchListener(new View.OnTouchListener() {
            private float initialTouchY;
            private int initialY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (!isOverlayShowing || overlayParams == null) {
                    return false;
                }
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialY = overlayParams.y;
                        initialTouchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int deltaY = (int) (event.getRawY() - initialTouchY);
                        if (Math.abs(deltaY) > dp(4)) {
                            moved = true;
                        }
                        overlayParams.y = Math.max(0, initialY + deltaY);
                        windowManager.updateViewLayout(overlayView, overlayParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            v.performClick();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void updateOverlayText() {
        if (!isOverlayShowing || overlayView == null) {
            return;
        }
        TextView tvMain = overlayView.findViewWithTag("OVERLAY_MAIN");
        if (tvMain != null) {
            if (currentRate > 0) {
                tvMain.setText(String.format(Locale.US, "%s • ₹%.2f/km • %s",
                        currentPlatform, currentRate, currentTierLabel));
            } else {
                tvMain.setText(currentPlatform + " • READY");
            }
            int textColor = (currentColor == COLOR_YELLOW) ? Color.BLACK : Color.WHITE;
            tvMain.setTextColor(textColor);
        }
    }

    private void applyOverlayColor(int targetColor) {
        if (!isOverlayShowing || overlayView == null) {
            return;
        }
        if (colorAnimator != null && colorAnimator.isRunning()) {
            colorAnimator.cancel();
        }
        int startColor = currentColor;
        colorAnimator = ValueAnimator.ofObject(new ArgbEvaluator(), startColor, targetColor);
        colorAnimator.setDuration(180);
        colorAnimator.addUpdateListener(animator -> {
            if (overlayView != null && isOverlayShowing) {
                int animatedColor = (int) animator.getAnimatedValue();
                overlayView.setBackgroundColor(animatedColor);
                TextView tvMain = overlayView.findViewWithTag("OVERLAY_MAIN");
                if (tvMain != null) {
                    tvMain.setTextColor(animatedColor == COLOR_YELLOW ? Color.BLACK : Color.WHITE);
                }
            }
        });
        colorAnimator.start();
    }

    private void hideOverlay() {
        if (colorAnimator != null) {
            colorAnimator.cancel();
        }
        if (isOverlayShowing && overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (IllegalArgumentException ignored) {
            }
        }
        overlayView = null;
        isOverlayShowing = false;
        if (btnToggleOverlay != null) {
            btnToggleOverlay.setText("Show Top Overlay");
            btnToggleOverlay.setBackgroundColor(COLOR_BLUE);
        }
    }

    @Override
    protected void onDestroy() {
        hideOverlay();
        super.onDestroy();
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }
}
