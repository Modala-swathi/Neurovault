package com.example.stegovaultmp.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.CalendarView;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.utils.VoiceRecorderManager;
import com.example.stegovaultmp.utils.AuditLogger;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class EncryptedDiaryActivity extends BaseSecureActivity {

    private static final String TAG = "EncryptedDiaryActivity";
    private static final String DIARY_FOLDER = "diary";
    public static final String EXTRA_DIARY_DATE = "extra_diary_date";
    public static final String EXTRA_EDIT_MODE = "extra_edit_mode";
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    private static final SimpleDateFormat TIMESTAMP_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
    private static final int PERMISSION_REQUEST_CODE = 200;

    private CryptoManager cryptoManager;
    private VoiceRecorderManager voiceRecorder;
    private CalendarView calendarView;
    private EditText etEntry;
    private TextView tvSelectedDate;
    private TextView tvSaveStatus;
    private Button btnSaveEntry;
    private Button btnAddVoice;
    private Button btnAddImage;
    private LinearLayout llEntries;
    private String currentDateKey;
    private Calendar selectedDateCalendar;

    private List<DiaryEntry> currentEntries = new ArrayList<>();
    private ActivityResultLauncher<Void> cameraLauncher;
    private ActivityResultLauncher<String> imagePickerLauncher;
    private boolean isRecording = false;
    private Handler timerHandler = new Handler(Looper.getMainLooper());
    private Runnable timerRunnable;
    private long recordingStartTime = 0;

    // Data classes for diary entries
    private static class DiaryEntry {
        enum Type { TEXT, VOICE, IMAGE }
        Type type;
        String content; // Base64 encrypted data
        long timestamp;
        String metadata; // JSON string with additional info

        DiaryEntry(Type type, String content, long timestamp, String metadata) {
            this.type = type;
            this.content = content;
            this.timestamp = timestamp;
            this.metadata = metadata;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_encrypted_diary);

        CryptoManager.initializeContext(this);
        try {
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Encryption unavailable: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        voiceRecorder = new VoiceRecorderManager(this);
        setupVoiceRecorder();

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Diary");
        }

        initializeViews();
        setupActivityLaunchers();
        selectedDateCalendar = Calendar.getInstance();
        setupEventListeners();

        currentDateKey = DATE_FORMAT.format(selectedDateCalendar.getTime());
        boolean editMode = false;
        if (getIntent() != null) {
            if (getIntent().hasExtra(EXTRA_DIARY_DATE)) {
                String requestedDate = getIntent().getStringExtra(EXTRA_DIARY_DATE);
                if (requestedDate != null && !requestedDate.isEmpty()) {
                    currentDateKey = requestedDate;
                }
            }
            editMode = getIntent().getBooleanExtra(EXTRA_EDIT_MODE, false);
        }

        tvSelectedDate.setText("Entry for " + currentDateKey + " [Tap to change date]");
        loadDiaryEntries(editMode);
        AuditLogger.log(
                this,
                "Dairy entry made"
        );
    }

    private void initializeViews() {
        calendarView = findViewById(R.id.calendarView);
        etEntry = findViewById(R.id.etDiaryEntry);
        tvSelectedDate = findViewById(R.id.tvSelectedDate);
        tvSaveStatus = findViewById(R.id.tvSaveStatus);
        btnSaveEntry = findViewById(R.id.btnSaveEntry);
        btnAddVoice = findViewById(R.id.btnAddVoice);
        btnAddImage = findViewById(R.id.btnAddImage);
        llEntries = findViewById(R.id.llEntries);
    }

    private void setupActivityLaunchers() {
        cameraLauncher = registerForActivityResult(
            new ActivityResultContracts.TakePicturePreview(),
            bitmap -> {
                if (bitmap != null) {
                    addImageEntry(bitmap);
                }
            }
        );

        imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) {
                    try {
                        Bitmap bitmap = MediaStore.Images.Media.getBitmap(getContentResolver(), uri);
                        addImageEntry(bitmap);
                    } catch (Exception e) {
                        Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        );
    }

    private void setupEventListeners() {
        calendarView.setOnDateChangeListener((view, year, month, dayOfMonth) -> {
            selectedDateCalendar.set(year, month, dayOfMonth);
            currentDateKey = DATE_FORMAT.format(selectedDateCalendar.getTime());
            tvSelectedDate.setText("Entry for " + currentDateKey + " [Tap to change date]");
            loadDiaryEntries();
            // Hide calendar after date selection when using the embedded calendar
            calendarView.setVisibility(View.GONE);
        });

        tvSelectedDate.setOnClickListener(v -> showDatePickerDialog());

        btnSaveEntry.setOnClickListener(v -> saveTextEntry());
        btnAddVoice.setOnClickListener(v -> toggleVoiceRecording());
        btnAddImage.setOnClickListener(v -> showImageOptions());

        // Instant encryption for text changes
        etEntry.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable s) {
                // Auto-save text entry after a brief delay
                timerHandler.removeCallbacks(autoSaveRunnable);
                if (!TextUtils.isEmpty(s.toString().trim())) {
                    tvSaveStatus.setText("Auto-saving in 2 seconds...");
                    tvSaveStatus.setVisibility(View.VISIBLE);
                    timerHandler.postDelayed(autoSaveRunnable, 2000); // 2 second delay
                } else {
                    tvSaveStatus.setVisibility(View.GONE);
                }
            }
        });
    }

    private void showDatePickerDialog() {
        DatePickerDialog.OnDateSetListener listener = (view, year, month, dayOfMonth) -> {
            selectedDateCalendar.set(year, month, dayOfMonth);
            currentDateKey = DATE_FORMAT.format(selectedDateCalendar.getTime());
            tvSelectedDate.setText("Entry for " + currentDateKey + " [Tap to change date]");
            if (calendarView != null) {
                calendarView.setDate(selectedDateCalendar.getTimeInMillis(), false, true);
                calendarView.setVisibility(View.GONE);
            }
            loadDiaryEntries();
        };

        DatePickerDialog dialog = new DatePickerDialog(this,
            listener,
            selectedDateCalendar.get(Calendar.YEAR),
            selectedDateCalendar.get(Calendar.MONTH),
            selectedDateCalendar.get(Calendar.DAY_OF_MONTH));
        dialog.show();
    }

    private Runnable autoSaveRunnable = this::saveTextEntry;

    private void setupVoiceRecorder() {
        voiceRecorder.setRecordingListener(new VoiceRecorderManager.RecordingListener() {
            @Override
            public void onRecordingStarted() {
                isRecording = true;
                btnAddVoice.setText("Stop Recording");
                startRecordingTimer();
                Toast.makeText(EncryptedDiaryActivity.this, "Recording started", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onRecordingStopped(String filePath, long duration) {
                isRecording = false;
                btnAddVoice.setText("Add Voice Note");
                stopRecordingTimer();
                addVoiceEntry(filePath, duration);
                Toast.makeText(EncryptedDiaryActivity.this, "Voice note added", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onRecordingError(String error) {
                isRecording = false;
                btnAddVoice.setText("Add Voice Note");
                stopRecordingTimer();
                Toast.makeText(EncryptedDiaryActivity.this, "Recording error: " + error, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void startRecordingTimer() {
        recordingStartTime = System.currentTimeMillis();
        timerRunnable = () -> {
            long elapsed = System.currentTimeMillis() - recordingStartTime;
            // Could update a timer display here
        };
        timerHandler.post(timerRunnable);
    }

    private void stopRecordingTimer() {
        if (timerRunnable != null) {
            timerHandler.removeCallbacks(timerRunnable);
            timerRunnable = null;
        }
    }

    private void toggleVoiceRecording() {
        if (!hasAudioPermission()) {
            requestAudioPermission();
            return;
        }

        if (isRecording) {
            voiceRecorder.stopRecording();
        } else {
            voiceRecorder.startRecording();
        }
    }

    private void showImageOptions() {
        if (!hasCameraPermission()) {
            requestCameraPermission();
            return;
        }

        String[] options = {"Take Photo", "Choose from Gallery"};
        new AlertDialog.Builder(this)
            .setTitle("Add Image")
            .setItems(options, (dialog, which) -> {
                if (which == 0) {
                    takePhoto();
                } else {
                    pickImage();
                }
            })
            .show();
    }

    private void takePhoto() {
        cameraLauncher.launch(null);
    }

    private void pickImage() {
        imagePickerLauncher.launch("image/*");
    }

    private void saveTextEntry() {
        String text = etEntry.getText().toString().trim();
        if (TextUtils.isEmpty(text)) return;

        try {
            // Remove existing text entry for this date
            currentEntries.removeIf(entry -> entry.type == DiaryEntry.Type.TEXT);

            // Encrypt and add new text entry
            String encrypted = cryptoManager.encrypt(text);
            JSONObject metadata = new JSONObject();
            metadata.put("length", text.length());

            DiaryEntry entry = new DiaryEntry(DiaryEntry.Type.TEXT, encrypted,
                System.currentTimeMillis(), metadata.toString());
            currentEntries.add(entry);

            saveDiaryEntries();
            tvSaveStatus.setText("✓ Text saved securely");
            tvSaveStatus.setVisibility(View.VISIBLE);
            // Hide status after 3 seconds
            timerHandler.postDelayed(() -> tvSaveStatus.setVisibility(View.GONE), 3000);
        } catch (Exception e) {
            tvSaveStatus.setText("❌ Failed to save");
            tvSaveStatus.setVisibility(View.VISIBLE);
            timerHandler.postDelayed(() -> tvSaveStatus.setVisibility(View.GONE), 3000);
        }
    }

    private void addVoiceEntry(String filePath, long duration) {
        try {
            File voiceFile = new File(filePath);
            byte[] voiceData = readAllBytes(new FileInputStream(voiceFile));

            // Encrypt voice data
            String encrypted = cryptoManager.encrypt(Base64.encodeToString(voiceData, Base64.NO_WRAP));

            JSONObject metadata = new JSONObject();
            metadata.put("duration", duration);
            metadata.put("format", "m4a");
            metadata.put("size", voiceData.length);

            DiaryEntry entry = new DiaryEntry(DiaryEntry.Type.VOICE, encrypted,
                System.currentTimeMillis(), metadata.toString());
            currentEntries.add(entry);

            saveDiaryEntries();
            displayEntries();

            // Clean up temp file
            voiceFile.delete();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to save voice entry", Toast.LENGTH_SHORT).show();
        }
    }

    private void addImageEntry(Bitmap bitmap) {
        try {
            // Compress and convert to bytes
            ByteArrayOutputStream stream = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream);
            byte[] imageData = stream.toByteArray();

            // Encrypt image data
            String encrypted = cryptoManager.encrypt(Base64.encodeToString(imageData, Base64.NO_WRAP));

            JSONObject metadata = new JSONObject();
            metadata.put("width", bitmap.getWidth());
            metadata.put("height", bitmap.getHeight());
            metadata.put("format", "jpeg");
            metadata.put("size", imageData.length);

            DiaryEntry entry = new DiaryEntry(DiaryEntry.Type.IMAGE, encrypted,
                System.currentTimeMillis(), metadata.toString());
            currentEntries.add(entry);

            saveDiaryEntries();
            displayEntries();
            Toast.makeText(this, "Image added to diary", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to save image entry", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadDiaryEntries() {
        loadDiaryEntries(false);
    }

    private void loadDiaryEntries(boolean editMode) {
        currentEntries.clear();
        llEntries.removeAllViews();

        try {
            File folder = new File(getFilesDir(), DIARY_FOLDER);
            File file = new File(folder, currentDateKey + ".json.enc");
            if (!file.exists()) {
                etEntry.setText("");
                return;
            }

            InputStream inputStream = new FileInputStream(file);
            byte[] encryptedBytes = readAllBytes(inputStream);
            inputStream.close();

            String encryptedString = new String(encryptedBytes, java.nio.charset.StandardCharsets.ISO_8859_1);
            String decryptedJson = cryptoManager.decrypt(encryptedString);

            JSONArray entriesArray = new JSONArray(decryptedJson);
            for (int i = 0; i < entriesArray.length(); i++) {
                JSONObject entryObj = entriesArray.getJSONObject(i);
                DiaryEntry.Type type = DiaryEntry.Type.valueOf(entryObj.getString("type"));
                String content = entryObj.getString("content");
                long timestamp = entryObj.getLong("timestamp");
                String metadata = entryObj.optString("metadata", "{}");

                currentEntries.add(new DiaryEntry(type, content, timestamp, metadata));
            }

            displayEntries();

            if (editMode) {
                for (DiaryEntry entry : currentEntries) {
                    if (entry.type == DiaryEntry.Type.TEXT) {
                        String decryptedText = cryptoManager.decrypt(entry.content);
                        etEntry.setText(decryptedText);
                        tvSaveStatus.setText("✓ Entry loaded");
                        tvSaveStatus.setVisibility(View.VISIBLE);
                        timerHandler.postDelayed(() -> tvSaveStatus.setVisibility(View.GONE), 2000);
                        break;
                    }
                }
            } else {
                etEntry.setText("");
            }
        } catch (Exception e) {
            etEntry.setText("");
            Toast.makeText(this, "Could not load entries", Toast.LENGTH_SHORT).show();
        }
    }

    private void displayEntries() {
        llEntries.removeAllViews();

        for (DiaryEntry entry : currentEntries) {
            if (entry.type == DiaryEntry.Type.TEXT) continue; // Text is shown in EditText

            View entryView = createEntryView(entry);
            llEntries.addView(entryView);
        }
    }

    private View createEntryView(DiaryEntry entry) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setPadding(16, 8, 16, 8);

        TextView tvType = new TextView(this);
        tvType.setTextSize(14);
        tvType.setTextColor(getResources().getColor(android.R.color.black));

        TextView tvTime = new TextView(this);
        tvTime.setTextSize(12);
        tvTime.setTextColor(getResources().getColor(android.R.color.darker_gray));
        tvTime.setText(TIMESTAMP_FORMAT.format(new Date(entry.timestamp)));

        Button btnPlay = new Button(this);
        btnPlay.setText("▶");
        btnPlay.setOnClickListener(v -> playEntry(entry));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.weight = 1;

        switch (entry.type) {
            case VOICE:
                tvType.setText("Voice Note");
                layout.addView(tvType, params);
                layout.addView(tvTime);
                layout.addView(btnPlay);
                break;
            case IMAGE:
                tvType.setText("Image");
                layout.addView(tvType, params);
                layout.addView(tvTime);
                layout.addView(btnPlay);
                break;
        }

        return layout;
    }

    private void playEntry(DiaryEntry entry) {
        try {
            switch (entry.type) {
                case VOICE:
                    playVoiceEntry(entry);
                    break;
                case IMAGE:
                    showImageEntry(entry);
                    break;
            }
        } catch (Exception e) {
            Toast.makeText(this, "Failed to play entry", Toast.LENGTH_SHORT).show();
        }
    }

    private void playVoiceEntry(DiaryEntry entry) throws Exception {
        String decryptedBase64 = cryptoManager.decrypt(entry.content);
        byte[] voiceData = Base64.decode(decryptedBase64, Base64.DEFAULT);

        File tempFile = new File(getCacheDir(), "temp_voice.m4a");
        FileOutputStream fos = new FileOutputStream(tempFile);
        fos.write(voiceData);
        fos.close();

        MediaPlayer mediaPlayer = new MediaPlayer();
        mediaPlayer.setDataSource(tempFile.getAbsolutePath());
        mediaPlayer.prepare();
        mediaPlayer.start();

        mediaPlayer.setOnCompletionListener(mp -> {
            mp.release();
            tempFile.delete();
        });

        Toast.makeText(this, "Playing voice note", Toast.LENGTH_SHORT).show();
    }

    private void showImageEntry(DiaryEntry entry) throws Exception {
        String decryptedBase64 = cryptoManager.decrypt(entry.content);
        byte[] imageData = Base64.decode(decryptedBase64, Base64.DEFAULT);

        Bitmap bitmap = BitmapFactory.decodeByteArray(imageData, 0, imageData.length);

        ImageView imageView = new ImageView(this);
        imageView.setImageBitmap(bitmap);
        imageView.setAdjustViewBounds(true);
        imageView.setMaxWidth(800);
        imageView.setMaxHeight(600);

        new AlertDialog.Builder(this)
            .setTitle("Diary Image")
            .setView(imageView)
            .setPositiveButton("Close", null)
            .show();
    }

    private void saveDiaryEntries() {
        try {
            JSONArray entriesArray = new JSONArray();
            for (DiaryEntry entry : currentEntries) {
                JSONObject entryObj = new JSONObject();
                entryObj.put("type", entry.type.name());
                entryObj.put("content", entry.content);
                entryObj.put("timestamp", entry.timestamp);
                entryObj.put("metadata", entry.metadata);
                entriesArray.put(entryObj);
            }

            String jsonString = entriesArray.toString();
            String encrypted = cryptoManager.encrypt(jsonString);

            File folder = new File(getFilesDir(), DIARY_FOLDER);
            if (!folder.exists()) folder.mkdirs();
            File file = new File(folder, currentDateKey + ".json.enc");

            FileOutputStream outputStream = new FileOutputStream(file);
            outputStream.write(encrypted.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            outputStream.close();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to save entries", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAudioPermission() {
        ActivityCompat.requestPermissions(this,
            new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST_CODE);
    }

    private void requestCameraPermission() {
        ActivityCompat.requestPermissions(this,
            new String[]{Manifest.permission.CAMERA}, PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Permission granted", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Permission required for this feature", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "View All Entries").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            startActivity(new Intent(this, ViewAllDiariesActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private byte[] readAllBytes(InputStream inputStream) throws Exception {
        byte[] buffer = new byte[8192];
        int bytesRead;
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        while ((bytesRead = inputStream.read(buffer)) != -1) {
            output.write(buffer, 0, bytesRead);
        }
        return output.toByteArray();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (voiceRecorder != null) {
            voiceRecorder.release();
        }
        timerHandler.removeCallbacksAndMessages(null);
    }
}
