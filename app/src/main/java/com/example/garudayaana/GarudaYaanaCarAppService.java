package com.example.garudayaana;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.model.Action;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.car.app.validation.HostValidator;

import java.util.Locale;

public class GarudaYaanaCarAppService extends CarAppService {

    private static final String PREFS_NAME = "GarudaYaanaFleetPrefsV4";

    @NonNull
    @Override
    public HostValidator createHostValidator() {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR;
    }

    @NonNull
    @Override
    public Session onCreateSession() {
        return new Session() {
            @NonNull
            @Override
            public Screen onCreateScreen(@NonNull Intent intent) {
                return new GarudaYaanaDashboardScreen(getCarContext());
            }
        };
    }

    public static class GarudaYaanaDashboardScreen extends Screen {

        public GarudaYaanaDashboardScreen(@NonNull CarContext carContext) {
            super(carContext);
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            SharedPreferences prefs = getCarContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

            boolean isAppStarted = "true".equalsIgnoreCase(prefs.getString("isAppStarted", "false"));
            boolean isTripStarted = "true".equalsIgnoreCase(prefs.getString("isTripStarted", "false"));
            double accKm = parseDouble(prefs.getString("accumulatedDistanceKm", "0.0"), 0.0);
            double dryKm = parseDouble(prefs.getString("dryRunDistanceKm", "0.0"), 0.0);
            double shiftKm = accKm + dryKm;
            double earnings = parseDouble(prefs.getString("dailyEarningsSum", "0.0"), 0.0);
            double spotExp = parseDouble(prefs.getString("dailySpotExpenses", "0.0"), 0.0);
            double odoBase = parseDouble(prefs.getString("vehicleOdoBaseline", "45000.0"), 45000.0);
            double liveOdo = odoBase + shiftKm;

            double estRunCostPerKm = (shiftKm > 0.5) ? ((spotExp + (shiftKm * 4.5)) / shiftKm) : 12.0;

            ItemList.Builder listBuilder = new ItemList.Builder();

            listBuilder.addItem(new Row.Builder()
                    .setTitle(String.format(Locale.US, "Running Cost: ₹%.2f / km", estRunCostPerKm))
                    .addText(String.format(Locale.US, "Today Expense: ₹%.0f | Income: ₹%.0f", spotExp, earnings))
                    .build());

            listBuilder.addItem(new Row.Builder()
                    .setTitle(String.format(Locale.US, "Km Read: %.1f km", shiftKm))
                    .addText(String.format(Locale.US, "Live Odo: %.1f km", liveOdo))
                    .build());

            listBuilder.addItem(new Row.Builder()
                    .setTitle(isAppStarted ? "Shift Status: ACTIVE" : "Shift Status: STOPPED")
                    .addText(isTripStarted ? "Trip Mode: ON TRIP" : "Trip Mode: IDLE / STANDING")
                    .setOnClickListener(this::invalidate)
                    .build());

            return new ListTemplate.Builder()
                    .setTitle("GarudaYaana Meter")
                    .setHeaderAction(Action.APP_ICON)
                    .setSingleList(listBuilder.build())
                    .build();
        }

        private double parseDouble(String raw, double fallback) {
            try {
                if (raw == null || raw.trim().isEmpty()) return fallback;
                return Double.parseDouble(raw.trim());
            } catch (Exception e) {
                return fallback;
            }
        }
    }
}
