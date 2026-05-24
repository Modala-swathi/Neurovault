package com.example.stegovaultmp.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.database.FileItem;
import com.example.stegovaultmp.database.VaultDatabase;
import com.example.stegovaultmp.utils.VoiceRecorderManager;
import com.example.stegovaultmp.utils.AuditLogger;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class VoiceMemoActivity extends AppCompatActivity {

    private static final String TAG = "VoiceMemoActivity";
    private static final int PERMISSION_REQUEST_CODE = 100;

    private VoiceRecorderManager voiceRecorder;
    private CryptoManager cryptoManager;
    private VaultDatabase database;

    private Button btnRecordStop;
    private Button btnCancel;
    private Button btnViewRecordings;
    private TextView tvRecordingStatus;
    private TextView tvTimer;
    private ImageView ivRecordingIcon;

    private long recordingStartTime = 0;
    private Handler timerHandler = new Handler(Looper.getMainLooper());
    private Runnable timerRunnable;
    private boolean isCurrentlyRecording = false;
    private boolean pendingStartAfterPermission = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_voice_memo);

        Log.d(TAG, "🎤 VoiceMemoActivity created");

        initViews();
        
        // Initialize CryptoManager context for persistent key access
        CryptoManager.initializeContext(this);
        
        // Initialize crypto manager using the persistent key
        try {
            cryptoManager = new CryptoManager();
            Log.d(TAG, "🔑 Using persisted encryption key");
        } catch (Exception e) {
            Log.e(TAG, "❌ Error initializing crypto: " + e.getMessage());
            Toast.makeText(this, "Error initializing encryption", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        
        initRecorder();
        AuditLogger.log(
                this,
                "A voice memo has been created"
        );
        // Permission is requested when user taps Record.
    }

    private void initViews() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            toolbar.setNavigationOnClickListener(v -> onBackPressed());
        }

        btnRecordStop = findViewById(R.id.btnRecordStop);
        btnCancel = findViewById(R.id.btnCancel);
        btnViewRecordings = findViewById(R.id.btnViewRecordings);
        tvRecordingStatus = findViewById(R.id.tvRecordingStatus);
        tvTimer = findViewById(R.id.tvTimer);
        ivRecordingIcon = findViewById(R.id.ivRecordingIcon);

        btnRecordStop.setOnClickListener(v -> toggleRecording());
        btnCancel.setOnClickListener(v -> cancelRecording());
        btnViewRecordings.setOnClickListener(v ->
            startActivity(new android.content.Intent(this, VoiceRecordingsActivity.class)));
    }

    private void initRecorder() {
        try {
            voiceRecorder = new VoiceRecorderManager(this);
            database = VaultDatabase.getDatabase(this);

            voiceRecorder.setRecordingListener(new VoiceRecorderManager.RecordingListener() {
                @Override
                public void onRecordingStarted() {
                    runOnUiThread(() -> {
                        isCurrentlyRecording = true;
                        btnRecordStop.setText("⏹️ Stop Recording");
                        btnRecordStop.setBackgroundTintList(
                            ContextCompat.getColorStateList(VoiceMemoActivity.this, android.R.color.holo_red_dark)
                        );
                        tvRecordingStatus.setText("Recording... 🎙️");
                        recordingStartTime = System.currentTimeMillis();
                        startTimer();
                    });
                }

                @Override
                public void onRecordingStopped(String filePath, long duration) {
                    runOnUiThread(() -> {
                        isCurrentlyRecording = false;
                        stopTimer();
                        handleRecordingComplete(filePath, duration);
                    });
                }

                @Override
                public void onRecordingError(String error) {
                    runOnUiThread(() -> {
                        isCurrentlyRecording = false;
                        stopTimer();
                        Toast.makeText(VoiceMemoActivity.this, "Recording error: " + error, Toast.LENGTH_SHORT).show();
                        tvRecordingStatus.setText("Ready to record");
                        tvTimer.setText("00:00");
                        btnRecordStop.setText("🎤 Record");
                    });
                }
            });

            Log.d(TAG, "✅ Voice recorder initialized");
        } catch (Exception e) {
            Log.e(TAG, "❌ Error initializing recorder: " + e.getMessage());
            Toast.makeText(this, "Failed to initialize recorder", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void toggleRecording() {
        if (!isCurrentlyRecording) {
            startRecording();
        } else {
            stopRecording();
        }
    }

    private void startRecording() {
        if (!hasAudioPermission()) {
            pendingStartAfterPermission = true;
            requestAudioPermission();
            return;
        }
        pendingStartAfterPermission = false;
        voiceRecorder.startRecording();
    }

    private void stopRecording() {
        voiceRecorder.stopRecording();
    }

    private void cancelRecording() {
        if (isCurrentlyRecording) {
            new AlertDialog.Builder(this)
                .setTitle("Cancel Recording?")
                .setMessage("Your recording will be discarded.")
                .setPositiveButton("Cancel Recording", (dialog, which) -> {
                    voiceRecorder.cancelRecording();
                    isCurrentlyRecording = false;
                    stopTimer();
                    tvRecordingStatus.setText("Ready to record");
                    tvTimer.setText("00:00");
                    btnRecordStop.setText("🎤 Record");
                    btnRecordStop.setBackgroundTintList(
                        ContextCompat.getColorStateList(this, android.R.color.holo_orange_light)
                    );
                })
                .setNegativeButton("Continue Recording", (dialog, which) -> dialog.dismiss())
                .show();
        } else {
            finish();
        }
    }

    private void handleRecordingComplete(String filePath, long duration) {
        Log.d(TAG, "📁 Recording complete: " + filePath + " (" + duration + "ms)");

        btnRecordStop.setEnabled(false);
        btnCancel.setText("Done");
        tvRecordingStatus.setText("Processing... 🔐");

        // Encrypt the recording on background thread
        new Thread(() -> {
            try {
                // Read the audio file
                File audioFile = new File(filePath);
                byte[] audioBytes = readFileBytes(audioFile);

                // Encrypt the audio
                CryptoManager.EncryptedData encryptedData = cryptoManager.encryptBytes(audioBytes);
                String ivBase64 = Base64.encodeToString(encryptedData.iv, Base64.NO_WRAP);

                // Save encrypted file
                String encryptedFileName = "voice_memo_" + System.currentTimeMillis() + ".enc";
                String encryptedFilePath = new File(getFilesDir(), encryptedFileName).getAbsolutePath();

                FileOutputStream fos = new FileOutputStream(encryptedFilePath);
                fos.write(encryptedData.cipherText);
                fos.close();

                // Delete original unencrypted file
                audioFile.delete();

                // Save to database
                String displayName = "Voice_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date()) + ".m4a";
                FileItem fileItem = new FileItem(
                    displayName,
                    encryptedFilePath,
                    ivBase64,
                    audioBytes.length,
                    false,
                    "audio/voice"
                );

                database.fileDao().insertFile(fileItem);

                runOnUiThread(() -> {
                    tvRecordingStatus.setText("✅ Saved to vault!");
                    Toast.makeText(VoiceMemoActivity.this, "Voice memo encrypted and saved!", Toast.LENGTH_LONG).show();
                    
                    // Reset UI
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        btnRecordStop.setEnabled(true);
                        btnRecordStop.setText("🎤 Record");
                        btnRecordStop.setBackgroundTintList(
                            ContextCompat.getColorStateList(VoiceMemoActivity.this, android.R.color.holo_blue_light)
                        );
                        tvRecordingStatus.setText("Ready to record");
                        tvTimer.setText("00:00");
                    }, 2000);
                });

                Log.d(TAG, "✅ Voice memo saved to vault: " + displayName);
            } catch (Exception e) {
                Log.e(TAG, "❌ Error processing recording: " + e.getMessage());
                runOnUiThread(() -> {
                    Toast.makeText(VoiceMemoActivity.this, "Error saving recording: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    tvRecordingStatus.setText("Ready to record");
                    btnRecordStop.setEnabled(true);
                });
            }
        }).start();
    }

    private void startTimer() {
        recordingStartTime = System.currentTimeMillis();
        timerRunnable = new Runnable() {
            @Override
            public void run() {
                if (isCurrentlyRecording) {
                    long elapsed = System.currentTimeMillis() - recordingStartTime;
                    tvTimer.setText(VoiceRecorderManager.formatDuration(elapsed));
                    timerHandler.postDelayed(this, 100);
                }
            }
        };
        timerHandler.post(timerRunnable);
    }

    private void stopTimer() {
        if (timerRunnable != null) {
            timerHandler.removeCallbacks(timerRunnable);
        }
    }

    private byte[] readFileBytes(File file) throws Exception {
        byte[] buffer = new byte[(int) file.length()];
        FileInputStream fis = new FileInputStream(file);
        fis.read(buffer);
        fis.close();
        return buffer;
    }

    private boolean hasAudioPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void requestAudioPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                PERMISSION_REQUEST_CODE
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "✅ Audio permission granted");
                Toast.makeText(this, "Audio permission granted", Toast.LENGTH_SHORT).show();
                if (pendingStartAfterPermission) {
                    startRecording();
                }
            } else {
                Log.e(TAG, "❌ Audio permission denied");
                Toast.makeText(this, "Audio permission denied", Toast.LENGTH_SHORT).show();
                pendingStartAfterPermission = false;
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopTimer();
        if (isCurrentlyRecording) {
            voiceRecorder.cancelRecording();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (voiceRecorder != null) {
            voiceRecorder.release();
        }
    }
}
