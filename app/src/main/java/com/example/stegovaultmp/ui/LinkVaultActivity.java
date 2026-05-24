package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.utils.AuditLogger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class LinkVaultActivity extends BaseSecureActivity {

    private static final String LINKS_FILE_NAME = "secret_links.dat";

    private CryptoManager cryptoManager;
    private EditText etName;
    private EditText etLink;
    private Button btnSaveLink;
    private ListView listLinks;
    private ArrayAdapter<LinkItem> linksAdapter;
    private List<LinkItem> links;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_link_vault);

        LinkVaultActivity.this.setTitle("Secret Links");
        CryptoManager.initializeContext(this);
        try {
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Encryption unavailable: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        etName = findViewById(R.id.etName);
        etLink = findViewById(R.id.etLink);
        btnSaveLink = findViewById(R.id.btnSaveLink);
        listLinks = findViewById(R.id.listLinks);
        links = new ArrayList<>();
        linksAdapter = new ArrayAdapter<LinkItem>(this, android.R.layout.simple_list_item_2, android.R.id.text1, links) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                TextView tvTitle = view.findViewById(android.R.id.text1);
                TextView tvSubtitle = view.findViewById(android.R.id.text2);
                LinkItem link = getItem(position);
                if (link != null) {
                    tvTitle.setText(link.name);
                    tvSubtitle.setText(link.url);
                    // Set white background for better visibility
                    view.setBackgroundColor(Color.WHITE);
                    tvTitle.setTextColor(Color.BLACK);
                    tvSubtitle.setTextColor(Color.GRAY);
                }
                return view;
            }
        };
        listLinks.setAdapter(linksAdapter);

        btnSaveLink.setOnClickListener(v -> addLink());

        listLinks.setOnItemClickListener((parent, view, position, id) -> openLink(position));
        listLinks.setOnItemLongClickListener((parent, view, position, id) -> {
            promptDeleteLink(position);
            return true;
        });

        loadLinks();
        AuditLogger.log(
                this,
                "A secret link has been saved"
        );
    }

    private void addLink() {
        String name = etName.getText().toString().trim();
        String url = etLink.getText().toString().trim();
        if (TextUtils.isEmpty(name)) {
            Toast.makeText(this, "Enter a name for the link", Toast.LENGTH_SHORT).show();
            return;
        }
        if (TextUtils.isEmpty(url)) {
            Toast.makeText(this, "Enter a URL to save", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }

        links.add(0, new LinkItem(name, url));
        linksAdapter.notifyDataSetChanged();
        etName.setText("");
        etLink.setText("");
        saveLinks();
        Toast.makeText(this, "Link saved privately", Toast.LENGTH_SHORT).show();
    }

    private void openLink(int position) {
        String url = links.get(position).url;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open link", Toast.LENGTH_SHORT).show();
        }
    }

    private void promptDeleteLink(int position) {
        LinkItem item = links.get(position);
        new AlertDialog.Builder(this)
                .setTitle("Delete link?")
                .setMessage(item.name + "\n" + item.url)
                .setPositiveButton("Delete", (dialog, which) -> {
                    links.remove(position);
                    linksAdapter.notifyDataSetChanged();
                    saveLinks();
                    Toast.makeText(this, "Link deleted", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadLinks() {
        try {
            File file = new File(getFilesDir(), LINKS_FILE_NAME);
            if (!file.exists()) {
                return;
            }

            InputStream inputStream = new FileInputStream(file);
            byte[] encrypted = readAllBytes(inputStream);
            inputStream.close();

            String decrypted = cryptoManager.decrypt(new String(encrypted, StandardCharsets.ISO_8859_1));
            String[] savedLinks = decrypted.split("\n");
            links.clear();
            for (String item : savedLinks) {
                if (!TextUtils.isEmpty(item)) {
                    int tabIndex = item.indexOf('\t');
                    if (tabIndex > 0 && tabIndex < item.length() - 1) {
                        String name = item.substring(0, tabIndex);
                        String url = item.substring(tabIndex + 1);
                        links.add(new LinkItem(name, url));
                    } else {
                        String url = item.trim();
                        if (!url.isEmpty()) {
                            links.add(new LinkItem(url, url));
                        }
                    }
                }
            }
            linksAdapter.notifyDataSetChanged();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to load secret links", Toast.LENGTH_LONG).show();
        }
    }

    private void saveLinks() {
        try {
            File file = new File(getFilesDir(), LINKS_FILE_NAME);
            StringBuilder joined = new StringBuilder();
            for (LinkItem item : links) {
                joined.append(item.name)
                        .append('\t')
                        .append(item.url)
                        .append('\n');
            }
            String encrypted = cryptoManager.encrypt(joined.toString());
            FileOutputStream outputStream = new FileOutputStream(file);
            outputStream.write(encrypted.getBytes(StandardCharsets.ISO_8859_1));
            outputStream.close();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to save secret links", Toast.LENGTH_LONG).show();
        }
    }

    private byte[] readAllBytes(InputStream inputStream) throws Exception {
        byte[] buffer = new byte[8192];
        int bytesRead;
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        while ((bytesRead = inputStream.read(buffer)) != -1) {
            output.write(buffer, 0, bytesRead);
        }
        return output.toByteArray();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private static class LinkItem {
        final String name;
        final String url;

        LinkItem(String name, String url) {
            this.name = name;
            this.url = url;
        }

        @Override
        public String toString() {
            return name;
        }
    }
}