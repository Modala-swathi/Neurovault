package com.example.stegovaultmp.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.example.stegovaultmp.utils.SettingsManager;

import java.util.Random;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class SetupActivity extends BaseSecureActivity {

    private TextInputEditText etRealPin;
    private TextInputEditText etFakePin;

    private TextView tvStrength;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout layout = new LinearLayout(this);

        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(60, 120, 60, 60);
        layout.setGravity(Gravity.CENTER);

        TextView title = new TextView(this);

        title.setText("Setup Vault");
        title.setTextSize(28);

        // =========================
        // REAL PIN FIELD
        // =========================

        TextInputLayout realPinLayout =
                new TextInputLayout(this);

        realPinLayout.setHint("Real Vault PIN");

        realPinLayout.setEndIconMode(
                TextInputLayout.END_ICON_PASSWORD_TOGGLE
        );

        etRealPin =
                new TextInputEditText(this);

        etRealPin.setInputType(
                InputType.TYPE_CLASS_NUMBER
                        | InputType.TYPE_NUMBER_VARIATION_PASSWORD
        );

        realPinLayout.addView(etRealPin);

        // =========================
        // FAKE PIN FIELD
        // =========================

        TextInputLayout fakePinLayout =
                new TextInputLayout(this);

        fakePinLayout.setHint("Fake Vault PIN");

        fakePinLayout.setEndIconMode(
                TextInputLayout.END_ICON_PASSWORD_TOGGLE
        );

        etFakePin =
                new TextInputEditText(this);

        etFakePin.setInputType(
                InputType.TYPE_CLASS_NUMBER
                        | InputType.TYPE_NUMBER_VARIATION_PASSWORD
        );

        fakePinLayout.addView(etFakePin);

        // =========================
        // STRENGTH TEXT
        // =========================

        tvStrength = new TextView(this);

        tvStrength.setText("PIN Strength");

        // =========================
        // GENERATE BUTTON
        // =========================

        Button btnGenerate = new Button(this);

        btnGenerate.setText("Generate Secure PIN");

        // =========================
        // COPY BUTTON
        // =========================

        Button btnCopy = new Button(this);

        btnCopy.setText("Copy Real PIN");

        // =========================
        // SAVE BUTTON
        // =========================

        Button btnSave = new Button(this);

        btnSave.setText("Continue");

        // =========================
        // BUTTON ACTIONS
        // =========================

        btnGenerate.setOnClickListener(v -> generateSecurePin());

        btnCopy.setOnClickListener(v -> copyPin());

        btnSave.setOnClickListener(v -> savePins());

        // =========================
        // ADD VIEWS
        // =========================

        layout.addView(title);

        layout.addView(realPinLayout);

        layout.addView(tvStrength);

        layout.addView(btnGenerate);

        layout.addView(btnCopy);

        layout.addView(fakePinLayout);

        layout.addView(btnSave);

        setContentView(layout);
    }

    private void generateSecurePin() {

        Random random = new Random();

        String pin =
                String.valueOf(100000 + random.nextInt(900000));

        etRealPin.setText(pin);

        updateStrength(pin);

        Toast.makeText(
                this,
                "Secure PIN Generated",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void copyPin() {

        String pin =
                etRealPin.getText().toString().trim();

        if (pin.isEmpty()) {

            Toast.makeText(
                    this,
                    "No PIN to copy",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        ClipboardManager clipboard =
                (ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);

        ClipData clip =
                ClipData.newPlainText("PIN", pin);

        clipboard.setPrimaryClip(clip);

        Toast.makeText(
                this,
                "PIN Copied",
                Toast.LENGTH_SHORT
        ).show();

        // Auto clear clipboard after 15 sec
        new Handler().postDelayed(() -> {

            ClipData empty =
                    ClipData.newPlainText("", "");

            clipboard.setPrimaryClip(empty);

        }, 15000);
    }

    private boolean isWeakPin(String pin) {

        return pin.equals("1234")
                || pin.equals("0000")
                || pin.equals("1111")
                || pin.equals("2222")
                || pin.equals("9999")
                || pin.equals("1212")
                || pin.equals("4321")
                || pin.equals("123456")
                || pin.equals("654321");
    }

    private void updateStrength(String pin) {

        if (isWeakPin(pin)) {

            tvStrength.setText("Strength: Weak");

        } else if (pin.length() >= 6) {

            tvStrength.setText("Strength: Strong");

        } else {

            tvStrength.setText("Strength: Medium");
        }
    }

    private void savePins() {

        String realPin =
                etRealPin.getText().toString().trim();

        String fakePin =
                etFakePin.getText().toString().trim();

        updateStrength(realPin);

        if (realPin.length() < 4
                || fakePin.length() < 4) {

            Toast.makeText(
                    this,
                    "PIN must be at least 4 digits",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (realPin.equals(fakePin)) {

            Toast.makeText(
                    this,
                    "PINs must be different",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (isWeakPin(realPin)) {

            Toast.makeText(
                    this,
                    "Weak PIN detected",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        SettingsManager.savePins(
                this,
                realPin,
                fakePin
        );

        Toast.makeText(
                this,
                "Setup Complete",
                Toast.LENGTH_SHORT
        ).show();

        Intent intent =
                new Intent(
                        SetupActivity.this,
                        MainActivity.class
                );

        startActivity(intent);

        finish();
    }
}