package com.example.stegovaultmp.crypto;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class CryptoManager {

    private static final String TAG = "CryptoManager";

    private static final String AES_MODE = "AES/GCM/NoPadding";
    private static final int KEY_SIZE = 256;          // AES-256
    private static final int IV_SIZE = 12;             // 96 bits (recommended for GCM)
    private static final int TAG_SIZE = 128;           // Authentication tag length (bits)
    private static final String PREFS_NAME = "stegovault_crypto";
    private static final String KEY_PREFS = "main_encryption_key";

    // 🔥 ONLY ONE SOURCE OF TRUTH FOR KEY
    private static volatile byte[] recoveredKeyOverride;
    private static volatile byte[] recoveredIVOverride;
    private static Context appContext;
    private final SecretKey secretKey;

    // =========================
    // CONSTRUCTORS
    // =========================

    public CryptoManager() throws Exception {
        byte[] override = recoveredKeyOverride;

        if (override != null && override.length > 0) {
            this.secretKey = new SecretKeySpec(override, "AES");
            Log.d(TAG, "🔑 Using recovered key override");
        } else if (appContext != null) {
            // Try to load existing key from SharedPreferences
            byte[] persistedKey = loadPersistedKey();
            if (persistedKey != null) {
                this.secretKey = new SecretKeySpec(persistedKey, "AES");
                Log.d(TAG, "🔑 Using persisted key from SharedPreferences");
            } else {
                // Generate new key and persist it
                SecretKey newKey = generateKey();
                this.secretKey = newKey;
                persistKey(newKey.getEncoded());
                Log.d(TAG, "🔑 Generated and persisted new key");
            }
        } else {
            // Fallback if no context is set
            this.secretKey = generateKey();
            Log.w(TAG, "⚠️ No context set, using temporary key (not persisted)");
        }
    }

    public static void initializeContext(Context context) {
        if (appContext == null) {
            appContext = context.getApplicationContext();
            Log.d(TAG, "📱 CryptoManager context initialized");
        }
    }

    private static byte[] loadPersistedKey() {
        if (appContext == null) return null;
        
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String keyBase64 = prefs.getString(KEY_PREFS, null);
        
        if (keyBase64 != null) {
            try {
                byte[] keyBytes = Base64.decode(keyBase64, Base64.NO_WRAP);
                Log.d(TAG, "✅ Loaded persisted key (" + keyBytes.length + " bytes)");
                return keyBytes;
            } catch (IllegalArgumentException e) {
                Log.e(TAG, "❌ Failed to decode persisted key: " + e.getMessage());
            }
        }
        return null;
    }

    private static void persistKey(byte[] keyBytes) {
        if (appContext == null) return;
        
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String keyBase64 = Base64.encodeToString(keyBytes, Base64.NO_WRAP);
        prefs.edit().putString(KEY_PREFS, keyBase64).apply();
        Log.d(TAG, "💾 Persisted key to SharedPreferences (" + keyBytes.length + " bytes)");
    }

    public CryptoManager(byte[] rawKey) {
        this.secretKey = new SecretKeySpec(rawKey, "AES");
        Log.d(TAG, "Using external key (TrustRing / Recovery)");
    }

    // =========================
    // KEY GENERATION
    // =========================

    private SecretKey generateKey() throws Exception {
        KeyGenerator keyGenerator = KeyGenerator.getInstance("AES");
        keyGenerator.init(KEY_SIZE);
        return keyGenerator.generateKey();
    }

    // =========================
    // STRING ENCRYPTION
    // =========================

    public String encrypt(String plainText) throws Exception {

        byte[] iv = new byte[IV_SIZE];
        new SecureRandom().nextBytes(iv);

        Cipher cipher = Cipher.getInstance(AES_MODE);
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_SIZE, iv));

        byte[] cipherText = cipher.doFinal(
                plainText.getBytes(StandardCharsets.UTF_8)
        );

        ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherText.length);
        buffer.put(iv);
        buffer.put(cipherText);

        return Base64.encodeToString(buffer.array(), Base64.NO_WRAP);
    }

    public String decrypt(String encryptedText) throws Exception {

        byte[] decoded = Base64.decode(encryptedText, Base64.NO_WRAP);
        ByteBuffer buffer = ByteBuffer.wrap(decoded);

        byte[] iv = new byte[IV_SIZE];
        buffer.get(iv);

        byte[] cipherText = new byte[buffer.remaining()];
        buffer.get(cipherText);

        Cipher cipher = Cipher.getInstance(AES_MODE);
        cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_SIZE, iv));

        byte[] plainText = cipher.doFinal(cipherText);

        return new String(plainText, StandardCharsets.UTF_8);
    }

    // =========================
    // BYTE ENCRYPTION (STEGO)
    // =========================

    public EncryptedData encryptBytes(byte[] plainBytes) throws Exception {

        byte[] iv = new byte[IV_SIZE];
        new SecureRandom().nextBytes(iv);

        Cipher cipher = Cipher.getInstance(AES_MODE);
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_SIZE, iv));

        byte[] cipherText = cipher.doFinal(plainBytes);

        return new EncryptedData(cipherText, iv);
    }

    public byte[] decryptBytes(byte[] cipherBytes, byte[] iv) throws Exception {

        Cipher cipher = Cipher.getInstance(AES_MODE);
        cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_SIZE, iv));

        return cipher.doFinal(cipherBytes);
    }

    // =========================
    // KEY HANDLING
    // =========================

    public byte[] getRawKey() {
        return secretKey.getEncoded();
    }

    public static void setRecoveredKey(byte[] keyBytes) {
        if (keyBytes == null || keyBytes.length == 0) {
            throw new IllegalArgumentException("Recovered key is empty");
        }
        recoveredKeyOverride = keyBytes.clone();
    }

    public static void clearRecoveredKey() {
        recoveredKeyOverride = null;
    }

    // =========================
    // DEBUG TEST
    // =========================

    public void runLogTest() {
        try {
            String original = "Hello StegoVault 🔐";

            String encrypted = encrypt(original);
            String decrypted = decrypt(encrypted);

            Log.d(TAG, "Original  : " + original);
            Log.d(TAG, "Encrypted : " + encrypted);
            Log.d(TAG, "Decrypted : " + decrypted);

        } catch (Exception e) {
            Log.e(TAG, "Crypto test failed", e);
        }
    }

    // =========================
    // HOLDER CLASS
    // =========================

    public static class EncryptedData {
        public final byte[] cipherText;
        public final byte[] iv;

        public EncryptedData(byte[] cipherText, byte[] iv) {
            this.cipherText = cipherText;
            this.iv = iv;
        }
    }
}