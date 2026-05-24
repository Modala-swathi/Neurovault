package com.example.stegovaultmp.ai;

import android.graphics.Bitmap;
import android.util.Log;
import java.util.Random;

public class TextureSynthesizer {
    private static final String TAG = "TextureSynthesizer";

    private TFLiteManager tfLiteManager;
    private boolean aiAvailable = false;

    public TextureSynthesizer(TFLiteManager tfLiteManager) {
        this.tfLiteManager = tfLiteManager;
        this.aiAvailable = tfLiteManager != null && tfLiteManager.isAvailable();
        Log.d(TAG, "🎨 TextureSynthesizer init — AI available: " + aiAvailable);
    }

    public Bitmap synthesize(byte[] seedData) {
        Log.d(TAG, "🎨 Starting texture synthesis, seed size: " + seedData.length);

        if (aiAvailable) {
            try {
                Bitmap result = synthesizeWithAI(seedData);
                if (result != null) {
                    Log.d(TAG, "✅ AI synthesis successful");
                    return result;
                }
            } catch (Exception e) {
                Log.e(TAG, "❌ AI synthesis failed, falling back: " + e.getMessage());
            }
        }

        Log.d(TAG, "🎲 Using fallback noise texture");
        return generateFallbackTexture(seedData);
    }

    private Bitmap synthesizeWithAI(byte[] seedData) {
        // Build latent vector from seed data using Gaussian noise (matches training distribution)
        float[] latent = new float[TFLiteManager.LATENT_DIM];
        Random rng = new Random(bytesToLong(seedData));
        for (int i = 0; i < TFLiteManager.LATENT_DIM; i++) {
            latent[i] = (float) rng.nextGaussian();
        }

        // Run model
        float[][][][] output = tfLiteManager.runInference(latent);
        if (output == null) return null;

        int size = TFLiteManager.IMG_SIZE;

        // ── Per-channel histogram stretching ─────────────────────────────────
        // Finds the actual range of each channel in the output and stretches it
        // to cover the full [0,255] range independently.
        // This fixes "green cast" caused by GAN mode-collapse / undertrained model:
        // even if the model outputs near-green values, the spatial variation within
        // each channel is preserved and spread across the full brightness range.
        float[] minVal = {Float.MAX_VALUE,  Float.MAX_VALUE,  Float.MAX_VALUE};
        float[] maxVal = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                for (int c = 0; c < 3; c++) {
                    float v = output[0][y][x][c];
                    if (v < minVal[c]) minVal[c] = v;
                    if (v > maxVal[c]) maxVal[c] = v;
                }
            }
        }

        float totalVariance = (maxVal[0] - minVal[0])
                            + (maxVal[1] - minVal[1])
                            + (maxVal[2] - minVal[2]);

        Log.d(TAG, String.format(
            "📊 Channel ranges — R[%.3f,%.3f] G[%.3f,%.3f] B[%.3f,%.3f]  totalVar=%.4f",
            minVal[0], maxVal[0], minVal[1], maxVal[1], minVal[2], maxVal[2], totalVariance));

        // If output is completely uniform (full collapse), fall back to noise
        if (totalVariance < 0.05f) {
            Log.w(TAG, "⚠️ Model output collapsed to uniform color — using fallback texture");
            return null;
        }

        // Range per channel (guard against div-by-zero for fully flat channels)
        float[] range = {
            Math.max(maxVal[0] - minVal[0], 1e-5f),
            Math.max(maxVal[1] - minVal[1], 1e-5f),
            Math.max(maxVal[2] - minVal[2], 1e-5f)
        };

        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int ri = Math.min(255, Math.max(0,
                    (int)(((output[0][y][x][0] - minVal[0]) / range[0]) * 255f)));
                int gi = Math.min(255, Math.max(0,
                    (int)(((output[0][y][x][1] - minVal[1]) / range[1]) * 255f)));
                int bi = Math.min(255, Math.max(0,
                    (int)(((output[0][y][x][2] - minVal[2]) / range[2]) * 255f)));

                bitmap.setPixel(x, y, 0xFF000000 | (ri << 16) | (gi << 8) | bi);
            }
        }

        Log.d(TAG, "✅ AI texture generated with per-channel histogram stretch");
        return bitmap;
    }

    private Bitmap generateFallbackTexture(byte[] seedData) {
        // Colorful unique noise based on encrypted data
        int size = 256;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Random rng = new Random(bytesToLong(seedData));

        int baseR = rng.nextInt(256);
        int baseG = rng.nextInt(256);
        int baseB = rng.nextInt(256);

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int r = Math.min(255, Math.max(0, baseR + rng.nextInt(80) - 40));
                int g = Math.min(255, Math.max(0, baseG + rng.nextInt(80) - 40));
                int b = Math.min(255, Math.max(0, baseB + rng.nextInt(80) - 40));
                bitmap.setPixel(x, y, 0xFF000000 | (r << 16) | (g << 8) | b);
            }
        }

        Log.d(TAG, "✅ Fallback texture generated " + size + "x" + size);
        return bitmap;
    }

    private long bytesToLong(byte[] data) {
        long seed = 0;
        int len = Math.min(data.length, 8);
        for (int i = 0; i < len; i++) {
            seed = (seed << 8) | (data[i] & 0xFF);
        }
        return seed;
    }
}