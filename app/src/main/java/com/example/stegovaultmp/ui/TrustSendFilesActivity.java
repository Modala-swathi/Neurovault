package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.database.FileItem;
import com.example.stegovaultmp.database.VaultDatabase;

import java.util.List;

public class TrustSendFilesActivity extends BaseSecureActivity implements FileAdapter.OnFileClickListener {

    private FileAdapter adapter;
    private VaultDatabase database;
    private String sessionKeyBase64;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_trust_send_files);

        Toolbar toolbar = findViewById(R.id.toolbarTrustSendFiles);
        setSupportActionBar(toolbar);

        sessionKeyBase64 = getIntent().getStringExtra(VaultActivity.EXTRA_SESSION_KEY_BASE64);
        database = VaultDatabase.getDatabase(this);

        RecyclerView rv = findViewById(R.id.rvTrustSendFiles);
        rv.setLayoutManager(new GridLayoutManager(this, 2));
        adapter = new FileAdapter(null);
        adapter.setContext(this);
        adapter.setOnFileClickListener(this);
        rv.setAdapter(adapter);

        loadFiles();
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

    @Override
    public void onFileClick(FileItem file) {
        if (sessionKeyBase64 == null || sessionKeyBase64.isEmpty()) {
            Toast.makeText(this, "Session key missing. Open from Files page.", Toast.LENGTH_SHORT).show();
            return;
        }

        Intent trustIntent = new Intent(this, TrustRingActivity.class);
        trustIntent.putExtra(TrustRingActivity.EXTRA_MODE, TrustRingActivity.MODE_SEND);
        trustIntent.putExtra(TrustRingActivity.EXTRA_FILE_PATH, file.filePath);
        trustIntent.putExtra(TrustRingActivity.EXTRA_FILE_NAME, file.fileName);
        trustIntent.putExtra(TrustRingActivity.EXTRA_FILE_IV, file.iv);
        trustIntent.putExtra(TrustRingActivity.EXTRA_FILE_KEY, sessionKeyBase64);
        startActivity(trustIntent);
    }

    @Override
    public void onFileLongClick(FileItem file) {
        onFileClick(file);
    }
}
