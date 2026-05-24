package com.example.stegovaultmp.crypto;

import java.security.MessageDigest;

public class IntegrityUtils {

    public static String sha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);

            StringBuilder hex = new StringBuilder();

            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }

            return hex.toString();

        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }
}