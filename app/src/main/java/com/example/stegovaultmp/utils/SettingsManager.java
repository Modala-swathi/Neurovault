package com.example.stegovaultmp.utils;

import android.content.Context;
import android.content.SharedPreferences;

public class SettingsManager {

    private static final String PREF_NAME = "StegoVaultPrefs";

    private static final String KEY_REAL_PIN = "real_pin";
    private static final String KEY_FAKE_PIN = "fake_pin";
    private static final String KEY_SETUP_DONE = "setup_done";
    private static final String KEY_ALLOW_SCREENSHOTS_DEBUG = "allow_screenshots_debug";
    private static final String KEY_BIOMETRIC_ENABLED = "biometric_enabled";
    private static final String KEY_PIN_LOCKOUT_ENABLED = "pin_lockout_enabled";
    private static final String KEY_PIN_LOCKOUT_MAX_ATTEMPTS = "pin_lockout_max_attempts";
    private static final String KEY_HIDE_IN_RECENTS = "hide_in_recents";
    private static final String KEY_AUTO_LOCK_MINUTES = "auto_lock_minutes";

    private static SharedPreferences getPrefs(Context context) {

        return context.getSharedPreferences(
                PREF_NAME,
                Context.MODE_PRIVATE
        );
    }

    public static void savePins(
            Context context,
            String realPin,
            String fakePin
    ) {

        SharedPreferences.Editor editor =
                getPrefs(context).edit();

        editor.putString(KEY_REAL_PIN, realPin);
        editor.putString(KEY_FAKE_PIN, fakePin);
        editor.putBoolean(KEY_SETUP_DONE, true);

        editor.apply();
    }

    public static String getRealPin(Context context) {

        return getPrefs(context)
                .getString(KEY_REAL_PIN, "1234");
    }

    public static String getFakePin(Context context) {

        return getPrefs(context)
                .getString(KEY_FAKE_PIN, "9999");
    }

    public static boolean isSetupDone(Context context) {

        return getPrefs(context)
                .getBoolean(KEY_SETUP_DONE, false);
    }

    public static void setAllowScreenshotsInDebug(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_ALLOW_SCREENSHOTS_DEBUG, enabled).apply();
    }

    public static boolean isAllowScreenshotsInDebug(Context context) {
        return getPrefs(context).getBoolean(KEY_ALLOW_SCREENSHOTS_DEBUG, false);
    }

    public static void setBiometricEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply();
    }

    public static boolean isBiometricEnabled(Context context) {
        return getPrefs(context).getBoolean(KEY_BIOMETRIC_ENABLED, true);
    }

    public static void setPinLockoutEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_PIN_LOCKOUT_ENABLED, enabled).apply();
    }

    public static boolean isPinLockoutEnabled(Context context) {
        return getPrefs(context).getBoolean(KEY_PIN_LOCKOUT_ENABLED, true);
    }

    public static void setPinLockoutMaxAttempts(Context context, int attempts) {
        int clamped = Math.max(1, Math.min(10, attempts));
        getPrefs(context).edit().putInt(KEY_PIN_LOCKOUT_MAX_ATTEMPTS, clamped).apply();
    }

    public static int getPinLockoutMaxAttempts(Context context) {
        int stored = getPrefs(context).getInt(KEY_PIN_LOCKOUT_MAX_ATTEMPTS, 3);
        return Math.max(1, Math.min(10, stored));
    }

    public static void setHideInRecentsEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_HIDE_IN_RECENTS, enabled).apply();
    }

    public static boolean isHideInRecentsEnabled(Context context) {
        return getPrefs(context).getBoolean(KEY_HIDE_IN_RECENTS, true);
    }

    public static void setAutoLockMinutes(Context context, int minutes) {
        int normalized = minutes < 0 ? 0 : minutes;
        getPrefs(context).edit().putInt(KEY_AUTO_LOCK_MINUTES, normalized).apply();
    }

    public static int getAutoLockMinutes(Context context) {
        int value = getPrefs(context).getInt(KEY_AUTO_LOCK_MINUTES, 1);
        return Math.max(0, value);
    }
}