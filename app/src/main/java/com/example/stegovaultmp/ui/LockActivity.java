package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

import com.example.stegovaultmp.utils.SettingsManager;

import java.util.concurrent.Executor;

public class LockActivity extends BaseSecureActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        checkBiometric();
    }

    private void checkBiometric() {
        continueFlow();
    }

    private void showFingerprint() {

        Executor executor =
                ContextCompat.getMainExecutor(this);

        BiometricPrompt biometricPrompt =
                new BiometricPrompt(
                        this,
                        executor,
                        new BiometricPrompt.AuthenticationCallback() {

                            @Override
                            public void onAuthenticationSucceeded(
                                    @NonNull BiometricPrompt.AuthenticationResult result) {

                                super.onAuthenticationSucceeded(result);

                                continueFlow();
                            }

                            @Override
                            public void onAuthenticationError(
                                    int errorCode,
                                    @NonNull CharSequence errString) {

                                super.onAuthenticationError(errorCode, errString);

                                // Avoid app exit on biometric issues; continue to calculator lock.
                                continueFlow();
                            }
                        });

        BiometricPrompt.PromptInfo promptInfo =
                new BiometricPrompt.PromptInfo.Builder()
                        .setTitle("Unlock App")
                        .setSubtitle("Use fingerprint to continue")
                        .setAllowedAuthenticators(
                                BiometricManager.Authenticators.BIOMETRIC_STRONG
                                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        )
                        .build();

        biometricPrompt.authenticate(promptInfo);
    }

    private void continueFlow() {

        Class<?> nextActivity = SettingsManager.isSetupDone(this)
                ? MainActivity.class
                : SetupActivity.class;

        Intent intent = new Intent(
            LockActivity.this,
            nextActivity
        );

        startActivity(intent);

        finish();
    }
}