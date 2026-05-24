package com.example.stegovaultmp.crypto;

import android.util.Base64;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

public class SecretSharing {

    private static final int PRIME = 257;

    private SecretSharing() {}

    // =========================
    // SPLIT
    // =========================
    public static List<String> splitKey(byte[] key, int n, int k, String sessionId) {

        if (key == null || key.length == 0)
            throw new IllegalArgumentException("Key is empty");

        if (k < 2 || n < k)
            throw new IllegalArgumentException("Invalid split parameters");

        SecureRandom random = new SecureRandom();
        List<String> shares = new ArrayList<>();

        int[][] coeffs = new int[key.length][k];

        for (int i = 0; i < key.length; i++) {
            coeffs[i][0] = key[i] & 0xFF;

            for (int c = 1; c < k; c++) {
                coeffs[i][c] = random.nextInt(PRIME);
            }
        }

        for (int x = 1; x <= n; x++) {

            byte[] packed = new byte[key.length * 2];

            for (int i = 0; i < key.length; i++) {

                int y = 0;

                for (int c = 0; c < k; c++) {
                    y = mod(y + mod(coeffs[i][c] * modPow(x, c, PRIME), PRIME), PRIME);
                }

                packed[i * 2] = (byte) ((y >> 8) & 0xFF);
                packed[i * 2 + 1] = (byte) (y & 0xFF);
            }

            String payload = Base64.encodeToString(packed, Base64.NO_WRAP);

            // 🔥 IMPORTANT: add sessionId
            String share = sessionId + ":" + x + "-" + payload;

            shares.add(share);
        }

        return shares;
    }

    // =========================
    // COMBINE
    // =========================
    public static byte[] combineShares(List<String> shares) {

        if (shares == null || shares.size() < 2)
            throw new IllegalArgumentException("At least 2 shares required");

        String sessionId = null;

        int m = shares.size();
        int[] xs = new int[m];
        int[][] ys = null;

        for (int i = 0; i < m; i++) {

            String[] sessionSplit = shares.get(i).split(":", 2);
            if (sessionSplit.length != 2)
                throw new IllegalArgumentException("Invalid session format");

            if (sessionId == null)
                sessionId = sessionSplit[0];
            else if (!sessionId.equals(sessionSplit[0]))
                throw new IllegalArgumentException("Mismatched session IDs");

            String[] parts = sessionSplit[1].split("-", 2);
            if (parts.length != 2)
                throw new IllegalArgumentException("Invalid share format");

            xs[i] = Integer.parseInt(parts[0]);

            byte[] packed = Base64.decode(parts[1], Base64.NO_WRAP);

            if (packed.length % 2 != 0)
                throw new IllegalArgumentException("Corrupted share payload");

            int len = packed.length / 2;

            if (ys == null) {
                ys = new int[m][len];
            } else if (ys[0].length != len) {
                throw new IllegalArgumentException("Share length mismatch");
            }

            for (int j = 0; j < len; j++) {
                int hi = packed[j * 2] & 0xFF;
                int lo = packed[j * 2 + 1] & 0xFF;
                ys[i][j] = (hi << 8) | lo;
            }
        }

        int length = ys[0].length;
        byte[] secret = new byte[length];

        for (int idx = 0; idx < length; idx++) {

            int value = 0;

            for (int i = 0; i < m; i++) {

                int numerator = 1;
                int denominator = 1;

                for (int j = 0; j < m; j++) {
                    if (i == j) continue;

                    numerator = mod(numerator * mod(-xs[j], PRIME), PRIME);
                    denominator = mod(denominator * mod(xs[i] - xs[j], PRIME), PRIME);
                }

                int inv = modInverse(denominator, PRIME);

                int term = mod(ys[i][idx] * numerator, PRIME);
                term = mod(term * inv, PRIME);

                value = mod(value + term, PRIME);
            }

            if (value > 255)
                throw new IllegalArgumentException("Invalid byte reconstruction");

            secret[idx] = (byte) value;
        }

        return secret;
    }

    // =========================
    // GENERATE SHARD (Lagrange at targetX)
    // =========================

    /**
     * Evaluate the secret polynomial at {@code targetX} using exactly 2 existing
     * share strings.  Produces a new share string in the same
     * {@code "sessionId:x-payload"} format as {@link #splitKey}.
     *
     * @param shares  exactly 2 share strings
     * @param targetX x-index for the new shard (e.g. 3 for User C's lost shard)
     * @return        new share string ready to be bundled into a ZIP
     */
    public static String generateShard(List<String> shares, int targetX) {

        if (shares == null || shares.size() < 2)
            throw new IllegalArgumentException("Exactly 2 shares required");

        String sessionId = null;
        int m = shares.size();
        int[] xs  = new int[m];
        int[][] ys = null;

        for (int i = 0; i < m; i++) {

            String[] sessionSplit = shares.get(i).split(":", 2);
            if (sessionSplit.length != 2)
                throw new IllegalArgumentException("Invalid share format at index " + i);

            if (sessionId == null) sessionId = sessionSplit[0];
            else if (!sessionId.equals(sessionSplit[0]))
                throw new IllegalArgumentException("Mismatched session IDs");

            String[] parts = sessionSplit[1].split("-", 2);
            if (parts.length != 2)
                throw new IllegalArgumentException("Invalid share payload at index " + i);

            xs[i] = Integer.parseInt(parts[0]);

            byte[] packed = Base64.decode(parts[1], Base64.NO_WRAP);
            if (packed.length % 2 != 0)
                throw new IllegalArgumentException("Corrupted payload at index " + i);

            int len = packed.length / 2;
            if (ys == null) ys = new int[m][len];

            for (int j = 0; j < len; j++) {
                int hi = packed[j * 2] & 0xFF;
                int lo = packed[j * 2 + 1] & 0xFF;
                ys[i][j] = (hi << 8) | lo;
            }
        }

        int length = ys[0].length;
        byte[] packed = new byte[length * 2];

        for (int idx = 0; idx < length; idx++) {

            // Lagrange interpolation: evaluate polynomial at targetX
            int value = 0;
            for (int i = 0; i < m; i++) {
                int numerator   = 1;
                int denominator = 1;
                for (int j = 0; j < m; j++) {
                    if (i == j) continue;
                    numerator   = mod(numerator   * mod(targetX - xs[j], PRIME), PRIME);
                    denominator = mod(denominator * mod(xs[i]   - xs[j], PRIME), PRIME);
                }
                int inv  = modInverse(denominator, PRIME);
                int term = mod(mod(ys[i][idx] * numerator, PRIME) * inv, PRIME);
                value = mod(value + term, PRIME);
            }

            packed[idx * 2]     = (byte) ((value >> 8) & 0xFF);
            packed[idx * 2 + 1] = (byte) (value & 0xFF);
        }

        String payload = Base64.encodeToString(packed, Base64.NO_WRAP);
        return sessionId + ":" + targetX + "-" + payload;
    }

    // =========================
    // UTIL
    // =========================
    private static int modPow(int base, int exp, int mod) {
        int result = 1;
        int b = mod(base, mod);

        while (exp > 0) {
            if ((exp & 1) == 1)
                result = mod(result * b, mod);

            b = mod(b * b, mod);
            exp >>= 1;
        }

        return result;
    }

    private static int modInverse(int a, int mod) {
        int t = 0, newT = 1;
        int r = mod, newR = mod(a, mod);

        while (newR != 0) {
            int q = r / newR;

            int tempT = t - q * newT;
            t = newT;
            newT = tempT;

            int tempR = r - q * newR;
            r = newR;
            newR = tempR;
        }

        if (r != 1)
            throw new IllegalArgumentException("No inverse exists");

        if (t < 0)
            t += mod;

        return t;
    }

    private static int mod(int value, int mod) {
        int v = value % mod;
        return v < 0 ? v + mod : v;
    }
}