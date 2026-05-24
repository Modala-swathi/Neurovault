package com.example.stegovaultmp.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.utils.AuditLogger;
import com.example.stegovaultmp.utils.SettingsManager;

import android.content.Intent;
import android.graphics.Color;
import android.os.CountDownTimer;
import java.util.Stack;
import java.text.DecimalFormat;
public class MainActivity extends BaseSecureActivity {

    private TextView tvDisplay;
    private String currentInput;
    private static final int MAX_DISPLAY_LENGTH = 20;
    private int failedPinAttempts = 0;
    private long lockEndTime = 0;
    private boolean lockMessageShown = false;
    private CountDownTimer countDownTimer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvDisplay = findViewById(R.id.tvDisplay);
        GridLayout grid = findViewById(R.id.gridLayout);

        // Audit log
        AuditLogger.log(this, "Opened Calculator Lock Screen");

        currentInput = tvDisplay.getText().toString().trim();

        if (currentInput.isEmpty()) {
            currentInput = "0";
            tvDisplay.setText("0");
        }

        int count = grid.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = grid.getChildAt(i);

            if (child instanceof Button) {
                Button button = (Button) child;

                button.setOnClickListener(v ->
                        handleInput(button.getText().toString())
                );
            }
        }
    }

    private void handleInput(String input) {
        if (System.currentTimeMillis() < lockEndTime) {



            return;
        }

        if (input.equals("C")) {

            currentInput = "0";

        } else if (input.equals("=")) {

            if (currentInput.equals(
                    SettingsManager.getRealPin(this)
            )) {

                failedPinAttempts = 0;
                checkBiometricBeforeVault(true);
                return;

            } else if (currentInput.equals(
                    SettingsManager.getFakePin(this)
            )) {

                failedPinAttempts = 0;
                checkBiometricBeforeVault(false);
                return;

            } else {
                boolean pinLockoutEnabled = SettingsManager.isPinLockoutEnabled(this);
                int maxAttempts = SettingsManager.getPinLockoutMaxAttempts(this);
                if (pinLockoutEnabled && isPinEntryAttempt(currentInput)) {
                    failedPinAttempts++;
                    int attemptsLeft = maxAttempts - failedPinAttempts;

                    AuditLogger.log(this,
                            "Wrong vault PIN entered. Attempts left: "
                                    + attemptsLeft);

                    if (failedPinAttempts >= maxAttempts) {
                        failedPinAttempts = 0;
                        currentInput = "0";
                        lockEndTime = System.currentTimeMillis() + 30000;

                        AuditLogger.log(this,
                                "Calculator locked for 30 seconds");

                        startLockCountdown();
                        return;
                    }
                }
            }

            try {
                String expr = currentInput
                        .replace("×", "*")
                        .replace("÷", "/")
                        .replace("−", "-");

                double result = evaluate(expr);

                DecimalFormat df = new DecimalFormat("#.########");
                String formatted = df.format(result);

                currentInput = formatted.length() > MAX_DISPLAY_LENGTH
                        ? formatted.substring(0, MAX_DISPLAY_LENGTH)
                        : formatted;

            } catch (Exception e) {

                currentInput = "Error";

                AuditLogger.log(this, "Calculator expression error");
            }

        } else if (input.equals("⌫")) {

            if (!currentInput.equals("0") && currentInput.length() > 0) {
                currentInput = currentInput.substring(0, currentInput.length() - 1);

                if (currentInput.isEmpty() || currentInput.equals("-")) {
                    currentInput = "0";
                }
            }

        } else if (input.equals("%")) {

            int j = currentInput.length() - 1;

            while (j >= 0 &&
                    (Character.isDigit(currentInput.charAt(j))
                            || currentInput.charAt(j) == '.')) {
                j--;
            }

            int start = j + 1;

            if (start < currentInput.length()) {
                try {
                    String numStr = currentInput.substring(start);
                    double val = Double.parseDouble(numStr) / 100.0;

                    DecimalFormat df = new DecimalFormat("#.########");
                    String rep = df.format(val);

                    currentInput = currentInput.substring(0, start) + rep;

                } catch (NumberFormatException ignored) {
                }
            }

        } else {

            if (currentInput.length() >= MAX_DISPLAY_LENGTH && !input.equals("=")) {
                tvDisplay.setText(currentInput);
                return;
            }

            if (input.equals(".")) {

                int j = currentInput.length() - 1;

                while (j >= 0 &&
                        (Character.isDigit(currentInput.charAt(j))
                                || currentInput.charAt(j) == '.')) {
                    j--;
                }

                String currentNum = currentInput.substring(j + 1);

                if (currentNum.contains(".")) {
                    tvDisplay.setText(currentInput);
                    return;
                }
            }

            String operators = "+-×÷*/−";

            if (operators.contains(input)) {

                char last = currentInput.charAt(currentInput.length() - 1);

                if (operators.indexOf(last) >= 0) {

                    if (input.equals("-") && currentInput.equals("0")) {
                        currentInput = "-";
                    } else {
                        currentInput =
                                currentInput.substring(0, currentInput.length() - 1)
                                        + input;
                    }

                    tvDisplay.setText(currentInput);
                    return;
                }
            }

            if (currentInput.equals("0")
                    && !input.equals(".")
                    && !operators.contains(input)) {

                currentInput = input;

            } else {
                currentInput += input;
            }
        }

        tvDisplay.setText(currentInput);
    }

    private boolean isPinEntryAttempt(String input) {
        return input != null && input.matches("\\d+");
    }

    private void checkBiometricBeforeVault(boolean isRealVault) {
        if (!SettingsManager.isBiometricEnabled(this)) {
            openVault(isRealVault);
            return;
        }

        androidx.biometric.BiometricManager biometricManager =
                androidx.biometric.BiometricManager.from(this);

        if (biometricManager.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG | androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
            java.util.concurrent.Executor executor = androidx.core.content.ContextCompat.getMainExecutor(this);
            androidx.biometric.BiometricPrompt biometricPrompt = new androidx.biometric.BiometricPrompt(
                    this, executor, new androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(@androidx.annotation.NonNull androidx.biometric.BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    openVault(isRealVault);
                }
                @Override
                public void onAuthenticationError(int errorCode, @androidx.annotation.NonNull CharSequence errString) {
                    super.onAuthenticationError(errorCode, errString);
                    currentInput = "0";
                    tvDisplay.setText("0");
                }
            });

            androidx.biometric.BiometricPrompt.PromptInfo promptInfo = new androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Unlock Vault")
                    .setSubtitle("Use fingerprint to open")
                    .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG | androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build();
            biometricPrompt.authenticate(promptInfo);
        } else {
            openVault(isRealVault);
        }
    }

    private void openVault(boolean isRealVault) {
        if (isRealVault) {
            AuditLogger.log(this, "Vault opened using real PIN & Biometric");
        } else {
            AuditLogger.log(this, "Decoy vault opened using duress PIN & Biometric");
        }
        
        Intent intent = new Intent(this, VaultSplashActivity.class);
        intent.putExtra("isRealVault", isRealVault);
        startActivity(intent);
        finish();
    }

    private void startLockCountdown() {

        if (countDownTimer != null) {
            countDownTimer.cancel();
        }

        tvDisplay.setBackgroundColor(Color.BLACK);
        tvDisplay.setTextColor(Color.WHITE);
        tvDisplay.setTextSize(32);

        lockMessageShown = false;

        countDownTimer = new CountDownTimer(30000, 1000) {

            @Override
            public void onTick(long millisUntilFinished) {

                long seconds = millisUntilFinished / 1000;

                if (!lockMessageShown) {

                    tvDisplay.setText("LOCKED\n\n" + seconds);

                    lockMessageShown = true;

                } else {

                    tvDisplay.setText(String.valueOf(seconds));
                }
            }

            @Override
            public void onFinish() {

                lockEndTime = 0;

                currentInput = "0";

                tvDisplay.setBackgroundColor(Color.BLACK);
                tvDisplay.setTextColor(Color.WHITE);
                tvDisplay.setTextSize(24);

                tvDisplay.setText("0");
            }
        };

        countDownTimer.start();
    }

    private double evaluate(String expr) {

        if (expr == null || expr.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty expression");
        }

        if (expr.charAt(0) == '-') {
            expr = "0" + expr;
        }

        Stack<Double> numbers = new Stack<>();
        Stack<Character> operators = new Stack<>();

        int i = 0;

        while (i < expr.length()) {

            char c = expr.charAt(i);

            if (Character.isDigit(c) || c == '.') {

                StringBuilder sb = new StringBuilder();

                while (i < expr.length()
                        && (Character.isDigit(expr.charAt(i))
                        || expr.charAt(i) == '.')) {

                    sb.append(expr.charAt(i++));
                }

                numbers.push(Double.parseDouble(sb.toString()));

            } else if (c == '+' || c == '-' || c == '*' || c == '/') {

                while (!operators.isEmpty()
                        && precedence(operators.peek()) >= precedence(c)) {

                    double b = numbers.pop();
                    double a = numbers.pop();

                    numbers.push(applyOp(a, b, operators.pop()));
                }

                operators.push(c);
                i++;

            } else {
                i++;
            }
        }

        while (!operators.isEmpty()) {

            double b = numbers.pop();
            double a = numbers.pop();

            numbers.push(applyOp(a, b, operators.pop()));
        }

        return numbers.pop();
    }

    private int precedence(char op) {

        if (op == '+' || op == '-') return 1;
        if (op == '*' || op == '/') return 2;

        return 0;
    }

    private double applyOp(double a, double b, char op) {

        switch (op) {

            case '+':
                return a + b;

            case '-':
                return a - b;

            case '*':
                return a * b;

            case '/':
                if (b == 0) throw new ArithmeticException("Division by zero");
                return a / b;
        }

        return 0;
    }
}