package com.example.stegovaultmp.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.documentfile.provider.DocumentFile;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.crypto.SecretSharing;
import com.example.stegovaultmp.ai.StegoHelper;
import com.example.stegovaultmp.R;

import com.example.stegovaultmp.utils.AuditLogger;
import com.example.stegovaultmp.network.SwarmManager; // 🔥 ADDED

import org.json.JSONObject;

import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import android.util.Base64;
import android.widget.TextView;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

public class RecoverKeyActivity extends BaseSecureActivity {

    private ActivityResultLauncher<Intent> zipPickerLauncher;
    private ActivityResultLauncher<Intent> folderPickerLauncher;

    private int currentBundleSlot = 1;

    private String share1 = null;
    private String share2 = null;

    private byte[] encryptedImageData = null;
    private JSONObject metadata = null;

    private int importedBundles = 0;

    private TextView tvBundle1, tvBundle2;
    private TextView tvStatus;
    private android.widget.LinearLayout cardBundle1, cardBundle2;
    private android.widget.ImageButton btnCloseWarning1, btnCloseWarning2;
    private Button btnRecover;

    private boolean isBundle1Imported = false;
    private boolean isBundle2Imported = false;

    private File pendingCleanupFile = null;

    // =========================================================
    // 🔐 Integrity helper (UNCHANGED)
    // =========================================================
    private String generateSHA256(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(data);

        StringBuilder sb = new StringBuilder();
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    // =========================================================
    // onCreate
    // =========================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recover_key);

        tvStatus = findViewById(R.id.tvStatus);
        tvBundle1 = findViewById(R.id.tvBundle1);
        tvBundle2 = findViewById(R.id.tvBundle2);
        cardBundle1 = findViewById(R.id.cardBundle1);
        cardBundle2 = findViewById(R.id.cardBundle2);
        btnCloseWarning1 = findViewById(R.id.btnCloseWarning1);
        btnCloseWarning2 = findViewById(R.id.btnCloseWarning2);

        Button importBundle1 = findViewById(R.id.btnImport1);
        Button importBundle2 = findViewById(R.id.btnImport2);
        btnRecover = findViewById(R.id.btnRecover);

        btnCloseWarning1.setOnClickListener(v -> resetBundle(1));
        btnCloseWarning2.setOnClickListener(v -> resetBundle(2));

        // =====================================================
        // ZIP IMPORT RESULT
        // =====================================================
        zipPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {

                    if (result.getResultCode() == Activity.RESULT_OK
                            && result.getData() != null) {

                        Uri uri = result.getData().getData();

                        try {
                            processZip(uri, currentBundleSlot);

                            AuditLogger.logEvent(this,
                                    "RECOVERY",
                                    "Bundle " + currentBundleSlot + " ZIP imported");

                            updateStatusDisplay();

                        } catch (Exception e) {
                            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                });

        // =====================================================
        // FOLDER IMPORT RESULT
        // =====================================================
        folderPickerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {

                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null) {

                                Uri uri = result.getData().getData();

                                try {
                                    processBundleFolder(uri, currentBundleSlot);

                                    AuditLogger.logEvent(this,
                                            "RECOVERY",
                                            "Bundle " + currentBundleSlot + " folder imported");

                                    updateStatusDisplay();

                                } catch (Exception e) {
                                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            }
                        });

        importBundle1.setOnClickListener(v -> {
            currentBundleSlot = 1;
            openFolderPicker();
        });

        importBundle2.setOnClickListener(v -> {
            currentBundleSlot = 2;
            openFolderPicker();
        });

        // =====================================================
        // RECOVERY LOGIC (UNCHANGED CORE + ADDED LOGS)
        // =====================================================
        btnRecover.setOnClickListener(v -> {

            try {

                AuditLogger.logEvent(this,
                        "RECOVERY",
                        "Recovery initiated");

                if (share1 == null || share2 == null) {
                    Toast.makeText(this, "Import 2 bundles first", Toast.LENGTH_SHORT).show();
                    return;
                }

                List<String> shares = new ArrayList<>();
                shares.add(share1);
                shares.add(share2);

                String sessionId = null;

                if (metadata != null) {
                    sessionId = metadata.optString("sessionId", null);
                }

                if (sessionId == null || sessionId.isEmpty()) {
                    AuditLogger.logEvent(this,
                            "RECOVERY",
                            "Session ID missing (fallback mode)");
                } else {
                    for (String s : shares) {
                        if (!s.startsWith(sessionId + ":")) {

                            AuditLogger.logEvent(this,
                                    "SECURITY",
                                    "Session mismatch detected");

                            Toast.makeText(this, "Share session mismatch", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                }

                if (encryptedImageData == null) {
                    Toast.makeText(this, "Encrypted image missing", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (metadata == null) {
                    Toast.makeText(this, "Metadata missing", Toast.LENGTH_SHORT).show();
                    return;
                }

                AuditLogger.logEvent(this,
                        "RECOVERY",
                        "Combining shares");

                byte[] recoveredKey = SecretSharing.combineShares(shares);

                String ivBase64 = metadata.optString("iv", "");

                Bitmap stegoBitmap =
                        BitmapFactory.decodeByteArray(
                                encryptedImageData,
                                0,
                                encryptedImageData.length
                        );

                byte[] encryptedBytes = StegoHelper.extract(stegoBitmap);
                byte[] iv = Base64.decode(ivBase64, Base64.NO_WRAP);

                CryptoManager crypto = new CryptoManager(recoveredKey);
                byte[] decrypted = crypto.decryptBytes(encryptedBytes, iv);

                AuditLogger.logEvent(this,
                        "RECOVERY",
                        "Decryption successful");

                String fileName = metadata.optString("originalName", "recovered_file");

                File tempFile = new File(getCacheDir(),
                        "decrypted_" + System.currentTimeMillis() + "_" + fileName);

                try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                    fos.write(decrypted);
                }

                // 🔥 SWARM EVENT (NEW)
                AuditLogger.logEvent(this,
                        "SWARM",
                        "Key recovered successfully on node");

                showPostRecoveryDialog(tempFile);

            } catch (Exception e) {

                AuditLogger.logEvent(this,
                        "RECOVERY",
                        "Recovery failed: " + e.getMessage());

                Toast.makeText(this,
                        "Recovery failed " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    // =========================================================
    // REST OF YOUR CODE (UNCHANGED BELOW)
    // =========================================================

    // ----------------- REST REMAINS EXACT SAME -----------------

    private void showPostRecoveryDialog(File decryptedFile) {
        new AlertDialog.Builder(this)
                .setTitle("Secret Successfully Recovered")
                .setMessage("The hidden data has been decrypted. Would you like to view it locally or unhide and share it externally?")
                .setCancelable(false)
                .setPositiveButton("View", (dialog, which) -> viewFile(decryptedFile))
                .setNeutralButton("Cancel & Purge", (dialog, which) -> {
                    if (decryptedFile.exists()) decryptedFile.delete();
                    Toast.makeText(this, "Temporary file purged.", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .setNegativeButton("Share via WhatsApp", (dialog, which) -> shareViaWhatsApp(decryptedFile))
                .show();
    }

    private void viewFile(File file) {
        try {
            pendingCleanupFile = file;
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_VIEW);

            String name = file.getName().toLowerCase();
            String mime = "*/*";
            if (name.endsWith(".png")) mime = "image/png";
            else if (name.endsWith(".jpg") || name.endsWith(".jpeg")) mime = "image/jpeg";
            else if (name.endsWith(".pdf")) mime = "application/pdf";
            else if (name.endsWith(".txt")) mime = "text/plain";
            else if (name.endsWith(".mp4")) mime = "video/mp4";
            else if (name.endsWith(".zip")) mime = "application/zip";

            intent.setDataAndType(uri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception e) {
            pendingCleanupFile = null;
            Toast.makeText(this, "Failed to open file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void shareViaWhatsApp(File file) {
        try {
            pendingCleanupFile = file;
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("*/*");
            shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
            shareIntent.setPackage("com.whatsapp"); // Restrict to WhatsApp
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            startActivity(shareIntent);

        } catch (Exception e) {
            Toast.makeText(this, "WhatsApp not installed or failed to share.", Toast.LENGTH_SHORT).show();
            // fallback to general share
            try {
                Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("*/*");
                shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(shareIntent, "Share Secret"));
            } catch (Exception ex) {
                pendingCleanupFile = null;
            }
        }
    }

    // ✅ Update status display on screen
    private void updateStatusDisplay(){

        String status="";

        status += (share1!=null)
                ? "✓ Bundle 1 Share Imported\n"
                : "Bundle 1 not imported\n";

        status += (share2!=null)
                ? "✓ Bundle 2 Share Imported\n"
                : "Bundle 2 not imported\n";

        if(share1!=null && share2!=null){
            status += "\nReady to Recover Key";
        }
        if(share1!=null && share2!=null){

            String s1 = share1.split(":")[0];
            String s2 = share2.split(":")[0];

            if(s1.equals(s2)){
                status += "\n✓ Session IDs Match";
            }
            else{
                status += "\n⚠ Session IDs Mismatch";
            }
        }
        tvStatus.setText(status);

        btnRecover.setEnabled(share1 != null && share2 != null);
        btnRecover.setAlpha((share1 != null && share2 != null) ? 1.0f : 0.5f);
    }

    // ✅ OPEN ZIP PICKER
    private void openZipPicker(int slot) {

        currentBundleSlot=slot;

        Intent intent=
                new Intent(Intent.ACTION_OPEN_DOCUMENT);

        intent.addCategory(
                Intent.CATEGORY_OPENABLE
        );

        // very important
        intent.setType("*/*");

        // lets Android show "Documents"
        String[] mimeTypes={
                "application/zip",
                "application/octet-stream",
                "application/x-zip-compressed",
                "application/vnd.android.document",
                "text/plain",
                "*/*"
        };

        intent.putExtra(
                Intent.EXTRA_MIME_TYPES,
                mimeTypes
        );

        zipPickerLauncher.launch(intent);
    }

    // ✅ OPEN FOLDER PICKER
    private void openFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addCategory(Intent.CATEGORY_DEFAULT);
        folderPickerLauncher.launch(intent);
    }

    // ✅ PROCESS ZIP FILE
    private void processZip(Uri uri,int bundleNo) throws Exception {

        InputStream is=getContentResolver().openInputStream(uri);
        ZipInputStream zis=new ZipInputStream(is);

        ZipEntry entry;

        String bundleShare=null;

        while((entry=zis.getNextEntry())!=null){

            String name=entry.getName();

            if(name.equals("metadata.json")){

                String json=readFromStream(zis);
                metadata=new JSONObject(json);

            }

            else if(name.equals("share.txt")){

                bundleShare=readFromStream(zis).trim();

            }

            else if(name.endsWith(".enc")
                    || name.endsWith(".bin")){

                encryptedImageData=
                        readAllBytesFromStream(zis);

            }

            zis.closeEntry();

        }

        zis.close();


        if(bundleShare==null)
            throw new Exception(
                    "share.txt missing in bundle"
            );

        if(bundleNo==1){
            share1=bundleShare;
            updateBundleUI(1, bundleShare);
        }
        else{
            share2=bundleShare;
            updateBundleUI(2, bundleShare);
        }
    }
    private void saveImportedStegoToInbox() throws Exception {

        if(encryptedImageData==null){
            throw new Exception("No encrypted image loaded");
        }

        // Must match ReceivedFilesActivity inbox path, otherwise auto-decrypt
        // will decrypt some other unrelated file and show "Decrypt error".
        File dir = new File(getFilesDir(), ReceivedFilesActivity.AppPaths.RECOVER_INBOX);

        if(!dir.exists()){
            dir.mkdirs();
        }

        String sessionId = metadata != null ? metadata.optString("sessionId", "") : "";
        String originalName = metadata != null ? metadata.optString("originalName", "") : "";
        if (originalName == null || originalName.trim().isEmpty()) {
            originalName = "bundle";
        }
        // Keep filename compatible with ReceivedFilesActivity (endsWith _stego.png)
        String prefix = (sessionId != null && !sessionId.isEmpty()) ? (sessionId + "_") : "";
        File stegoFile = new File(
                dir,
                prefix + System.currentTimeMillis() + "_" + originalName + "_stego.png"
        );

        try(FileOutputStream fos =
                    new FileOutputStream(stegoFile)){

            fos.write(encryptedImageData);
        }


        if(metadata!=null){

            File metaFile=
                    new File(
                            dir,
                            stegoFile.getName()+".meta"
                    );

            try(FileOutputStream fos=
                        new FileOutputStream(metaFile)){

                fos.write(
                        metadata.toString().getBytes()
                );
            }
        }
    }
    // ✅ PROCESS BUNDLE FOLDER
    private void processBundleFolder(Uri uri, int bundleNo) throws Exception {

        DocumentFile pickedDir = DocumentFile.fromTreeUri(this, uri);

        if(pickedDir==null || !pickedDir.isDirectory()){
            throw new Exception("Invalid bundle folder");
        }

        // Some file managers extract ZIP into a nested folder.
        // We scan current folder and (if needed) one level deep.
        String bundleShare = null;
        boolean foundStego = false;

        List<DocumentFile> toScan = new ArrayList<>();
        Collections.addAll(toScan, pickedDir.listFiles());

        // If share.txt is not at top-level, scan one nested directory.
        boolean hasShareAtTop = false;
        for (DocumentFile f : toScan) {
            if (f != null && "share.txt".equals(f.getName())) {
                hasShareAtTop = true;
                break;
            }
        }
        if (!hasShareAtTop) {
            for (DocumentFile f : new ArrayList<>(toScan)) {
                if (f != null && f.isDirectory()) {
                    Collections.addAll(toScan, f.listFiles());
                }
            }
        }

        for (DocumentFile file : toScan) {
            if (file == null) continue;
            String name = file.getName();
            if (name == null) continue;

            // -------- SHARE --------
            if (name.equals("share.txt")) {
                try (InputStream is = getContentResolver().openInputStream(file.getUri())) {
                    bundleShare = readFromStream(is).trim();
                }
                continue;
            }

            // -------- METADATA --------
            if (name.equals("metadata.json")) {
                try (InputStream is = getContentResolver().openInputStream(file.getUri())) {
                    String json = readFromStream(is);
                    metadata = new JSONObject(json);
                }
                continue;
            }

            // -------- STEGO IMAGE (PAYLOAD CARRIER) --------
            // SplitKeyFilesActivity stores stego as "stego_image.png". We must import that
            // exact file (not any random PNG present in the extracted folder).
            String lower = name.toLowerCase();
            boolean looksLikeStego =
                    name.equals("stego_image.png")
                            || lower.contains("stego")
                            || lower.endsWith("_stego.png")
                            || lower.endsWith(".enc")
                            || lower.endsWith(".bin");

            if (looksLikeStego && !file.isDirectory()) {
                try (InputStream is = getContentResolver().openInputStream(file.getUri())) {
                    encryptedImageData = readAllBytesFromStream(is);
                    foundStego = true;
                }
                continue;
            }
        }


        if(bundleShare==null){
            throw new Exception(
                    "share.txt missing in bundle"
            );
        }
        if (!foundStego || encryptedImageData == null) {
            throw new Exception("stego image missing in bundle (expected stego_image.png)");
        }

        if(bundleNo==1){
            share1 = bundleShare;
            updateBundleUI(1, bundleShare);
            Toast.makeText(this, "Bundle 1 share imported", Toast.LENGTH_SHORT).show();
        }
        else{
            share2 = bundleShare;
            updateBundleUI(2, bundleShare);
            Toast.makeText(this, "Bundle 2 share imported", Toast.LENGTH_SHORT).show();
        }

        runOnUiThread(this::updateStatusDisplay);
    }

    private void updateBundleUI(int bundleNo, String shareStr) {
        String preview = shareStr != null && shareStr.length() > 35 
                ? shareStr.substring(0, 35) + "..." : shareStr;

        if (bundleNo == 1) {
            cardBundle1.setBackgroundResource(R.drawable.bg_stat_card);
            tvBundle1.setText("✓ Bundle 1 Imported\nShare Loaded:\n" + preview);
            tvBundle1.setTypeface(null, android.graphics.Typeface.NORMAL);
            tvBundle1.setTextColor(getResources().getColor(R.color.vault_text_muted));
            btnCloseWarning1.setVisibility(android.view.View.GONE);
        } else {
            cardBundle2.setBackgroundResource(R.drawable.bg_stat_card);
            tvBundle2.setText("✓ Bundle 2 Imported\nShare Loaded:\n" + preview);
            tvBundle2.setTypeface(null, android.graphics.Typeface.NORMAL);
            tvBundle2.setTextColor(getResources().getColor(R.color.vault_text_muted));
            btnCloseWarning2.setVisibility(android.view.View.GONE);
        }
    }

    private void resetBundle(int bundleNo) {
        if (bundleNo == 1) {
            share1 = null;
            cardBundle1.setBackgroundResource(R.drawable.bg_stat_card);
            tvBundle1.setText("Waiting for Bundle 1...");
            tvBundle1.setTypeface(null, android.graphics.Typeface.NORMAL);
            tvBundle1.setTextColor(getResources().getColor(R.color.vault_text_muted));
            btnCloseWarning1.setVisibility(android.view.View.GONE);
        } else {
            share2 = null;
            cardBundle2.setBackgroundResource(R.drawable.bg_stat_card);
            tvBundle2.setText("Waiting for Bundle 2...");
            tvBundle2.setTypeface(null, android.graphics.Typeface.NORMAL);
            tvBundle2.setTextColor(getResources().getColor(R.color.vault_text_muted));
            btnCloseWarning2.setVisibility(android.view.View.GONE);
        }
        if (share1 == null && share2 == null) {
            encryptedImageData = null;
            metadata = null;
        }
        updateStatusDisplay();
    }

    private boolean isShareFormatValid(String shareStr) {
        if (shareStr == null || shareStr.isEmpty()) return false;
        String[] sessionSplit = shareStr.split(":", 2);
        if (sessionSplit.length != 2) return false;
        String[] parts = sessionSplit[1].split("-", 2);
        if (parts.length != 2) return false;
        try {
            int x = Integer.parseInt(parts[0]);
            byte[] packed = Base64.decode(parts[1], Base64.NO_WRAP);
            if (packed.length % 2 != 0) return false;
        } catch (Exception e) {
            return false;
        }
        return true;
    }

    private String inferExtensionFromMagic(byte[] data) {
        if (data == null || data.length < 4) return ".bin";
        if (data.length >= 8 && (data[0] == (byte) 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47)) return ".png";
        if (data.length >= 3 && (data[0] == (byte) 0xFF && data[1] == (byte) 0xD8 && data[2] == (byte) 0xFF)) return ".jpg";
        if (data.length >= 4 && data[0] == '%' && data[1] == 'P' && data[2] == 'D' && data[3] == 'F') return ".pdf";
        if (data.length >= 4 && (data[0] == 0x50 && data[1] == 0x4B)) return ".zip";
        return ".bin";
    }

    private String normalizeOutputNameWithExtension(String name, String inferredExt) {
        if (name == null || name.trim().isEmpty()) name = "decrypted_" + System.currentTimeMillis();
        int dot = name.lastIndexOf('.');
        if (dot < 0) return name + inferredExt;
        return name;
    }

    // ✅ READ STREAM
    private String readFromStream(InputStream is) throws Exception {
        byte[] buffer = new byte[1024];
        int len;
        StringBuilder sb = new StringBuilder();

        while ((len = is.read(buffer)) != -1) {
            sb.append(new String(buffer, 0, len));
        }
        return sb.toString();
    }

    // ✅ READ ALL BYTES FROM STREAM
    private byte[] readAllBytesFromStream(InputStream is) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int len;
        while ((len = is.read(buffer)) != -1) {
            out.write(buffer, 0, len);
        }
        return out.toByteArray();
    }
}