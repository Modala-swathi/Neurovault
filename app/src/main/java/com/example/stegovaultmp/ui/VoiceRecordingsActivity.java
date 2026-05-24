package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.database.FileItem;
import com.example.stegovaultmp.database.VaultDatabase;
import com.example.stegovaultmp.utils.AuditLogger;

import java.util.List;

public class VoiceRecordingsActivity extends BaseSecureActivity implements FileAdapter.OnFileClickListener {

    private VaultDatabase database;
    private CryptoManager cryptoManager;
    private FileAdapter adapter;
    private TextView tvEmptyState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_voice_recordings);

        Toolbar toolbar = findViewById(R.id.toolbarRecordings);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            }
            toolbar.setNavigationOnClickListener(v -> onBackPressed());
        }

        Button btnNewRecording = findViewById(R.id.btnNewRecording);
        tvEmptyState = findViewById(R.id.tvRecordingsEmptyState);
        RecyclerView rvRecordings = findViewById(R.id.rvRecordings);

        btnNewRecording.setOnClickListener(v ->
                startActivity(new Intent(this, VoiceMemoActivity.class)));

        rvRecordings.setLayoutManager(new LinearLayoutManager(this));
        adapter = new FileAdapter(null);
        adapter.setContext(this);

        try {
            CryptoManager.initializeContext(this);
            cryptoManager = new CryptoManager();
            adapter.setCryptoManager(cryptoManager);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to initialize recorder playback", Toast.LENGTH_SHORT).show();
        }

        adapter.setOnFileClickListener(this);
        rvRecordings.setAdapter(adapter);

        database = VaultDatabase.getDatabase(this);
        loadRecordings();
        AuditLogger.log(
                this,
                "A voice memo has been recorded"
        );
    }

    private void loadRecordings() {
        new Thread(() -> {
            List<FileItem> recordings = database.fileDao().getVoiceMemoFiles();
            runOnUiThread(() -> {
                adapter.updateFiles(recordings);
                tvEmptyState.setVisibility(recordings.isEmpty() ? View.VISIBLE : View.GONE);
            });
        }).start();
    }

    @Override
    public void onFileClick(FileItem file) {
        Toast.makeText(this, "Use the play button to listen", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onFileLongClick(FileItem file) {
        onFileClick(file);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadRecordings();
    }
}