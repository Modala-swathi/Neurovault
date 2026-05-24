package com.example.stegovaultmp.ui.share;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.utils.FileUtils;
import com.example.stegovaultmp.utils.ZipUtils;

import java.io.File;
import java.io.IOException;

public class ShareActivity extends AppCompatActivity {

    private File encryptedFile;
    private String originalName;
    private String ivBase64;
    private String keyBase64;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_share);

        Button shareButton = findViewById(R.id.btnShare);

        String filePath = getIntent().getStringExtra("FILE_PATH");

        if (filePath == null) {
            Toast.makeText(this, "No file to share", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        encryptedFile = new File(filePath);
        originalName = getIntent().getStringExtra("ORIGINAL_NAME");
        ivBase64 = getIntent().getStringExtra("IV_BASE64");
        keyBase64 = getIntent().getStringExtra("KEY_BASE64");

        shareButton.setOnClickListener(v -> {
            Toast.makeText(this, "Share clicked", Toast.LENGTH_SHORT).show();
            shareFile();
        });
    }

    private void shareFile() {
        try {
            byte[] iv = ivBase64 == null ? new byte[0] : Base64.decode(ivBase64, Base64.NO_WRAP);
            byte[] key = keyBase64 == null ? new byte[0] : Base64.decode(keyBase64, Base64.NO_WRAP);

            File zipFile = ZipUtils.createShareBundle(
                    this,
                    encryptedFile,
                    originalName == null ? encryptedFile.getName() : originalName,
                    iv,
                    key,
                    "share"   // 🔥 ADD THIS (missing param fix)
            );

            Uri uri = FileUtils.getUriForFile(this, zipFile);

            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/zip");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            startActivity(Intent.createChooser(intent, "Share Secure File"));

        } catch (Exception e) {
            Toast.makeText(this, "Sharing failed", Toast.LENGTH_SHORT).show();
            e.printStackTrace();
        }
    }
}