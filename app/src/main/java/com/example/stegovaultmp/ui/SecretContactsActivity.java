package com.example.stegovaultmp.ui;

import android.content.DialogInterface;
import android.os.Bundle;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.database.SecretContact;
import com.example.stegovaultmp.database.VaultDatabase;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.example.stegovaultmp.utils.AuditLogger;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class SecretContactsActivity extends AppCompatActivity {

    private VaultDatabase database;
    private CryptoManager cryptoManager;
    private SecretContactAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_secret_contacts);

        Toolbar toolbar = findViewById(R.id.toolbarSecretContacts);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Secret Contacts");
        }

        cryptoManager = initializeCrypto();
        database = VaultDatabase.getDatabase(this);

        RecyclerView recyclerView = findViewById(R.id.rvSecretContacts);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SecretContactAdapter();
        recyclerView.setAdapter(adapter);

        adapter.setOnContactListener(new SecretContactAdapter.OnContactListener() {
            @Override
            public void onContactClick(SecretContact contact) {
                showContactDetails(contact);
            }

            @Override
            public void onContactLongClick(SecretContact contact) {
                confirmDelete(contact);
            }
        });

        FloatingActionButton fabAdd = findViewById(R.id.fabAddContact);
        fabAdd.setOnClickListener(v -> showAddContactDialog());

        loadContacts();
        AuditLogger.log(
                this,
                "A secret contact has been saved"
        );
    }

    private CryptoManager initializeCrypto() {
        CryptoManager.initializeContext(this);
        try {
            return new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Crypto unavailable", Toast.LENGTH_LONG).show();
            finish();
            return null;
        }
    }

    private void loadContacts() {
        new Thread(() -> {
            List<SecretContact> contacts = database.secretContactDao().getAllContacts();
            for (SecretContact contact : contacts) {
                populateContactPreview(contact);
            }
            runOnUiThread(() -> adapter.updateContacts(contacts));
        }).start();
    }

    private void populateContactPreview(SecretContact contact) {
        if (contact == null || contact.encryptedPayload == null || contact.iv == null) {
            contact.displayName = "Secret contact";
            contact.displayMeta = "Tap to view details\nLong press to delete";
            return;
        }

        try {
            byte[] cipherBytes = Base64.decode(contact.encryptedPayload, Base64.NO_WRAP);
            byte[] ivBytes = Base64.decode(contact.iv, Base64.NO_WRAP);
            byte[] decryptedBytes = cryptoManager.decryptBytes(cipherBytes, ivBytes);
            String json = new String(decryptedBytes, StandardCharsets.UTF_8);
            JSONObject payload = new JSONObject(json);

            contact.displayName = payload.optString("name", "Secret contact");
            String phone = payload.optString("phone", "");
            String email = payload.optString("email", "");
            String notes = payload.optString("notes", "");
            StringBuilder meta = new StringBuilder();
            if (!phone.isEmpty()) meta.append(phone);
            if (!email.isEmpty()) {
                if (meta.length() > 0) meta.append(" | ");
                meta.append(email);
            }
            if (meta.length() == 0) {
                meta.append(notes.isEmpty() ? "Tap to view details" : notes);
            }
            contact.displayMeta = meta.toString();
        } catch (Exception e) {
            contact.displayName = "Locked contact";
            contact.displayMeta = "Unable to decrypt with current key";
        }
    }

    private void showAddContactDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_secret_contact, null, false);
        EditText etName = dialogView.findViewById(R.id.etContactName);
        EditText etPhone = dialogView.findViewById(R.id.etContactPhone);
        EditText etEmail = dialogView.findViewById(R.id.etContactEmail);
        EditText etNotes = dialogView.findViewById(R.id.etContactNotes);

        new AlertDialog.Builder(this)
                .setTitle("Add secret contact")
                .setView(dialogView)
                .setPositiveButton("Save", (dialog, which) -> {
                    String name = etName.getText().toString().trim();
                    String phone = etPhone.getText().toString().trim();
                    String email = etEmail.getText().toString().trim();
                    String notes = etNotes.getText().toString().trim();

                    if (name.isEmpty()) {
                        Toast.makeText(this, "Name is required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    saveSecretContact(name, phone, email, notes);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveSecretContact(String name, String phone, String email, String notes) {
        new Thread(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("name", name);
                payload.put("phone", phone);
                payload.put("email", email);
                payload.put("notes", notes);

                byte[] payloadBytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                CryptoManager.EncryptedData encrypted = cryptoManager.encryptBytes(payloadBytes);
                String payloadBase64 = Base64.encodeToString(encrypted.cipherText, Base64.NO_WRAP);
                String ivBase64 = Base64.encodeToString(encrypted.iv, Base64.NO_WRAP);

                SecretContact contact = new SecretContact(payloadBase64, ivBase64);
                database.secretContactDao().insertContact(contact);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Secret contact saved", Toast.LENGTH_SHORT).show();
                    loadContacts();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        "Could not save contact: " + e.getMessage(),
                        Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void showContactDetails(SecretContact contact) {
        try {
            byte[] cipherBytes = Base64.decode(contact.encryptedPayload, Base64.NO_WRAP);
            byte[] ivBytes = Base64.decode(contact.iv, Base64.NO_WRAP);
            byte[] decryptedBytes = cryptoManager.decryptBytes(cipherBytes, ivBytes);
            String json = new String(decryptedBytes, StandardCharsets.UTF_8);
            JSONObject payload = new JSONObject(json);

            String name = payload.optString("name", "Secret contact");
            String phone = payload.optString("phone", "");
            String email = payload.optString("email", "");
            String notes = payload.optString("notes", "");

            StringBuilder message = new StringBuilder();
            message.append("Name: ").append(name);
            if (!phone.isEmpty()) message.append("\nPhone: ").append(phone);
            if (!email.isEmpty()) message.append("\nEmail: ").append(email);
            if (!notes.isEmpty()) message.append("\nNotes: ").append(notes);

            new AlertDialog.Builder(this)
                    .setTitle("Contact details")
                    .setMessage(message.toString())
                    .setPositiveButton("Close", null)
                    .setNegativeButton("Delete", (dialog, which) -> confirmDelete(contact))
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "Unable to decrypt contact", Toast.LENGTH_LONG).show();
        }
    }

    private void confirmDelete(SecretContact contact) {
        new AlertDialog.Builder(this)
                .setTitle("Delete secret contact?")
                .setMessage("This contact will be permanently removed from the secret book.")
                .setPositiveButton("Delete", (dialog, which) -> deleteContact(contact))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteContact(SecretContact contact) {
        new Thread(() -> {
            database.secretContactDao().deleteContact(contact);
            runOnUiThread(() -> {
                Toast.makeText(this, "Secret contact deleted", Toast.LENGTH_SHORT).show();
                loadContacts();
            });
        }).start();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
