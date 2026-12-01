package com.example.tripoverlay;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.TextView;

public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        TextView tv = new TextView(this);
        tv.setText("App Opened OK");
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(22f);
        tv.setBackgroundColor(Color.parseColor("#0F172A"));
        tv.setPadding(40, 80, 40, 40);

        setContentView(tv);
    }
}