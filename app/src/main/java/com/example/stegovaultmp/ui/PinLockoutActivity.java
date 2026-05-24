package com.example.stegovaultmp.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.utils.SettingsManager;

public class PinLockoutActivity extends BaseSecureActivity {

    private SwitchCompat switchPinLockoutEnabled;
    private Spinner spinnerAttempts;
    private TextView tvLockoutStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pin_lockout);

        Toolbar toolbar = findViewById(R.id.toolbarPinLockout);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            }
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        switchPinLockoutEnabled = findViewById(R.id.switchPinLockoutEnabled);
        spinnerAttempts = findViewById(R.id.spinnerLockoutAttempts);
        tvLockoutStatus = findViewById(R.id.tvLockoutStatus);

        setupAttemptsSpinner();
        bindCurrentSettings();
    }

    private void setupAttemptsSpinner() {
        String[] values = new String[10];
        for (int i = 1; i <= 10; i++) {
            values[i - 1] = String.valueOf(i);
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                values
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerAttempts.setAdapter(adapter);

        spinnerAttempts.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int selectedAttempts = position + 1;
                SettingsManager.setPinLockoutMaxAttempts(PinLockoutActivity.this, selectedAttempts);
                updateStatus();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // no-op
            }
        });
    }

    private void bindCurrentSettings() {
        boolean enabled = SettingsManager.isPinLockoutEnabled(this);
        int maxAttempts = SettingsManager.getPinLockoutMaxAttempts(this);

        switchPinLockoutEnabled.setChecked(enabled);
        spinnerAttempts.setSelection(maxAttempts - 1, false);
        spinnerAttempts.setEnabled(enabled);
        switchPinLockoutEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            SettingsManager.setPinLockoutEnabled(this, isChecked);
            spinnerAttempts.setEnabled(isChecked);
            updateStatus();
        });

        updateStatus();
    }

    private void updateStatus() {
        boolean enabled = SettingsManager.isPinLockoutEnabled(this);
        int attempts = SettingsManager.getPinLockoutMaxAttempts(this);
        if (enabled) {
            tvLockoutStatus.setText("Enabled. Calculator locks for 30 seconds after " + attempts + " wrong PIN attempts.");
        } else {
            tvLockoutStatus.setText("Disabled. Calculator will not lock on wrong PIN attempts.");
        }
    }
}
