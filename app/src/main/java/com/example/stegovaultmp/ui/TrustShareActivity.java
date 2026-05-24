package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.utils.AuditLogger;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class TrustShareActivity extends BaseSecureActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_trust_share);

        Toolbar toolbar = findViewById(R.id.toolbarTrustShare);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle("NeuroVault");
            }
        }

        LinearLayout cardTrustSend = findViewById(R.id.cardTrustSend);
        LinearLayout cardTrustReceive = findViewById(R.id.cardTrustReceive);
        LinearLayout cardTrustViewReceived = findViewById(R.id.cardTrustViewReceived);
        BottomNavigationView bottomMainNav = findViewById(R.id.bottomMainNavTrustShare);

        cardTrustSend.setOnClickListener(v -> openTrustSendFiles());
        cardTrustReceive.setOnClickListener(v -> openTrustReceive());
        cardTrustViewReceived.setOnClickListener(v -> openReceivedFiles());

        if (bottomMainNav != null) {
            bottomMainNav.setSelectedItemId(R.id.nav_trust_share);
            bottomMainNav.setOnItemSelectedListener(item -> handleMainNavAction(item.getItemId()));
            bottomMainNav.setOnItemReselectedListener(item -> handleMainNavAction(item.getItemId()));
        }
        AuditLogger.log(
                this,
                "A File has been shared through trust ring"
        );
    }

    private boolean handleMainNavAction(int id) {
        if (id == R.id.nav_files) {
            startActivity(new Intent(this, VaultActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_trust_share) {
            return true;
        }
        if (id == R.id.nav_share_shards) {
            startActivity(new Intent(this, ShareShardsActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_secrets) {
            startActivity(new Intent(this, SecretsActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_more) {
            startActivity(new Intent(this, MoreActivity.class));
            finish();
            return true;
        }
        return false;
    }

    private void openTrustSendFiles() {
        Intent i = new Intent(this, TrustSendFilesActivity.class);
        i.putExtra(
                VaultActivity.EXTRA_SESSION_KEY_BASE64,
                getIntent().getStringExtra(VaultActivity.EXTRA_SESSION_KEY_BASE64)
        );
        startActivity(i);
    }

    private void openTrustReceive() {
        Intent trustIntent = new Intent(this, TrustRingActivity.class);
        trustIntent.putExtra(TrustRingActivity.EXTRA_MODE, TrustRingActivity.MODE_RECEIVE);
        startActivity(trustIntent);
    }

    private void openReceivedFiles() {
        startActivity(ReceivedFilesActivity.createIntent(this, ReceivedFilesActivity.INBOX_TRUST));
    }
}
