package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.FileProvider;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.SecretSharing;
import com.example.stegovaultmp.utils.AuditLogger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * "Help a Friend – Regenerate Shard" screen.
 *
 * Flow:
 *  Step A  – auto-locate User A's local shard from split_bundles/
 *  Step B  – User A imports User B's shard ZIP via file picker
 *  Step C  – Lagrange interpolation (SecretSharing.generateShard) at x=3
 *  Step D  – bundle new shard.txt + stego_image.png + metadata.json into a ZIP
 *  Step E  – open Android ShareSheet so User A can send it to User C
 */
public class RegenerateShardActivity extends BaseSecureActivity {

    private static final String TAG = "RegenerateShardActivity";

    // ── UI ──────────────────────────────────────────────────────────────────
    private TextView tvLocalStatus, tvLocalDetail;
    private TextView tvFriendStatus, tvFriendDetail;
    private Button   btnImportLocal, btnImportFriend, btnRegenerate;
    private TextView tvRegenStatus;

    private boolean importingFirstSlot = true;

    // ── State ────────────────────────────────────────────────────────────────
    /** Raw share string from the local shard ZIP (e.g. "SESSION_…:1-<base64>") */
    private String localShareStr  = null;
    /** Raw bytes of the stego image from the local shard ZIP */
    private byte[] localStegoBytes = null;
    /** metadata.json bytes from the local shard ZIP */
    private byte[] localMetaBytes  = null;

    /** Raw share string parsed from the friend's ZIP */
    private String friendShareStr = null;

    private ActivityResultLauncher<Intent> zipPickerLauncher;

    // ── Lifecycle ────────────────────────────────────────────────────────────
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_regenerate_shard);

        Toolbar toolbar = findViewById(R.id.toolbarRegenShard);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Help a Friend");
        }

        bindViews();
        registerZipPicker();
        
        tvLocalStatus.setText("Pending");
        tvLocalStatus.setTextColor(0xFF9A97B8);
        
        AuditLogger.log(this, "Regenerate Shard screen opened");
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    // ── View binding ─────────────────────────────────────────────────────────
    private void bindViews() {
        tvLocalStatus  = findViewById(R.id.tvLocalShardStatus);
        tvLocalDetail  = findViewById(R.id.tvLocalShardDetail);
        tvFriendStatus = findViewById(R.id.tvFriendShardStatus);
        tvFriendDetail = findViewById(R.id.tvFriendShardDetail);
        btnImportLocal = findViewById(R.id.btnImportLocalShard);
        btnImportFriend = findViewById(R.id.btnImportFriendShard);
        btnRegenerate  = findViewById(R.id.btnRegenerateShard);
        tvRegenStatus  = findViewById(R.id.tvRegenStatus);

        btnImportLocal.setOnClickListener(v -> {
            importingFirstSlot = true;
            openZipPicker();
        });
        
        btnImportFriend.setOnClickListener(v -> {
            importingFirstSlot = false;
            openZipPicker();
        });
        
        btnRegenerate.setOnClickListener(v -> regenerateShard());
    }

    // ── Step B: file picker ───────────────────────────────────────────────────
    private void registerZipPicker() {
        zipPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        importFriendZip(uri);
                    }
                }
        );
    }

    private void openZipPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        zipPickerLauncher.launch(intent);
    }

    private void importFriendZip(Uri uri) {
        TextView targetStatus = importingFirstSlot ? tvLocalStatus : tvFriendStatus;
        TextView targetDetail = importingFirstSlot ? tvLocalDetail : tvFriendDetail;
        
        targetStatus.setText("Parsing…");
        targetStatus.setTextColor(0xFF9A97B8);

        new Thread(() -> {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                ZipContents c  = readZipFromStream(is);
                if (is != null) is.close();

                if (c.shareTxt == null)
                    throw new Exception("share.txt not found in the selected ZIP");

                String[] parts  = parseShareParts(c.shareTxt);
                String   detail = "Index: " + parts[0] + "   Session: " + parts[1];

                final String  share      = c.shareTxt;
                final byte[]  stego      = c.stegoImage;
                final byte[]  meta       = c.metaJson;
                final String  det        = detail;

                runOnUiThread(() -> {
                    if (importingFirstSlot) {
                        localShareStr   = share;
                        localStegoBytes = stego;
                        localMetaBytes  = meta;
                    } else {
                        friendShareStr = share;
                        // Use stego/meta from the imported shard if local is missing
                        if (localStegoBytes == null) localStegoBytes = stego;
                        if (localMetaBytes  == null) localMetaBytes  = meta;
                    }

                    targetStatus.setText("✅  Ready");
                    targetStatus.setTextColor(0xFF00E5FF);
                    targetDetail.setText(det);
                    targetDetail.setVisibility(View.VISIBLE);
                    
                    refreshRegenButton();
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    targetStatus.setText("❌  Error");
                    targetStatus.setTextColor(0xFFFF4444);
                    Toast.makeText(this, "Import failed: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    // ── Step C–F: regenerate + package + share ────────────────────────────────
    private void regenerateShard() {
        btnRegenerate.setEnabled(false);
        tvRegenStatus.setText("⚙  Running Lagrange interpolation…");
        tvRegenStatus.setTextColor(0xFF9A97B8);
        tvRegenStatus.setVisibility(View.VISIBLE);

        new Thread(() -> {
            try {
                int idx1 = Integer.parseInt(parseShareParts(localShareStr)[0]);
                int idx2 = Integer.parseInt(parseShareParts(friendShareStr)[0]);
                
                if (idx1 == idx2) {
                    throw new Exception("Both shards have the same index (" + idx1 + "). You need two DISTINCT shards.");
                }
                
                int targetIndex = 6 - (idx1 + idx2); // 1, 2, 3 -> sum is 6
                if (targetIndex < 1 || targetIndex > 3) {
                    targetIndex = 3; // Fallback if indices are weird
                }

                // Step C – Lagrange interpolation at x = targetIndex
                String newShare = SecretSharing.generateShard(
                        Arrays.asList(localShareStr, friendShareStr),
                        targetIndex
                );

                // Step D/E – Bundle into ZIP
                File outDir = new File(getCacheDir(), "regen_shards");
                if (!outDir.exists()) outDir.mkdirs();

                String zipName = "regen_shard_" + targetIndex + "_"
                        + System.currentTimeMillis() + ".zip";
                File   outZip  = new File(outDir, zipName);

                try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outZip))) {

                    // share.txt
                    zos.putNextEntry(new ZipEntry("share.txt"));
                    zos.write(newShare.getBytes(StandardCharsets.UTF_8));
                    zos.closeEntry();

                    // stego_image.png (from whichever bundle we have)
                    if (localStegoBytes != null) {
                        zos.putNextEntry(new ZipEntry("stego_image.png"));
                        zos.write(localStegoBytes);
                        zos.closeEntry();
                    }

                    // metadata.json – update shardIndex field
                    byte[] meta = localMetaBytes;
                    if (meta == null) {
                        // Minimal fallback metadata
                        String fallback = "{ \"shardIndex\":" + targetIndex
                                + ", \"threshold\":2, \"note\":\"regenerated\" }";
                        meta = fallback.getBytes(StandardCharsets.UTF_8);
                    } else {
                        // Inject shardIndex into the existing JSON
                        String metaStr = new String(meta, StandardCharsets.UTF_8);
                        metaStr = metaStr.replaceFirst("\\{", "{ \"shardIndex\":"
                                + targetIndex + ",");
                        meta = metaStr.getBytes(StandardCharsets.UTF_8);
                    }
                    zos.putNextEntry(new ZipEntry("metadata.json"));
                    zos.write(meta);
                    zos.closeEntry();
                }

                // Step F – open ShareSheet
                Uri shareUri = FileProvider.getUriForFile(
                        this, "com.example.stegovaultmp.fileprovider", outZip);

                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("application/zip");
                shareIntent.putExtra(Intent.EXTRA_STREAM, shareUri);
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Your Regenerated Shard " + targetIndex);
                shareIntent.putExtra(Intent.EXTRA_TEXT,
                        "Here is your regenerated Shard " + targetIndex + ". "
                        + "Keep it safe — you will need any 2 of the 3 shards to recover your file.");
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                AuditLogger.log(this, "Shard " + targetIndex + " regenerated");

                final int finalTargetIndex = targetIndex;
                runOnUiThread(() -> {
                    tvRegenStatus.setText("✅  Shard " + finalTargetIndex + " ready — opening ShareSheet…");
                    tvRegenStatus.setTextColor(0xFF00E5FF);
                    startActivity(Intent.createChooser(shareIntent,
                            "Send Shard " + finalTargetIndex + " to your friend"));
                    btnRegenerate.setEnabled(true);
                });

            } catch (Exception e) {
                Log.e(TAG, "Regeneration failed", e);
                runOnUiThread(() -> {
                    tvRegenStatus.setText("❌  Failed: " + e.getMessage());
                    tvRegenStatus.setTextColor(0xFFFF4444);
                    btnRegenerate.setEnabled(true);
                    Toast.makeText(this, "Regeneration error: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Enable the Regenerate button only once both share strings are available */
    private void refreshRegenButton() {
        boolean ready = (localShareStr != null) && (friendShareStr != null);
        btnRegenerate.setEnabled(ready);
        btnRegenerate.setAlpha(ready ? 1f : 0.4f);
        if (ready) {
            try {
                int idx1 = Integer.parseInt(parseShareParts(localShareStr)[0]);
                int idx2 = Integer.parseInt(parseShareParts(friendShareStr)[0]);
                if (idx1 == idx2) {
                    tvRegenStatus.setText("❌ Error: Both shards have index " + idx1 + ".");
                    tvRegenStatus.setTextColor(0xFFFF4444);
                    btnRegenerate.setEnabled(false);
                    btnRegenerate.setAlpha(0.4f);
                } else {
                    int targetIndex = 6 - (idx1 + idx2);
                    btnRegenerate.setText("🔄  Regenerate Shard " + targetIndex);
                    tvRegenStatus.setText("Both shards loaded. Ready to regenerate Shard " + targetIndex + ".");
                    tvRegenStatus.setTextColor(0xFF00E5FF);
                }
            } catch (Exception e) {
                tvRegenStatus.setText("Ready to regenerate.");
                tvRegenStatus.setTextColor(0xFF00E5FF);
            }
            tvRegenStatus.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Parse the share string "sessionId:x-payload" and return
     * [indexStr, sessionId] for display.
     */
    private String[] parseShareParts(String share) {
        try {
            String[] sessionSplit = share.split(":", 2);
            String   session      = sessionSplit[0];
            String[] rest         = sessionSplit[1].split("-", 2);
            return new String[]{rest[0], session};
        } catch (Exception e) {
            return new String[]{"?", "?"};
        }
    }

    // ── ZIP reading ───────────────────────────────────────────────────────────

    private static class ZipContents {
        String shareTxt;
        byte[] stegoImage;
        byte[] metaJson;
    }

    private ZipContents readZip(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file)) {
            return readZipFromStream(fis);
        }
    }

    private ZipContents readZipFromStream(InputStream is) throws Exception {
        ZipContents c = new ZipContents();
        try (ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                byte[] bytes = readEntry(zis);
                switch (entry.getName()) {
                    case "share.txt":
                        c.shareTxt = new String(bytes, StandardCharsets.UTF_8).trim();
                        break;
                    case "stego_image.png":
                        c.stegoImage = bytes;
                        break;
                    case "metadata.json":
                        c.metaJson = bytes;
                        break;
                }
                zis.closeEntry();
            }
        }
        return c;
    }

    private byte[] readEntry(ZipInputStream zis) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int len;
        while ((len = zis.read(buf)) != -1) bos.write(buf, 0, len);
        return bos.toByteArray();
    }
}
