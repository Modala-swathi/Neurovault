package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.SecretSharing;
import com.example.stegovaultmp.database.FileItem;
import com.example.stegovaultmp.database.VaultDatabase;
import com.example.stegovaultmp.utils.AuditLogger;
import com.example.stegovaultmp.network.SwarmManager; // 🔥 ADDED

import android.content.ContentValues;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

public class SplitKeyFilesActivity extends BaseSecureActivity implements FileAdapter.OnFileClickListener {

    private FileAdapter adapter;
    private VaultDatabase database;
    private String sessionKeyBase64;
    private int currentSendIndex = 0;
    private List<File> pendingShares;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_split_key_files);

        Toolbar toolbar = findViewById(R.id.toolbarSplitKeyFiles);
        setSupportActionBar(toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        sessionKeyBase64 = getIntent().getStringExtra(VaultActivity.EXTRA_SESSION_KEY_BASE64);
        database = VaultDatabase.getDatabase(this);

        RecyclerView rv = findViewById(R.id.rvSplitKeyFiles);
        rv.setLayoutManager(new GridLayoutManager(this, 2));

        adapter = new FileAdapter(null);
        adapter.setOnFileClickListener(this);
        rv.setAdapter(adapter);

        loadFiles();

        // 🔥 SWARM LOG
        AuditLogger.logEvent(this,
                "SWARM",
                "SplitKeyFilesActivity initialized");

        AuditLogger.log(this,
                "File split system initialized with integrity protection");
    }
    private void loadFiles() {
        new Thread(() -> {
            List<FileItem> files = database.fileDao().getRealFiles();

            runOnUiThread(() -> {
                adapter.updateFiles(files);

                if (files.isEmpty()) {
                    Toast.makeText(this, "No files in vault", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    // =========================================================
    // HASH (UNCHANGED)
    // =========================================================
    private String generateSHA256(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(data);

        StringBuilder hexString = new StringBuilder();
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) hexString.append('0');
            hexString.append(hex);
        }
        return hexString.toString();
    }

    // =========================================================
    // SHARE SENDING FLOW (UNCHANGED + LOGGING)
    // =========================================================
    private void sendSequentially(List<File> files) {

        pendingShares = files.subList(0, 2);
        currentSendIndex = 0;

        AuditLogger.logEvent(this,
                "DISTRIBUTION",
                "Starting sequential share distribution");

        sendNextShare();
    }

    private void sendNextShare() {

        if (currentSendIndex >= 2) {

            AuditLogger.logEvent(this,
                    "DISTRIBUTION",
                    "Share distribution completed (2 sent, 1 local)");

            Toast.makeText(this,
                    "2 shares sent. Share 3 kept safely in device.",
                    Toast.LENGTH_LONG).show();

            return;
        }

        File shareFile = pendingShares.get(currentSendIndex);

        Uri uri = FileProvider.getUriForFile(
                this,
                "com.example.stegovaultmp.fileprovider",
                shareFile
        );

        AuditLogger.logEvent(this,
                "DISTRIBUTION",
                "Sending share " + (currentSendIndex + 1));

        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/zip");

        // ✅ ONLY FILE ATTACHMENT (MANDATORY)
        intent.putExtra(Intent.EXTRA_STREAM, uri);

        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        startActivity(Intent.createChooser(intent,
                "Send Share " + (currentSendIndex + 1)));

        currentSendIndex++;
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (pendingShares != null && currentSendIndex > 0 && currentSendIndex < 2) {
            new android.os.Handler().postDelayed(this::sendNextShare, 800);
        }
    }

    // =========================================================
    // FILE CLICK (CORE LOGIC + SWARM ENHANCED)
    // =========================================================
    @Override
    public void onFileClick(FileItem file) {

        if (sessionKeyBase64 == null || sessionKeyBase64.isEmpty()) {
            Toast.makeText(this, "Session key missing", Toast.LENGTH_SHORT).show();
            return;
        }

        new Thread(() -> {

            try {

                byte[] keyBytes = Base64.decode(sessionKeyBase64, Base64.NO_WRAP);
                String sessionId = "SESSION_" + System.currentTimeMillis();

                String keyHash = generateSHA256(keyBytes);

                file.addStatusTag("Split");
                database.fileDao().updateFile(file);

                // 🔥 SWARM LOG
                AuditLogger.logEvent(this,
                        "SWARM",
                        "Key split initiated for session: " + sessionId);

                List<String> shares =
                        SecretSharing.splitKey(keyBytes, 3, 2, sessionId);

                AuditLogger.logEvent(this,
                        "SECURITY",
                        "3 shares generated (threshold=2)");

                File sourceStego = new File(file.filePath);

                if (!sourceStego.exists()) {

                    runOnUiThread(() ->
                            Toast.makeText(this,
                                    "Stego file missing",
                                    Toast.LENGTH_SHORT).show());

                    return;
                }

                byte[] stegoBytes;

                try (FileInputStream fis = new FileInputStream(sourceStego);
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {

                    byte[] buffer = new byte[4096];
                    int len;

                    while ((len = fis.read(buffer)) != -1) {
                        bos.write(buffer, 0, len);
                    }

                    stegoBytes = bos.toByteArray();
                }

                File outDir = new File(getFilesDir(), "split_bundles");
                if (!outDir.exists()) outDir.mkdirs();

                List<File> zipFiles = new ArrayList<>();

                for (int i = 0; i < 3; i++) {

                    File zip = new File(outDir,
                            "share_" + (i + 1) + "_" + sessionId + ".zip");

                    java.util.zip.ZipOutputStream zos =
                            new java.util.zip.ZipOutputStream(
                                    new FileOutputStream(zip));

                    zos.putNextEntry(new java.util.zip.ZipEntry("share.txt"));
                    zos.write(shares.get(i).getBytes());
                    zos.closeEntry();

                    zos.putNextEntry(new java.util.zip.ZipEntry("stego_image.png"));
                    zos.write(stegoBytes);
                    zos.closeEntry();

                    String payloadHash = generateSHA256(stegoBytes);

                    String meta =
                            "{"
                                    + "\"originalName\":\"" + file.fileName + "\","
                                    + "\"iv\":\"" + file.iv + "\","
                                    + "\"sessionId\":\"" + sessionId + "\","
                                    + "\"threshold\":2,"
                                    + "\"keyHash\":\"" + keyHash + "\","
                                    + "\"payloadHash\":\"" + payloadHash + "\""
                                    + "}";

                    zos.putNextEntry(new java.util.zip.ZipEntry("metadata.json"));
                    zos.write(meta.getBytes());
                    zos.closeEntry();

                    zos.close();

                    zipFiles.add(zip);

                    // 🔥 SWARM LOG PER SHARE
                    AuditLogger.logEvent(this,
                            "SWARM",
                            "Share " + (i + 1) + " created");
                }

                runOnUiThread(() -> {

                    try {
                        File localBundle = zipFiles.get(2);
                        saveBundleToDownloads(localBundle);

                        AuditLogger.logEvent(this,
                                "DISTRIBUTION",
                                "Backup share saved locally");

                        Toast.makeText(this,
                                "Backup share saved with integrity hash",
                                Toast.LENGTH_LONG).show();

                    } catch (Exception e) {
                        Toast.makeText(this,
                                "Failed to save backup: " + e.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }

                    sendSequentially(zipFiles);
                });

            } catch (Exception e) {

                runOnUiThread(() ->
                        Toast.makeText(this,
                                "Split failed: " + e.getMessage(),
                                Toast.LENGTH_LONG).show());

                AuditLogger.logEvent(this,
                        "SECURITY",
                        "Split failed: " + e.getMessage());
            }
        }).start();
    }

    // =========================================================
    // REST OF YOUR CODE (UNCHANGED)
    // =========================================================

    private void saveBundleToDownloads(File zipFile) throws Exception {

        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, zipFile.getName());
        values.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
        values.put(MediaStore.Downloads.IS_PENDING, 1);

        Uri collection;

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            collection = MediaStore.Downloads
                    .getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        } else {
            collection = MediaStore.Files.getContentUri("external");
        }

        Uri uri = getContentResolver().insert(collection, values);

        if (uri == null) throw new Exception("Failed to create file");

        try (FileInputStream fis = new FileInputStream(zipFile);
             java.io.OutputStream os = getContentResolver().openOutputStream(uri)) {

            byte[] buffer = new byte[4096];
            int len;

            while ((len = fis.read(buffer)) != -1) {
                os.write(buffer, 0, len);
            }
        }

        values.clear();
        values.put(MediaStore.Downloads.IS_PENDING, 0);
        getContentResolver().update(uri, values, null, null);
    }

    @Override
    public void onFileLongClick(FileItem file) {
        onFileClick(file);
    }
}