package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.example.stegovaultmp.utils.AuditLogger;
public class ShareShardsActivity extends BaseSecureActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_share_shards);

        Toolbar toolbar = findViewById(R.id.toolbarShareShards);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle("NeuroVault");
            }
        }

        LinearLayout cardSplit      = findViewById(R.id.cardSplitKey);
        LinearLayout cardRecover    = findViewById(R.id.cardRecoverKey);
        LinearLayout cardHelpFriend = findViewById(R.id.cardHelpFriend);
        BottomNavigationView bottom = findViewById(R.id.bottomMainNavShareShards);

        cardSplit.setOnClickListener(v -> {
            Intent splitIntent = new Intent(this, SplitKeyFilesActivity.class);
            // Forward the session key so SplitKeyFilesActivity can split the vault key
            String key = getIntent().getStringExtra(VaultActivity.EXTRA_SESSION_KEY_BASE64);
            if (key != null) splitIntent.putExtra(VaultActivity.EXTRA_SESSION_KEY_BASE64, key);
            startActivity(splitIntent);
        });
        cardRecover.setOnClickListener(v -> startActivity(new Intent(this, RecoverKeyActivity.class)));

        if (cardHelpFriend != null) {
            cardHelpFriend.setOnClickListener(v -> {
                Intent i = new Intent(this, RegenerateShardActivity.class);
                // Forward session key if available (not strictly needed — activity self-heals)
                String key = getIntent().getStringExtra(VaultActivity.EXTRA_SESSION_KEY_BASE64);
                if (key != null) i.putExtra(VaultActivity.EXTRA_SESSION_KEY_BASE64, key);
                startActivity(i);
            });
        }

        if (bottom != null) {
            bottom.setSelectedItemId(R.id.nav_share_shards);
            bottom.setOnItemSelectedListener(item -> handleMainNavAction(item.getItemId()));
            bottom.setOnItemReselectedListener(item -> handleMainNavAction(item.getItemId()));
        }
        AuditLogger.log(
                this,
                "Shrads activity is being used"
        );
    }

    private boolean handleMainNavAction(int id) {
        if (id == R.id.nav_files) {
            startActivity(new Intent(this, VaultActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_trust_share) {
            startActivity(new Intent(this, TrustShareActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_share_shards) {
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
}

