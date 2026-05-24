package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.example.stegovaultmp.R;

public class VaultSplashActivity extends BaseSecureActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_vault_splash);

        boolean isRealVault = getIntent().getBooleanExtra("isRealVault", true);

        // Show the splash screen for 1.5 seconds, then transition to the actual vault
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Intent intent;
            if (isRealVault) {
                intent = new Intent(VaultSplashActivity.this, VaultActivity.class);
            } else {
                intent = new Intent(VaultSplashActivity.this, DecoyActivity.class);
            }
            startActivity(intent);
            finish();
            // Smooth fade transition
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }, 1500);
    }
}
