package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.FileProvider;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.ai.StegoHelper;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.database.FileItem;
import com.example.stegovaultmp.database.VaultDatabase;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class ReceivedFilesActivity extends BaseSecureActivity {

    public static final String EXTRA_INBOX_TYPE = "extra_inbox_type";
    public static final String EXTRA_TITLE = "extra_title";
    public static final String INBOX_TRUST = "trust";
    public static final String INBOX_RECOVER = "recover";

    private ListView lvReceived;
    private TextView tvEmpty;
    private final List<File> receivedStegoFiles = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private CryptoManager cryptoManager;
    private VaultDatabase database;
    private static byte[] recoveredKey;
    private static String activeSessionId;
    private static String globalSessionId;

    private String inboxDirName = null;
    private String inboxTitle = null;
    public static void setRecoveredKey(byte[] key) {
        recoveredKey = key;
    }
    public static class AppPaths {
        public static final String TRUST_INBOX = "trust_ring_received";
        public static final String RECOVER_INBOX = "recover_key_received";
        // Backward compatibility
        public static final String INBOX = TRUST_INBOX;
    }
    public static byte[] getRecoveredKey() {
        return recoveredKey;
    }

    public static Intent createIntent(android.content.Context context, String inboxType) {
        Intent i = new Intent(context, ReceivedFilesActivity.class);
        i.putExtra(EXTRA_INBOX_TYPE, inboxType);
        if (INBOX_RECOVER.equals(inboxType)) {
            i.putExtra(EXTRA_TITLE, "Recovered Files");
        } else {
            i.putExtra(EXTRA_TITLE, "Trust Received Files");
        }
        return i;
    }

    private void applyInboxFromIntent() {
        Intent intent = getIntent();
        String type = intent != null ? intent.getStringExtra(EXTRA_INBOX_TYPE) : null;
        inboxTitle = intent != null ? intent.getStringExtra(EXTRA_TITLE) : null;

        if (INBOX_RECOVER.equals(type)) {
            inboxDirName = AppPaths.RECOVER_INBOX;
            if (inboxTitle == null || inboxTitle.trim().isEmpty()) inboxTitle = "Recovered Files";
        } else {
            inboxDirName = AppPaths.TRUST_INBOX;
            if (inboxTitle == null || inboxTitle.trim().isEmpty()) inboxTitle = "Trust Received Files";
        }
    }
    private final ActivityResultLauncher<Intent> importBundleLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {

                        if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                            Toast.makeText(this, "No file selected", Toast.LENGTH_SHORT).show();
                            return;
                        }

                        Uri uri = result.getData().getData();
                        if (uri == null) {
                            Toast.makeText(this, "Invalid file URI", Toast.LENGTH_SHORT).show();
                            return;
                        }

                        try {
                            // 🔥 IMPORTANT: persist permission so ZIP can be read in background thread
                            final int takeFlags =
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;

                            getContentResolver().takePersistableUriPermission(uri, takeFlags);

                            Log.d("ZIP_IMPORT", "Selected URI: " + uri.toString());

                            importBundle(uri);

                        } catch (Exception e) {
                            Toast.makeText(this,
                                    "Permission error: " + e.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                    }
            );
    private void autoDecryptTargetFile(String targetName) {

        for (File file : receivedStegoFiles) {
            // Check if filename contains target (with timestamp prefix)
            if (file.getName().contains(targetName)) {
                decryptAndOpen(file);
                return;
            }
            // Also check metadata for original name
            try {
                Meta meta = loadMeta(file);
                if (meta.originalName != null && meta.originalName.equals(targetName)) {
                    decryptAndOpen(file);
                    return;
                }
            } catch (Exception e) {
                // Ignore, continue to next file
            }
        }

        Toast.makeText(this, "Matching file not found", Toast.LENGTH_LONG).show();
    }
    private void autoDecryptLatestFile() {
        if (receivedStegoFiles.isEmpty()) {
            Toast.makeText(this, "No received files to decrypt", Toast.LENGTH_SHORT).show();
            return;
        }

        // 🔥 Pick latest file
        File latestFile = null;

        for(File f : receivedStegoFiles){
            if(f.getName().endsWith("_stego.png")){
                latestFile=f;
                break; // list already sorted newest first
            }
        }

        if (latestFile == null) {
            Toast.makeText(this, "No stego files found", Toast.LENGTH_SHORT).show();
            return;
        }

        Toast.makeText(this, "Decrypting latest file...", Toast.LENGTH_SHORT).show();

        decryptAndOpen(latestFile);
    }
    private String extractSession(File file) {
        String name = file.getName();
        // expects format: SESSION_XXXX_timestamp_name_stego.png
        if (name.contains("SESSION_")) {
            return name.substring(name.indexOf("SESSION_"), name.indexOf("_", name.indexOf("SESSION_")));
        }
        return null;
    }
    private void saveExternalFile(Uri uri) {
        new Thread(() -> {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                byte[] data = readAllFromStream(is);

                File dir = new File(getFilesDir(), inboxDirName == null ? AppPaths.TRUST_INBOX : inboxDirName);
                if (!dir.exists()) dir.mkdirs();

                File out = new File(dir, System.currentTimeMillis() + "_external_file");
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(data);
                }

                runOnUiThread(() -> {
                    Toast.makeText(this, "File received", Toast.LENGTH_SHORT).show();
                    loadReceivedFiles();
                });

            } catch (Exception e) {
                runOnUiThread(() ->
                        Toast.makeText(this, "Receive failed", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }
    private void saveSharedFile(Uri uri) {
        new Thread(() -> {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                byte[] data = readAllFromStream(is);

                File dir = new File(getFilesDir(), inboxDirName == null ? AppPaths.TRUST_INBOX : inboxDirName);
                if (!dir.exists()) dir.mkdirs();

                File out = new File(dir, System.currentTimeMillis() + "_share.txt");

                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(data);
                }

                runOnUiThread(() -> {
                    Toast.makeText(this, "Share received", Toast.LENGTH_SHORT).show();
                    loadReceivedFiles();
                });

            } catch (Exception e) {
                runOnUiThread(() ->
                        Toast.makeText(this, "Import failed", Toast.LENGTH_SHORT).show()
                );
            }
        }).start();
    }
    private void handleIncomingIntent() {
        Intent intent = getIntent();
        if (Intent.ACTION_SEND.equals(intent.getAction()) && intent.getType() != null) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null) {
                saveExternalFile(uri);
            }
        }
    }
    private void handleIncomingShare() {
        Intent intent = getIntent();

        if (Intent.ACTION_SEND.equals(intent.getAction()) && intent.getType() != null) {

            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);

            if (uri != null) {
                saveSharedFile(uri);
            }
        }
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_received_files);

        applyInboxFromIntent();

        Toolbar toolbar = findViewById(R.id.toolbarReceived);
        setSupportActionBar(toolbar);
        handleIncomingIntent();
        handleIncomingShare();
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("NeuroVault");
            getSupportActionBar().setSubtitle(inboxTitle == null ? "Received Files" : inboxTitle);
        }

        lvReceived = findViewById(R.id.lvReceivedFiles);
        tvEmpty = findViewById(R.id.tvEmptyReceived);

        try {
            CryptoManager.initializeContext(this);
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Crypto init failed", Toast.LENGTH_SHORT).show();
        }

        database = VaultDatabase.getDatabase(this);

        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                TextView tv = view.findViewById(android.R.id.text1);
                if (tv != null) {
                    tv.setTextColor(Color.parseColor("#EDEBFF"));
                    tv.setTextSize(15f);
                    tv.setPadding(22, 22, 22, 22);
                }
                view.setBackgroundResource(R.drawable.bg_stat_card);
                return view;
            }
        };
        lvReceived.setAdapter(adapter);

        lvReceived.setOnItemClickListener((parent, view, position, id) -> {
            File selected = receivedStegoFiles.get(position);
            showOptions(selected);
        });

        // FIRST load files
        loadReceivedFiles();

        // THEN auto decrypt
        byte[] passedKey =
                getIntent().getByteArrayExtra(
                        "RECOVERED_KEY"
                );

        if(passedKey!=null){
            setRecoveredKey(passedKey);
        }
        boolean autoDecrypt = getIntent().getBooleanExtra("AUTO_DECRYPT", false);
        String targetFile = getIntent().getStringExtra("TARGET_FILE");

        if (autoDecrypt) {
            getIntent().removeExtra("AUTO_DECRYPT");

            if (targetFile != null) {
                autoDecryptTargetFile(targetFile);
            } else {
                autoDecryptLatestFile();
            }
        }

    }
    private void openBundlePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        importBundleLauncher.launch(intent);
    }

    private void importBundle(Uri zipUri) {
        new Thread(() -> {
            try {

                byte[] payloadBytes = null;
                String payloadName = null;
                String metaJson = null;

                try (InputStream is = getContentResolver().openInputStream(zipUri);
                     ZipInputStream zis = new ZipInputStream(is)) {

                    ZipEntry entry;

                    while ((entry = zis.getNextEntry()) != null) {

                        String name = entry.getName();

                        if (name.equals("metadata.json")) {
                            metaJson = new String(readAllFromStream(zis), StandardCharsets.UTF_8);
                        } else if (payloadBytes == null) {
                            payloadName = name;
                            payloadBytes = readAllFromStream(zis);
                        }

                        zis.closeEntry();
                    }
                }

                if (payloadBytes == null) {
                    throw new Exception("Missing payload in bundle");
                }

                JSONObject meta = metaJson != null ? new JSONObject(metaJson) : null;
                String sessionId = meta != null ? meta.optString("sessionId", null) : null;
                String originalName = meta != null
                        ? meta.optString("name", meta.optString("originalName", null))
                        : null;
                String dbIv = meta != null ? meta.optString("iv", "") : "";

                if (sessionId != null) {
                    if (globalSessionId == null) {
                        globalSessionId = sessionId;
                    } else if (!globalSessionId.equals(sessionId)) {
                        throw new Exception("Session mismatch between bundles");
                    }
                }

                File dir = new File(getFilesDir(), inboxDirName == null ? AppPaths.TRUST_INBOX : inboxDirName);
                if (!dir.exists()) dir.mkdirs();

                // Use original file name if available, otherwise use timestamp
                String baseName = (originalName != null && !originalName.isEmpty())
                        ? originalName
                        : (payloadName != null ? payloadName : "bundle");

                String extension = "";
                int payloadDot = payloadName != null ? payloadName.lastIndexOf('.') : -1;
                if (payloadDot > 0) {
                    extension = payloadName.substring(payloadDot);
                }
                int baseDot = baseName.lastIndexOf('.');
                if (baseDot > 0) {
                    baseName = baseName.substring(0, baseDot);
                }

                String fileName;
                if (payloadName != null && payloadName.endsWith(".png")) {
                    fileName = System.currentTimeMillis() + "_" + baseName + "_stego.png";
                } else {
                    fileName = System.currentTimeMillis() + "_" + baseName + extension;
                }

                File out = new File(dir, fileName);

                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(payloadBytes);
                }

                // store metadata correctly per file
                if (metaJson != null) {
                    File metaFile = new File(dir, fileName + ".meta");
                    try (FileOutputStream fos = new FileOutputStream(metaFile)) {
                        fos.write(metaJson.getBytes(StandardCharsets.UTF_8));
                    }
                }

                long fileSize = out.length();
                String safeName = (originalName != null && !originalName.isEmpty())
                        ? originalName
                        : baseName;
                FileItem receivedItem = new FileItem(
                    safeName,
                    out.getAbsolutePath(),
                    dbIv,
                    fileSize,
                    false,
                    detectFileType(safeName),
                    "Received,Hidden"
                );
                database.fileDao().insertFile(receivedItem);

                runOnUiThread(() -> {
                    Toast.makeText(this, "Bundle imported", Toast.LENGTH_SHORT).show();
                    loadReceivedFiles();
                });

            } catch (Exception e) {
                runOnUiThread(() ->
                        Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    private void loadReceivedFiles() {
        receivedStegoFiles.clear();
        adapter.clear();

        File dir = new File(getFilesDir(), inboxDirName == null ? AppPaths.TRUST_INBOX : inboxDirName);
        if (!dir.exists()) {
            dir.mkdirs();
        }

        File[] files = dir.listFiles((d, name) -> !name.endsWith(".meta"));

        if (files != null) {
            List<File> list = new ArrayList<>();
            Collections.addAll(list, files);

            list.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            receivedStegoFiles.addAll(list);
        }

        for (File f : receivedStegoFiles) {

            String session = extractSession(f);
            if (activeSessionId == null && session != null) {
                if (session != null) {
                    if (globalSessionId == null) {
                        globalSessionId = session;
                    }
                }
            }

            if (f.getName().endsWith("_stego.png")) {
                adapter.add("🔒 " + f.getName());
            } else {
                adapter.add("📄 " + f.getName());
            }
        }
        adapter.notifyDataSetChanged();

        boolean empty = receivedStegoFiles.isEmpty();
        tvEmpty.setText(empty ? "No received files yet" : "Tap a file to open or decrypt");
        Log.d("FILES", "Folder = " + dir.getAbsolutePath());
        Log.d("FILES", "Count = " + (files == null ? 0 : files.length));
    }

    private void showOptions(File stegoFile) {
        CharSequence[] options;
        if (stegoFile.getName().endsWith("_stego.png")) {
            options = new CharSequence[]{"Open stego image", "Decrypt and open", "Delete"};
        } else if (isEncryptedTransferFile(stegoFile)) {
            options = new CharSequence[]{"Decrypt and open", "Delete"};
        } else {
            options = new CharSequence[]{"Open file", "Delete"};
        }
        new AlertDialog.Builder(this)
                .setTitle(stegoFile.getName())
                .setItems(options, (d, which) -> {
                    if (stegoFile.getName().endsWith("_stego.png")) {
                        if (which == 0) {
                            openImage(stegoFile);
                        } else if (which == 1) {
                            decryptAndOpen(stegoFile);
                        } else {
                            deleteReceivedFile(stegoFile);
                        }
                    } else {
                        if (isEncryptedTransferFile(stegoFile)) {
                            if (which == 0) {
                                decryptAndOpen(stegoFile);
                            } else {
                                deleteReceivedFile(stegoFile);
                            }
                        } else {
                            if (which == 0) {
                                openDecryptedFile(stegoFile);
                            } else {
                                deleteReceivedFile(stegoFile);
                            }
                        }
                    }
                })
                .show();
    }

    /**
     * Returns true for received encrypted payload files that require decryption,
     * but are not the stego carrier PNG itself.
     */
    private boolean isEncryptedTransferFile(File file) {
        if (file == null) return false;
        String name = file.getName();
        if (name == null) return false;
        String lower = name.toLowerCase();
        if (lower.endsWith("_stego.png")) return false;
        // Common encrypted payload extensions / naming conventions
        if (lower.endsWith(".enc") || lower.endsWith(".bin")) return true;
        return lower.contains("encrypt") || lower.contains("cipher") || lower.contains("payload");
    }

    private void deleteReceivedFile(File file) {
        if (file == null) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Delete file?")
                .setMessage("Remove \"" + file.getName() + "\" from received files?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    boolean deleted = file.delete();
                    File meta = new File(file.getParentFile(), file.getName() + ".meta");
                    if (meta.exists()) {
                        meta.delete();
                    }
                    loadReceivedFiles();
                    Toast.makeText(
                            this,
                            deleted ? "Deleted" : "Could not delete file",
                            Toast.LENGTH_SHORT
                    ).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openImage(File file) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "image/png");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Open stego image"));
        } catch (Exception e) {
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(BitmapFactory.decodeFile(file.getAbsolutePath()));
            new AlertDialog.Builder(this)
                    .setTitle("Stego image preview")
                    .setView(iv)
                    .setPositiveButton("Close", null)
                    .show();
        }
    }

    private void decryptAndOpen(File stegoFile) {
        if (cryptoManager == null) {
            Toast.makeText(this, "Crypto unavailable", Toast.LENGTH_SHORT).show();
            return;
        }

        new Thread(() -> {
            try {
                Meta meta = loadMeta(stegoFile);
                if (meta.ivBase64 == null || meta.ivBase64.isEmpty()) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "IV missing for this file, cannot decrypt",
                            Toast.LENGTH_LONG).show());
                    return;
                }
                if ((meta.keyBase64 == null || meta.keyBase64.isEmpty())
                        && getRecoveredKey() == null) {

                    runOnUiThread(() -> Toast.makeText(this,
                            "No key available for decryption",
                            Toast.LENGTH_LONG).show());
                    return;
                }

                Bitmap stegoBitmap = BitmapFactory.decodeFile(stegoFile.getAbsolutePath());
                if (stegoBitmap == null) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "Cannot read stego image",
                            Toast.LENGTH_SHORT).show());
                    return;
                }

                byte[] encryptedBytes = StegoHelper.extract(stegoBitmap);
                byte[] iv = Base64.decode(meta.ivBase64, Base64.NO_WRAP);
                byte[] key;

// Priority 1: Secret Sharing recovered key
                if (getRecoveredKey() != null) {
                    key = getRecoveredKey();
                    Log.d(
                            "KEY_DEBUG",
                            "Recovered key length = "
                                    + getRecoveredKey().length
                    );
                    Log.d("DECRYPT", "Using recovered secret sharing key");
                }

// Priority 2: metadata fallback key
                else if (meta.keyBase64 != null && !meta.keyBase64.isEmpty()) {
                    key = Base64.decode(meta.keyBase64, Base64.NO_WRAP);
                    Log.d("DECRYPT", "Using metadata key fallback");
                }

// No key available
                else {
                    runOnUiThread(() -> Toast.makeText(this,
                            "No valid key found for decryption",
                            Toast.LENGTH_LONG).show());
                    return;
                }
                CryptoManager transferCrypto = new CryptoManager(key);
                byte[] decrypted = transferCrypto.decryptBytes(encryptedBytes, iv);

                // Open-only behavior: keep decrypted output in cache so received list
                // shows only original Trust Ring received items.
                File outDir = new File(getCacheDir(), "received_decrypted_temp");
                if (!outDir.exists()) {
                    outDir.mkdirs();
                }

                String outputName = (meta.originalName == null || meta.originalName.isEmpty())
                        ? ("decrypted_" + System.currentTimeMillis())
                        : meta.originalName.trim();

                // If metadata name is missing/extensionless/wrong, infer from magic bytes so
                // Android opens the correct viewer (Gallery often opens for .png even if not an image).
                String inferredExt = inferExtensionFromMagic(decrypted);
                // Extra validation for images: if bytes don't decode as an image, don't force Gallery.
                if (".png".equals(inferredExt) || ".jpg".equals(inferredExt) || ".gif".equals(inferredExt)) {
                    android.graphics.Bitmap probe = android.graphics.BitmapFactory.decodeByteArray(decrypted, 0, decrypted.length);
                    if (probe == null) {
                        Log.w("DECRYPT", "Decryption output not a valid image. First16=" + bytesToHex16(decrypted));
                        inferredExt = ".bin";
                    }
                }
                outputName = normalizeOutputNameWithExtension(outputName, inferredExt);
                File out = new File(outDir, outputName);

                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(decrypted);
                }

// ✅ Debug (optional but useful)
                Log.d("FILE_DEBUG", "Saved decrypted file at: " + out.getAbsolutePath());
                Log.d("FILE_DEBUG", "File exists? " + out.exists());

// ✅ Refresh UI + open file
                File finalOut = out;
                String finalMime = mimeFromExtension(inferredExt);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Decryption done", Toast.LENGTH_SHORT).show();
                    if ("application/octet-stream".equals(finalMime)) {
                        Toast.makeText(
                                this,
                                "Decrypted output doesn't look like a valid image/file.\nThis usually means wrong key/IV or you selected the wrong received item.",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                    openDecryptedFile(finalOut, finalMime);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        "Decrypt failed: " + e.getMessage(),
                        Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private String normalizeOutputNameWithExtension(String name, String inferredExt) {
        if (name == null || name.trim().isEmpty()) {
            name = "decrypted_" + System.currentTimeMillis();
        } else {
            name = name.trim();
        }
        if (inferredExt == null || inferredExt.isEmpty()) {
            return name;
        }
        String lower = name.toLowerCase();
        int dot = lower.lastIndexOf('.');
        if (dot < 0) {
            return name + inferredExt;
        }
        String currentExt = lower.substring(dot);
        // If the current extension doesn't match what the bytes look like, prefer the bytes.
        if (!currentExt.equals(inferredExt)) {
            return name.substring(0, dot) + inferredExt;
        }
        return name;
    }

    private String inferExtensionFromMagic(byte[] data) {
        if (data == null || data.length < 4) return ".bin";
        // PNG
        if (data.length >= 8
                && (data[0] == (byte) 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47
                && data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A)) {
            return ".png";
        }
        // JPEG
        if (data.length >= 3 && (data[0] == (byte) 0xFF && data[1] == (byte) 0xD8 && data[2] == (byte) 0xFF)) {
            return ".jpg";
        }
        // WEBP: "RIFF....WEBP"
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return ".webp";
        }
        // BMP: "BM"
        if (data.length >= 2 && data[0] == 'B' && data[1] == 'M') {
            return ".bmp";
        }
        // GIF
        if (data.length >= 6
                && data[0] == 'G' && data[1] == 'I' && data[2] == 'F'
                && data[3] == '8' && (data[4] == '7' || data[4] == '9') && data[5] == 'a') {
            return ".gif";
        }
        // PDF
        if (data.length >= 4 && data[0] == '%' && data[1] == 'P' && data[2] == 'D' && data[3] == 'F') {
            return ".pdf";
        }
        // ZIP (also covers docx/xlsx/pptx containers)
        if (data.length >= 4 && (data[0] == 0x50 && data[1] == 0x4B && (data[2] == 0x03 || data[2] == 0x05 || data[2] == 0x07))) {
            return ".zip";
        }
        // MP3 (ID3)
        if (data.length >= 3 && data[0] == 'I' && data[1] == 'D' && data[2] == '3') {
            return ".mp3";
        }
        // ISO BMFF container (ftyp at offset 4): can be MP4 *or* HEIC/HEIF
        if (data.length >= 12 && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') {
            String brand = new String(data, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
            // Common HEIF brands
            if ("heic".equals(brand) || "heix".equals(brand) || "hevc".equals(brand) || "hevx".equals(brand)
                    || "mif1".equals(brand) || "msf1".equals(brand)) {
                return ".heic";
            }
            return ".mp4";
        }
        // WAV
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'A' && data[10] == 'V' && data[11] == 'E') {
            return ".wav";
        }
        // Basic text heuristic
        int limit = Math.min(128, data.length);
        int textish = 0;
        for (int i = 0; i < limit; i++) {
            int b = data[i] & 0xFF;
            if (b == 9 || b == 10 || b == 13) textish++;
            else if (b >= 32 && b <= 126) textish++;
        }
        if (textish > limit * 0.85) return ".txt";
        return ".bin";
    }

    private String bytesToHex16(byte[] data) {
        if (data == null) return "";
        int n = Math.min(16, data.length);
        StringBuilder sb = new StringBuilder(n * 2);
        for (int i = 0; i < n; i++) {
            sb.append(String.format("%02x", data[i]));
        }
        return sb.toString();
    }

    private void openDecryptedFile(File out, String mimeType) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", out);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            String type = (mimeType == null || mimeType.isEmpty())
                    ? guessMimeType(out.getName())
                    : mimeType;
            intent.setDataAndType(uri, type);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Open decrypted file"));
        } catch (Exception e) {
            Toast.makeText(this, "No app found to open decrypted file", Toast.LENGTH_SHORT).show();
        }
    }

    // Backward-compatible helper for callers that don't know the MIME type.
    private void openDecryptedFile(File out) {
        openDecryptedFile(out, guessMimeType(out.getName()));
    }

    private String mimeFromExtension(String ext) {
        if (ext == null) return "application/octet-stream";
        switch (ext) {
            case ".pdf":
                return "application/pdf";
            case ".png":
                return "image/png";
            case ".jpg":
                return "image/jpeg";
            case ".gif":
                return "image/gif";
            case ".webp":
                return "image/webp";
            case ".bmp":
                return "image/bmp";
            case ".heic":
                return "image/heic";
            case ".txt":
                return "text/plain";
            case ".mp3":
                return "audio/mpeg";
            case ".wav":
                return "audio/wav";
            case ".m4a":
                return "audio/mp4";
            case ".mp4":
                return "video/mp4";
            case ".zip":
                return "application/zip";
            default:
                return "application/octet-stream";
        }
    }

    private Meta loadMeta(File stegoFile) throws Exception {
        Meta meta = new Meta();
        File metaFile = new File(stegoFile.getParentFile(), stegoFile.getName() + ".meta");
        if (!metaFile.exists()) {
            return meta;
        }

        String text;
        try (InputStream is = new FileInputStream(metaFile)) {
            byte[] buffer = new byte[(int) metaFile.length()];
            int read = is.read(buffer);
            text = read > 0 ? new String(buffer, 0, read, java.nio.charset.StandardCharsets.UTF_8) : "";
        }

        // Try JSON format first (from bundle)
        if (text.trim().startsWith("{")) {
            try {
                JSONObject json = new JSONObject(text);
                meta.originalName = json.optString("originalName", null);
                meta.ivBase64 = json.optString("iv", null);
                meta.keyBase64 = json.optString("key", null);
                return meta;
            } catch (Exception e) {
                // Fall through to key=value format
            }
        }

        // Fall back to key=value format
        String[] lines = text.split("\\n");
        for (String line : lines) {
            if (line.startsWith("originalName=")) {
                meta.originalName = line.substring("originalName=".length()).trim();
            }
            if (line.startsWith("iv=")) {
                meta.ivBase64 = line.substring("iv=".length()).trim();
            }
            if (line.startsWith("key=")) {
                meta.keyBase64 = line.substring("key=".length()).trim();
            }
        }

        return meta;
    }

    private byte[] readAllFromStream(InputStream is) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private String guessMimeType(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".doc")) return "application/msword";
        if (lower.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (lower.endsWith(".mp4")) return "video/mp4";
        return "*/*";
    }

    private String detectFileType(String fileName) {
        String lower = fileName == null ? "" : fileName.toLowerCase();
        if (lower.matches(".*\\.(jpg|jpeg|png|gif|bmp)$")) return "image";
        if (lower.matches(".*\\.(pdf|doc|docx|txt)$")) return "document";
        if (lower.matches(".*\\.(mp4|avi|mkv|mov)$")) return "video";
        return "other";
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private static class Meta {
        String originalName;
        String ivBase64;
        String keyBase64;
    }
}
