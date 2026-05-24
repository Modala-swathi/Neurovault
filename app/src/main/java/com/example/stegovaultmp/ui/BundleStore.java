package com.example.stegovaultmp.ui;

import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import android.net.Uri;
import java.util.HashMap;
import java.util.Map;

public class BundleStore {

    private static List<String> shares = new ArrayList<>();
    private static JSONObject metadata;
    private static String originalFileName;

    // Store bundle contents
    private static String keyBase64;
    private static String ivBase64;
    private static byte[] encryptedImageData;
    private static String encryptedImageName;

    private static Map<String, String> originalFiles = new HashMap<>();

    public static void addShare(String s) {
        shares.add(s);
    }

    public static List<String> getAllShares() {
        return shares;
    }

    public static void setMetadata(JSONObject m) {
        metadata = m;
        if (m != null) {
            originalFileName = m.optString("originalName", null);
        }
    }

    public static JSONObject getMetadata() {
        return metadata;
    }

    public static String getOriginalFileName() {
        return originalFileName;
    }

    public static void addOriginalFile(String name, Uri uri) {
        if (name != null && uri != null) {
            originalFiles.put(name, uri.toString());
        }
    }

    public static Map<String, String> getOriginalFiles() {
        return originalFiles;
    }

    // Key, IV, and encrypted image getters/setters
    public static void setKeyBase64(String key) {
        keyBase64 = key;
    }

    public static String getKeyBase64() {
        return keyBase64;
    }

    public static void setIvBase64(String iv) {
        ivBase64 = iv;
    }

    public static String getIvBase64() {
        return ivBase64;
    }

    public static void setEncryptedImageData(byte[] data, String fileName) {
        encryptedImageData = data;
        encryptedImageName = fileName;
    }

    public static byte[] getEncryptedImageData() {
        return encryptedImageData;
    }

    public static String getEncryptedImageName() {
        return encryptedImageName;
    }

    public static void clear() {
        shares.clear();
        metadata = null;
        originalFileName = null;
        originalFiles.clear();
        keyBase64 = null;
        ivBase64 = null;
        encryptedImageData = null;
        encryptedImageName = null;
    }
}