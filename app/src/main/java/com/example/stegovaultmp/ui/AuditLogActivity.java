package com.example.stegovaultmp.ui;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import android.content.res.Configuration;
import android.graphics.Color;
public class AuditLogActivity extends BaseSecureActivity {

    private TextView txtLogs;

    // Represents one audit log record
    private static class LogEntry {
        String date;
        String time;
        String action;
        String timestamp;

        LogEntry(String date, String time, String action, String timestamp) {
            this.date = date;
            this.time = time;
            this.action = action;
            this.timestamp = timestamp;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_audit_log);

        // Toolbar setup
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        toolbar.setNavigationOnClickListener(v -> finish());

        txtLogs = findViewById(R.id.txtLogs);
        applyThemeColors();
        loadLogs();
    }
    private void applyThemeColors() {

        int nightModeFlags =
                getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK;

        if (nightModeFlags == Configuration.UI_MODE_NIGHT_YES) {

            // DARK MODE
            txtLogs.setTextColor(Color.parseColor("#EAEAEA"));

            getWindow().getDecorView().setBackgroundColor(
                    Color.parseColor("#121212")
            );

        } else {

            // LIGHT MODE
            txtLogs.setTextColor(Color.parseColor("#222222"));

            getWindow().getDecorView().setBackgroundColor(
                    Color.parseColor("#FFFFFF")
            );
        }
    }
    @Override
    protected void onResume() {
        super.onResume();
        loadLogs();
    }

    private void loadLogs() {
        try {
            File file = new File(getFilesDir(), "audit_log.txt");

            if (!file.exists()) {
                txtLogs.setText("No activity recorded yet.");
                return;
            }

            BufferedReader reader = new BufferedReader(new FileReader(file));
            String line;
            List<LogEntry> entries = new ArrayList<>();

            SimpleDateFormat inputFormat =
                    new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

            SimpleDateFormat outputDate =
                    new SimpleDateFormat("dd MMMM yyyy", Locale.getDefault());

            SimpleDateFormat outputTime =
                    new SimpleDateFormat("hh:mm a", Locale.getDefault());

            while ((line = reader.readLine()) != null) {

                // Expected format:
                // 2026-05-09 14:32:45 Secret image extracted
                if (line.length() < 20) {
                    continue;
                }

                try {
                    String timestamp = line.substring(0, 19);
                    String action = line.substring(20).trim();

                    Date dateObj = inputFormat.parse(timestamp);
                    if (dateObj == null) continue;

                    String displayDate = outputDate.format(dateObj);
                    String displayTime = outputTime.format(dateObj);

                    entries.add(new LogEntry(
                            displayDate,
                            displayTime,
                            action,
                            timestamp
                    ));

                } catch (Exception ignored) {
                    // Skip malformed entries
                }
            }

            reader.close();

            if (entries.isEmpty()) {
                txtLogs.setText("No activity recorded yet.");
                return;
            }

            // Sort newest first
            Collections.sort(entries, new Comparator<LogEntry>() {
                @Override
                public int compare(LogEntry a, LogEntry b) {
                    return b.timestamp.compareTo(a.timestamp);
                }
            });

            // Group by date
            Map<String, StringBuilder> grouped = new LinkedHashMap<>();

            for (LogEntry entry : entries) {
                if (!grouped.containsKey(entry.date)) {
                    grouped.put(entry.date, new StringBuilder());
                }

                grouped.get(entry.date)
                        .append("⏱\uFE0F ")
                        .append(entry.time)
                        .append("  —  ")
                        .append(entry.action)
                        .append("\n\n");
            }

            // Build display text
            StringBuilder finalText = new StringBuilder();

            for (Map.Entry<String, StringBuilder> group : grouped.entrySet()) {
                finalText.append(group.getKey().toUpperCase(Locale.getDefault()))
                        .append("\n")
                        .append("\n\n")
                        .append(group.getValue());
            }

            txtLogs.setText(finalText.toString().trim());

        } catch (Exception e) {
            txtLogs.setText("Unable to load activity history.");
        }
    }
}