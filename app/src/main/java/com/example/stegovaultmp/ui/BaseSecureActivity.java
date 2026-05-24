package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Build;
import android.graphics.Color;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import com.example.stegovaultmp.R;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.example.stegovaultmp.utils.SettingsManager;
import com.example.stegovaultmp.utils.ThemeManager;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

public class BaseSecureActivity extends AppCompatActivity {

    private static final String AUTO_LOCK_PREF = "StegoVaultAutoLock";
    private static final String KEY_LAST_BACKGROUND_AT = "last_background_at";
    private View blurView;
    private boolean internalNavigationInProgress = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        applySystemBarColors();
        applyScreenshotProtection();
        applyRecentsProtection();
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        setupGlobalToolbar();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        setupGlobalToolbar();
    }

    @Override
    public void setContentView(View view, ViewGroup.LayoutParams params) {
        super.setContentView(view, params);
        setupGlobalToolbar();
    }

    private void setupGlobalToolbar() {
        ViewGroup root = findViewById(android.R.id.content);
        if (root != null) {
            androidx.appcompat.widget.Toolbar toolbar = findToolbar(root);
            if (toolbar != null) {
                try {
                    // Resize the logo dynamically while preserving its exact aspect ratio
                    android.graphics.drawable.Drawable logo = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_neurovault_logo);
                    if (logo != null) {
                        int intrinsicWidth = logo.getIntrinsicWidth();
                        int intrinsicHeight = logo.getIntrinsicHeight();
                        if (intrinsicWidth <= 0 || intrinsicHeight <= 0) {
                            intrinsicWidth = 100;
                            intrinsicHeight = 100;
                        }
                        float ratio = (float) intrinsicWidth / intrinsicHeight;
                        
                        // Fix height to 32dp, calculate width dynamically
                        int targetHeight = (int) (32 * getResources().getDisplayMetrics().density);
                        int targetWidth = (int) (targetHeight * ratio);
                        
                        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(targetWidth, targetHeight, android.graphics.Bitmap.Config.ARGB_8888);
                        android.graphics.Canvas canvas = new android.graphics.Canvas(b);
                        logo.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
                        logo.draw(canvas);
                        
                        android.graphics.drawable.Drawable resizedLogo = new android.graphics.drawable.BitmapDrawable(getResources(), b);
                        
                        // Shift the logo DOWN by 6dp to vertically align its center with the tall 28sp title text
                        // Add 12dp RIGHT inset to create a nice gap between the logo and the app name
                        int topInset = (int) (6 * getResources().getDisplayMetrics().density);
                        int rightInset = (int) (12 * getResources().getDisplayMetrics().density);
                        android.graphics.drawable.InsetDrawable alignedLogo = new android.graphics.drawable.InsetDrawable(resizedLogo, 0, topInset, rightInset, 0);
                        
                        toolbar.setLogo(alignedLogo);
                        
                        // Enforce the title with clear breathing room next to the icon
                        toolbar.setTitle("  NeuroVault");
                    }
                } catch (Exception e) {
                    // Ignore if the resource hasn't been added yet
                }
            }
        }
    }

    private androidx.appcompat.widget.Toolbar findToolbar(ViewGroup viewGroup) {
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof androidx.appcompat.widget.Toolbar) {
                return (androidx.appcompat.widget.Toolbar) child;
            } else if (child instanceof ViewGroup) {
                androidx.appcompat.widget.Toolbar result = findToolbar((ViewGroup) child);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    @Override
    protected void onPause() {
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyScreenshotProtection();
        applyRecentsProtection();
        enforceAutoLockIfNeeded();
        internalNavigationInProgress = false;

        if (blurView != null && blurView.getParent() instanceof ViewGroup) {
            ((ViewGroup) blurView.getParent()).removeView(blurView);

            blurView = null;
        } else {
            blurView = null;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        getSharedPreferences(AUTO_LOCK_PREF, MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_BACKGROUND_AT, System.currentTimeMillis())
                .apply();
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (internalNavigationInProgress) {
            return;
        }
        showRecentsShield();
    }

    @Override
    public void startActivity(Intent intent) {
        markInternalNavigation(intent);
        super.startActivity(intent);
    }

    @Override
    public void startActivity(Intent intent, Bundle options) {
        markInternalNavigation(intent);
        super.startActivity(intent, options);
    }

    protected void applyScreenshotProtection() {
        boolean allowScreenshots = isDebugBuild()
                && SettingsManager.isAllowScreenshotsInDebug(this);
        if (allowScreenshots) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            getWindow().setFlags(
                    WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE
            );
        }
    }

    private void applySystemBarColors() {
        int barColor = getResources().getColor(R.color.vault_bg_start, getTheme());
        getWindow().setNavigationBarColor(barColor);
        getWindow().setStatusBarColor(barColor);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightNavigationBars(false);
            controller.setAppearanceLightStatusBars(false);
        }
    }

    private void applyRecentsProtection() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false);
        }
    }

    private void showRecentsShield() {
        if (blurView != null && blurView.getParent() instanceof ViewGroup) {
            return;
        }

        blurView = new View(this);
        blurView.setBackgroundColor(Color.WHITE);
        addContentView(
                blurView,
                new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );
    }

    private void markInternalNavigation(Intent intent) {
        if (intent == null) {
            return;
        }
        String targetPackage = intent.getPackage();
        if (targetPackage != null) {
            internalNavigationInProgress = getPackageName().equals(targetPackage);
            return;
        }
        if (intent.getComponent() != null) {
            internalNavigationInProgress =
                    getPackageName().equals(intent.getComponent().getPackageName());
        }
    }

    protected boolean isDebugBuild() {
        return (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    private void enforceAutoLockIfNeeded() {
        if (this instanceof LockActivity || this instanceof SetupActivity) {
            return;
        }
        if (!SettingsManager.isSetupDone(this)) {
            return;
        }
        int autoLockMinutes = SettingsManager.getAutoLockMinutes(this);
        if (autoLockMinutes <= 0) {
            return;
        }

        long lastBackgroundAt = getSharedPreferences(AUTO_LOCK_PREF, MODE_PRIVATE)
                .getLong(KEY_LAST_BACKGROUND_AT, 0L);
        if (lastBackgroundAt <= 0L) {
            return;
        }

        long requiredMs = autoLockMinutes * 60_000L;
        long elapsed = System.currentTimeMillis() - lastBackgroundAt;
        if (elapsed < requiredMs) {
            return;
        }

        getSharedPreferences(AUTO_LOCK_PREF, MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_BACKGROUND_AT, 0L)
                .apply();

        Intent lockIntent = new Intent(this, LockActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(lockIntent);
        finish();
    }

}