package com.example.stegovaultmp.ui;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ViewAllDiariesActivity extends AppCompatActivity {

    private static final String TAG = "ViewAllDiariesActivity";
    private static final String DIARY_FOLDER = "diary";
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    private static final SimpleDateFormat DISPLAY_FORMAT = new SimpleDateFormat("MMM dd, yyyy", Locale.US);
    private static final SimpleDateFormat TIME_FORMAT = new SimpleDateFormat("HH:mm:ss", Locale.US);

    private CryptoManager cryptoManager;
    private ListView lvDiaries;
    private EditText etSearch;
    private DiaryAdapter adapter;
    private List<DiaryEntry> allDiaries;
    private List<DiaryEntry> filteredDiaries;

    private static class DiaryEntry {
        String date;
        String fileName;
        String preview;
        String title;
        int textLength;
        int mediaCount;

        DiaryEntry(String date, String fileName, String preview, String title, int textLength, int mediaCount) {
            this.date = date;
            this.fileName = fileName;
            this.preview = preview;
            this.title = title;
            this.textLength = textLength;
            this.mediaCount = mediaCount;
        }

        @Override
        public String toString() {
            return DISPLAY_FORMAT.format(parseDate(date)) + " - " + textLength + " chars, " + mediaCount + " media";
        }

        private static Date parseDate(String dateStr) {
            try {
                return DATE_FORMAT.parse(dateStr);
            } catch (Exception e) {
                return new Date();
            }
        }
    }

    private class DiaryAdapter extends ArrayAdapter<DiaryEntry> {
        DiaryAdapter(List<DiaryEntry> diaries) {
            super(ViewAllDiariesActivity.this, 0, diaries);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(getContext()).inflate(R.layout.item_diary_entry, parent, false);
            }

            DiaryEntry entry = getItem(position);
            TextView title = convertView.findViewById(R.id.tvDiaryTitle);
            TextView subtitle = convertView.findViewById(R.id.tvDiaryPreview);
            Button btnEdit = convertView.findViewById(R.id.btnEditDiary);

            String displayTitle = entry.title != null && !entry.title.isEmpty() ? entry.title : DISPLAY_FORMAT.format(parseDate(entry.date));
            title.setText(displayTitle);
            String preview = entry.preview.length() > 60 ? entry.preview.substring(0, 60) + "..." : entry.preview;
            if (preview.isEmpty()) {
                preview = "No text saved yet";
            }
            subtitle.setText(preview + " [" + entry.textLength + " chars, " + entry.mediaCount + " media]");

            btnEdit.setOnClickListener(v -> openEntryInEditor(entry.date));
            convertView.setOnClickListener(v -> showEntryDetails(entry));
            convertView.setClickable(true);
            return convertView;
        }

        private Date parseDate(String dateStr) {
            try {
                return DATE_FORMAT.parse(dateStr);
            } catch (Exception e) {
                return new Date();
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_view_all_diaries);

        CryptoManager.initializeContext(this);
        try {
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Encryption unavailable", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupToolbar();
        initializeViews();
        loadAllDiaries();
        setupSearch();
    }

    private void setupToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("NeuroVault");
            getSupportActionBar().setSubtitle("All Diary Entries");
        }
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void initializeViews() {
        lvDiaries = findViewById(R.id.lvDiaries);
        etSearch = findViewById(R.id.etSearch);

        allDiaries = new ArrayList<>();
        filteredDiaries = new ArrayList<>();
        adapter = new DiaryAdapter(filteredDiaries);
        lvDiaries.setAdapter(adapter);

        lvDiaries.setOnItemClickListener((parent, view, position, id) -> {
            DiaryEntry entry = filteredDiaries.get(position);
            showEntryDetails(entry);
        });

        lvDiaries.setOnItemLongClickListener((parent, view, position, id) -> {
            DiaryEntry entry = filteredDiaries.get(position);
            confirmDeleteEntry(entry);
            return true;
        });
    }

    private void setupSearch() {
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterDiaries(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    private void loadAllDiaries() {
        try {
            allDiaries.clear();

            File diaryFolder = new File(getFilesDir(), DIARY_FOLDER);
            if (!diaryFolder.exists()) {
                Toast.makeText(this, "No diary entries found", Toast.LENGTH_SHORT).show();
                return;
            }

            File[] files = diaryFolder.listFiles((dir, name) -> name.endsWith(".json.enc"));
            if (files == null || files.length == 0) {
                Toast.makeText(this, "No diary entries found", Toast.LENGTH_SHORT).show();
                return;
            }

            // Sort by date (newest first)
            Arrays.sort(files, (f1, f2) -> Long.compare(f2.lastModified(), f1.lastModified()));

            for (File file : files) {
                try {
                    String fileName = file.getName().replace(".json.enc", "");
                    String decrypted = decryptFile(file);
                    
                    JSONArray entriesArray = new JSONArray(decrypted);
                    String preview = "";
                    String title = "";
                    int textLength = 0;
                    int mediaCount = 0;

                    for (int i = 0; i < entriesArray.length(); i++) {
                        JSONObject entryObj = entriesArray.getJSONObject(i);
                        String type = entryObj.getString("type");

                        if ("TEXT".equals(type)) {
                            String content = entryObj.getString("content");
                            String decryptedText = cryptoManager.decrypt(content);
                            if (preview.isEmpty()) {
                                preview = decryptedText;
                            }
                            textLength += decryptedText.length();
                        } else {
                            mediaCount++;
                        }
                    }

                    // Try to get title from first text entry
                    if (entriesArray.length() > 0) {
                        for (int i = 0; i < entriesArray.length(); i++) {
                            JSONObject entryObj = entriesArray.getJSONObject(i);
                            if ("TEXT".equals(entryObj.getString("type"))) {
                                JSONObject metadata = entryObj.optJSONObject("metadata");
                                if (metadata != null && metadata.has("title")) {
                                    title = metadata.getString("title");
                                    break;
                                }
                            }
                        }
                    }

                    allDiaries.add(new DiaryEntry(fileName, fileName, preview, title, textLength, mediaCount));
                } catch (Exception e) {
                    Log.e(TAG, "Error loading diary: " + e.getMessage());
                }
            }

            // Sort by date (newest first)
            allDiaries.sort((a, b) -> parseDate(b.date).compareTo(parseDate(a.date)));
            filteredDiaries.addAll(allDiaries);
            adapter.notifyDataSetChanged();

            Toast.makeText(this, "Loaded " + allDiaries.size() + " diary entries", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Error loading diaries: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void filterDiaries(String query) {
        filteredDiaries.clear();
        if (query.isEmpty()) {
            filteredDiaries.addAll(allDiaries);
        } else {
            String lowerQuery = query.toLowerCase();
            for (DiaryEntry entry : allDiaries) {
                if (entry.date.toLowerCase().contains(lowerQuery) ||
                    entry.preview.toLowerCase().contains(lowerQuery)) {
                    filteredDiaries.add(entry);
                }
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void openEntryInEditor(String date) {
        Intent intent = new Intent(this, EncryptedDiaryActivity.class);
        intent.putExtra(EncryptedDiaryActivity.EXTRA_DIARY_DATE, date);
        intent.putExtra(EncryptedDiaryActivity.EXTRA_EDIT_MODE, true);
        startActivity(intent);
    }

    private void showEntryDetails(DiaryEntry entry) {
        try {
            File file = new File(getFilesDir(), DIARY_FOLDER + "/" + entry.fileName + ".json.enc");
            String decrypted = decryptFile(file);

            JSONArray entriesArray = new JSONArray(decrypted);

            // Create a scrollable layout for the full entry
            ScrollView scrollView = new ScrollView(this);
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(32, 16, 32, 16);
            scrollView.addView(layout);

            // Title
            String displayTitle = entry.title != null && !entry.title.isEmpty() ? entry.title : DISPLAY_FORMAT.format(parseDate(entry.date));
            TextView titleView = new TextView(this);
            titleView.setText(displayTitle);
            titleView.setTextSize(20);
            titleView.setTextColor(getResources().getColor(android.R.color.black));
            titleView.setPadding(0, 0, 0, 16);
            layout.addView(titleView);

            // Date
            TextView dateView = new TextView(this);
            dateView.setText("Date: " + DISPLAY_FORMAT.format(parseDate(entry.date)));
            dateView.setTextSize(14);
            dateView.setTextColor(getResources().getColor(android.R.color.darker_gray));
            dateView.setPadding(0, 0, 0, 16);
            layout.addView(dateView);

            // Process each entry
            for (int i = 0; i < entriesArray.length(); i++) {
                JSONObject entryObj = entriesArray.getJSONObject(i);
                String type = entryObj.getString("type");
                long timestamp = entryObj.getLong("timestamp");

                // Time stamp
                TextView timeView = new TextView(this);
                timeView.setText(TIME_FORMAT.format(new Date(timestamp)));
                timeView.setTextSize(12);
                timeView.setTextColor(getResources().getColor(android.R.color.darker_gray));
                timeView.setPadding(0, 8, 0, 4);
                layout.addView(timeView);

                if ("TEXT".equals(type)) {
                    String content = entryObj.getString("content");
                    String decryptedText = cryptoManager.decrypt(content);

                    TextView textView = new TextView(this);
                    textView.setText("📝 " + decryptedText);
                    textView.setTextSize(16);
                    textView.setTextColor(getResources().getColor(android.R.color.black));
                    textView.setPadding(16, 8, 16, 16);
                    textView.setBackgroundColor(getResources().getColor(android.R.color.white));
                    layout.addView(textView);

                } else if ("VOICE".equals(type)) {
                    Button playButton = new Button(this);
                    playButton.setText("🎵 Play Voice Note");
                    playButton.setOnClickListener(v -> playVoiceEntry(entryObj));
                    layout.addView(playButton);

                } else if ("IMAGE".equals(type)) {
                    Button viewButton = new Button(this);
                    viewButton.setText("🖼️ View Image");
                    viewButton.setOnClickListener(v -> showImageEntry(entryObj));
                    layout.addView(viewButton);
                }
            }

            new AlertDialog.Builder(this)
                .setView(scrollView)
                .setPositiveButton("Close", null)
                .show();

        } catch (Exception e) {
            Toast.makeText(this, "Error loading entry: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }


    private void playVoiceEntry(JSONObject entryObj) {
        try {
            String content = entryObj.getString("content");
            String decryptedBase64 = cryptoManager.decrypt(content);
            byte[] voiceData = Base64.decode(decryptedBase64, Base64.DEFAULT);

            File tempFile = new File(getCacheDir(), "temp_voice.m4a");
            FileOutputStream fos = new FileOutputStream(tempFile);
            fos.write(voiceData);
            fos.close();

            MediaPlayer mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(tempFile.getAbsolutePath());
            mediaPlayer.prepare();
            mediaPlayer.start();

            Toast.makeText(this, "Playing voice note...", Toast.LENGTH_SHORT).show();

            mediaPlayer.setOnCompletionListener(mp -> {
                mp.release();
                tempFile.delete();
                Toast.makeText(ViewAllDiariesActivity.this, "Voice note finished", Toast.LENGTH_SHORT).show();
            });

        } catch (Exception e) {
            Toast.makeText(this, "Error playing voice: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void showImageEntry(JSONObject entryObj) {
        try {
            String content = entryObj.getString("content");
            String decryptedBase64 = cryptoManager.decrypt(content);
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

        } catch (Exception e) {
            Toast.makeText(this, "Error showing image: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDeleteEntry(DiaryEntry entry) {
        new AlertDialog.Builder(this)
            .setTitle("Delete Entry?")
            .setMessage("Delete entry from " + DISPLAY_FORMAT.format(parseDate(entry.date)) + "?")
            .setPositiveButton("Delete", (dialog, which) -> deleteEntry(entry))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void deleteEntry(DiaryEntry entry) {
        try {
            File file = new File(getFilesDir(), DIARY_FOLDER + "/" + entry.fileName + ".json.enc");
            if (file.delete()) {
                allDiaries.remove(entry);
                filteredDiaries.remove(entry);
                adapter.notifyDataSetChanged();
                Toast.makeText(this, "Entry deleted", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Error deleting entry: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private String decryptFile(File file) throws Exception {
        FileInputStream fis = new FileInputStream(file);
        byte[] encryptedBytes = readAllBytes(fis);
        fis.close();

        String encryptedString = new String(encryptedBytes, StandardCharsets.ISO_8859_1);
        return cryptoManager.decrypt(encryptedString);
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

    private Date parseDate(String dateStr) {
        try {
            return DATE_FORMAT.parse(dateStr);
        } catch (Exception e) {
            return new Date();
        }
    }
}
