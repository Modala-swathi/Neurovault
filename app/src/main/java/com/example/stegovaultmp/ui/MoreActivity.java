package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.utils.SettingsManager;
import com.example.stegovaultmp.utils.ThemeManager;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationBarView;

public class MoreActivity extends BaseSecureActivity {

    private SwitchCompat switchFingerprint;
    private SwitchCompat switchScreenshotProtection;
    private TextView tvPinLockoutSub;
    private TextView tvScreenshotProtectionSub;
    private TextView tvAutoLockSub;
    private TextView tvThemeSub;
    private TextView tvAboutSub;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_more);

        Toolbar toolbar = findViewById(R.id.toolbarMore);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle("NeuroVault");
            }
        }

        LinearLayout cardActivity = findViewById(R.id.cardActivity);
        LinearLayout cardDuress = findViewById(R.id.cardDuress);
        LinearLayout cardLockout = findViewById(R.id.cardLockout);
        LinearLayout cardAutoLock = findViewById(R.id.cardAutoLock);
        LinearLayout cardTheme = findViewById(R.id.cardTheme);
        LinearLayout cardAbout = findViewById(R.id.cardAbout);
        switchFingerprint = findViewById(R.id.switchFingerprint);
        switchScreenshotProtection = findViewById(R.id.switchScreenshotProtection);
        tvPinLockoutSub = findViewById(R.id.tvPinLockoutSub);
        tvScreenshotProtectionSub = findViewById(R.id.tvScreenshotProtectionSub);
        tvAutoLockSub = findViewById(R.id.tvAutoLockSub);
        tvThemeSub = findViewById(R.id.tvThemeSub);
        tvAboutSub = findViewById(R.id.tvAboutSub);

        cardActivity.setOnClickListener(v ->
                startActivity(new Intent(this, AuditLogActivity.class)));

        cardDuress.setOnClickListener(v ->
                startActivity(new Intent(this, SetupActivity.class)));

        cardLockout.setOnClickListener(v ->
                startActivity(new Intent(this, PinLockoutActivity.class)));
        cardAutoLock.setOnClickListener(v -> showAutoLockDialog());
        cardTheme.setOnClickListener(v -> showThemeDialog());
        cardAbout.setOnClickListener(v -> showAboutDialog());

        boolean biometricEnabled = SettingsManager.isBiometricEnabled(this);
        switchFingerprint.setChecked(biometricEnabled);
        switchFingerprint.setOnCheckedChangeListener((buttonView, isChecked) ->
                SettingsManager.setBiometricEnabled(this, isChecked));

        bindScreenshotProtection();
        updatePinLockoutSubtitle();
        updateAutoLockSubtitle();
        updateThemeSubtitle();
        updateAboutSubtitle();

        BottomNavigationView bottom = findViewById(R.id.bottomMainNavMore);
        if (bottom != null) {
            bottom.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
            bottom.setSelectedItemId(R.id.nav_more);
            bottom.setOnItemSelectedListener(item -> handleMainNavAction(item.getItemId()));
            bottom.setOnItemReselectedListener(item -> handleMainNavAction(item.getItemId()));
        }
    }

    private boolean handleMainNavAction(int id) {
        if (id == R.id.nav_files) {
            startActivity(new Intent(this, VaultActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_trust_share) {
            startActivity(new Intent(this, TrustShareActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_share_shards) {
            startActivity(new Intent(this, ShareShardsActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_secrets) {
            startActivity(new Intent(this, SecretsActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_more) {
            return true;
        }
        return false;
    }

    private void updatePinLockoutSubtitle() {
        int maxAttempts = SettingsManager.getPinLockoutMaxAttempts(this);
        boolean enabled = SettingsManager.isPinLockoutEnabled(this);
        if (enabled) {
            tvPinLockoutSub.setText("wrong PIN attempts before freeze - currently " + maxAttempts);
        } else {
            tvPinLockoutSub.setText("disabled - calculator will not freeze on wrong PIN");
        }
    }

    private void bindScreenshotProtection() {
        if (!isDebugBuild()) {
            switchScreenshotProtection.setChecked(true);
            switchScreenshotProtection.setEnabled(false);
            tvScreenshotProtectionSub.setText("always ON in release build");
            return;
        }

        boolean enabled = !SettingsManager.isAllowScreenshotsInDebug(this);
        switchScreenshotProtection.setChecked(enabled);
        tvScreenshotProtectionSub.setText("blocks screenshots");
        switchScreenshotProtection.setOnCheckedChangeListener((buttonView, isChecked) -> {
            SettingsManager.setAllowScreenshotsInDebug(this, !isChecked);
            applyScreenshotProtection();
        });
    }

    private void showAutoLockDialog() {
        final String[] options = {"Off", "1 minute", "5 minutes", "10 minutes"};
        final int[] values = {0, 1, 5, 10};
        int current = SettingsManager.getAutoLockMinutes(this);
        int checked = 1;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) {
                checked = i;
                break;
            }
        }

        new AlertDialog.Builder(this)
                .setTitle("Auto Lock")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    SettingsManager.setAutoLockMinutes(this, values[which]);
                    updateAutoLockSubtitle();
                    dialog.dismiss();
                    Toast.makeText(this, "Auto Lock updated", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateAutoLockSubtitle() {
        int minutes = SettingsManager.getAutoLockMinutes(this);
        if (minutes <= 0) {
            tvAutoLockSub.setText("disabled");
        } else if (minutes == 1) {
            tvAutoLockSub.setText("lock vault after 1 minute in background");
        } else {
            tvAutoLockSub.setText("lock vault after " + minutes + " minutes in background");
        }
    }

    private void showThemeDialog() {
        String[] options = {"Light", "Dark", "System Default"};
        int current = ThemeManager.getTheme(this);
        new AlertDialog.Builder(this)
                .setTitle("Choose Theme")
                .setSingleChoiceItems(options, current, (dialog, which) -> {
                    ThemeManager.saveTheme(this, which);
                    updateThemeSubtitle();
                    dialog.dismiss();
                    recreate();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateThemeSubtitle() {
        int mode = ThemeManager.getTheme(this);
        if (mode == ThemeManager.LIGHT) {
            tvThemeSub.setText("light");
        } else if (mode == ThemeManager.DARK) {
            tvThemeSub.setText("dark");
        } else {
            tvThemeSub.setText("system default");
        }
    }

    private void showAboutDialog() {
        String version = "unknown";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        new AlertDialog.Builder(this)
                .setTitle("About DS3")
                .setMessage("Version: " + version + "\nTeam: DS3\nProject: StegoVaultMP")
                .setPositiveButton("OK", null)
                .show();
    }

    private void updateAboutSubtitle() {
        String version = "v-";
        try {
            version = "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        tvAboutSub.setText(version + " • team • project info");
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePinLockoutSubtitle();
        bindScreenshotProtection();
        updateAutoLockSubtitle();
        updateThemeSubtitle();
        updateAboutSubtitle();
    }
}
