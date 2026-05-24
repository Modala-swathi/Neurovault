package com.example.stegovaultmp.ai;

import android.content.Context;
import android.util.Log;
import org.tensorflow.lite.Interpreter;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import android.content.res.AssetFileDescriptor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class TFLiteManager {
    private static final String TAG = "TFLiteManager";
    private static final String MODEL_FILE = "chameleon_engine.tflite";
    public static final int LATENT_DIM = 512; // StyleGAN3 LHQ z_dim=512
    public static final int IMG_SIZE = 256;   // StyleGAN3 LHQ output 256x256

    private Interpreter interpreter;
    private boolean isAvailable = false;

    public TFLiteManager(Context context) {
        try {
            Log.d(TAG, "🔄 Loading model: " + MODEL_FILE);
            MappedByteBuffer model = loadModelFile(context);
            Log.d(TAG, "📦 Model file size: " + model.capacity() + " bytes");

            Interpreter.Options options = new Interpreter.Options();
            options.setNumThreads(2);
            interpreter = new Interpreter(model, options);

            // Log input/output details
            int[] inputShape = interpreter.getInputTensor(0).shape();
            int[] outputShape = interpreter.getOutputTensor(0).shape();
            Log.d(TAG, "✅ Model loaded!");
            Log.d(TAG, "📥 Input shape: " + java.util.Arrays.toString(inputShape));
            Log.d(TAG, "📤 Output shape: " + java.util.Arrays.toString(outputShape));

            isAvailable = true;
        } catch (Exception e) {
            Log.e(TAG, "❌ Failed to load model: " + e.getMessage(), e);
            isAvailable = false;
        }
    }

    public float[][][][] runInference(float[] latentVector) {
        if (!isAvailable || interpreter == null) {
            Log.e(TAG, "❌ Model not available");
            return null;
        }

        try {
            // Input: [1, LATENT_DIM]
            float[][] input = new float[1][LATENT_DIM];
            for (int i = 0; i < Math.min(latentVector.length, LATENT_DIM); i++) {
                input[0][i] = latentVector[i];
            }

            // Output: [1, IMG_SIZE, IMG_SIZE, 3]
            float[][][][] output = new float[1][IMG_SIZE][IMG_SIZE][3];

            Log.d(TAG, "🚀 Running inference...");
            interpreter.run(input, output);

            // Compute per-channel min/max for diagnostics
            float[] minV = {Float.MAX_VALUE,  Float.MAX_VALUE,  Float.MAX_VALUE};
            float[] maxV = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (int i = 0; i < IMG_SIZE; i++) {
                for (int j = 0; j < IMG_SIZE; j++) {
                    for (int c = 0; c < 3; c++) {
                        float v = output[0][i][j][c];
                        if (v < minV[c]) minV[c] = v;
                        if (v > maxV[c]) maxV[c] = v;
                    }
                }
            }
            Log.d(TAG, String.format(
                "📈 Full output range — R[%.3f,%.3f] G[%.3f,%.3f] B[%.3f,%.3f]",
                minV[0], maxV[0], minV[1], maxV[1], minV[2], maxV[2]));
            float totalVar = (maxV[0]-minV[0]) + (maxV[1]-minV[1]) + (maxV[2]-minV[2]);
            if (totalVar < 0.05f) {
                Log.w(TAG, "⚠️ Model output near-uniform — GAN may need more training epochs");
            } else {
                Log.d(TAG, "✅ Model output has spatial variation — looks valid!");
            }

            return output;
        } catch (Exception e) {
            Log.e(TAG, "❌ Inference failed: " + e.getMessage(), e);
            return null;
        }
    }

    private MappedByteBuffer loadModelFile(Context context) throws IOException {
        AssetFileDescriptor fileDescriptor = context.getAssets().openFd(MODEL_FILE);
        FileInputStream inputStream = new FileInputStream(fileDescriptor.getFileDescriptor());
        FileChannel fileChannel = inputStream.getChannel();
        long startOffset = fileDescriptor.getStartOffset();
        long declaredLength = fileDescriptor.getDeclaredLength();
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength);
    }

    public boolean isAvailable() {
        return isAvailable;
    }

    public void close() {
        if (interpreter != null) {
            interpreter.close();
            interpreter = null;
        }
    }
}