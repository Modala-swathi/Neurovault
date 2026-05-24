package com.example.stegovaultmp.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import androidx.appcompat.app.AppCompatActivity;
import com.example.stegovaultmp.ui.AuditLogActivity;
import com.example.stegovaultmp.utils.AuditLogger;
import com.example.stegovaultmp.R;
import android.content.Intent;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
public class AddNoteActivity extends AppCompatActivity {

    private EditText etTitle, etContent;
    private Button btnSave, btnCancel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_note);

        etTitle = findViewById(R.id.etNoteTitle);
        etContent = findViewById(R.id.etNoteContent);
        btnSave = findViewById(R.id.btnSaveNote);
        btnCancel = findViewById(R.id.btnCancelNote);

        btnCancel.setOnClickListener(v -> finish());

        btnSave.setOnClickListener(v -> {
            String title = etTitle.getText().toString();
            String content = etContent.getText().toString();

            Intent result = new Intent();
            result.putExtra("title", title);
            result.putExtra("content", content);
            setResult(RESULT_OK, result);
            finish();
        });
        AuditLogger.log(this,
                "SecretNotes - A note is added");
    }
}