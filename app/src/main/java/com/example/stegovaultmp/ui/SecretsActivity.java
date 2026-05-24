package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Base64;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.database.SecretContact;
import com.example.stegovaultmp.database.VaultDatabase;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class SecretsActivity extends BaseSecureActivity {

    private LinearLayout notes;
    private LinearLayout links;
    private LinearLayout diary;
    private LinearLayout voice;
    private LinearLayout contacts;
    private LinearLayout idCards;
    private TextView tvNotesCount;

    // Search result container
    private LinearLayout llSearchResults;
    private TextView tvSearchEmpty;

    private String searchQuery = "";

    private CryptoManager cryptoManager;
    private VaultDatabase database;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_secrets);

        Toolbar toolbar = findViewById(R.id.toolbarSecrets);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayShowTitleEnabled(true);
                getSupportActionBar().setTitle("NeuroVault");
            }
        }

        // Init crypto + DB
        try {
            CryptoManager.initializeContext(this);
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Crypto init failed", Toast.LENGTH_SHORT).show();
        }
        database = VaultDatabase.getDatabase(this);

        notes    = findViewById(R.id.cardNotes);
        links    = findViewById(R.id.cardLinks);
        diary    = findViewById(R.id.cardDiary);
        voice    = findViewById(R.id.cardVoice);
        contacts = findViewById(R.id.cardContacts);
        idCards  = findViewById(R.id.cardIdCards);
        tvNotesCount  = findViewById(R.id.tvNotesCount);
        tvSearchEmpty = findViewById(R.id.tvSecretSearchEmpty);

        // Reuse the existing search result views as our results container
        // tvSecretSearchTitle → we'll use as section header inside llSearchResults
        // rvSecretSearchResults → hide it, we use our own LinearLayout

        View rvOld = findViewById(R.id.rvSecretSearchResults);
        if (rvOld != null) rvOld.setVisibility(View.GONE);
        View tvOldTitle = findViewById(R.id.tvSecretSearchTitle);
        if (tvOldTitle != null) tvOldTitle.setVisibility(View.GONE);

        // Build a LinearLayout for search results dynamically added inside the NestedScrollView
        // We inject it right after the gridSecrets in onCreate
        buildSearchResultsContainer();

        notes.setOnClickListener(v -> startActivity(new Intent(this, NotesActivity.class)));
        links.setOnClickListener(v -> startActivity(new Intent(this, LinkVaultActivity.class)));
        diary.setOnClickListener(v -> startActivity(new Intent(this, EncryptedDiaryActivity.class)));
        voice.setOnClickListener(v -> startActivity(new Intent(this, VoiceMemoActivity.class)));
        contacts.setOnClickListener(v -> startActivity(new Intent(this, SecretContactsActivity.class)));
        idCards.setOnClickListener(v -> startActivity(new Intent(this, CardScannerActivity.class)));

        BottomNavigationView bottom = findViewById(R.id.bottomMainNavSecrets);
        if (bottom != null) {
            bottom.setSelectedItemId(R.id.nav_secrets);
            bottom.setOnItemSelectedListener(item -> handleMainNavAction(item.getItemId()));
            bottom.setOnItemReselectedListener(item -> handleMainNavAction(item.getItemId()));
        }

        loadNoteSummary();
    }

    /** Inject a LinearLayout into the layout to hold search results. */
    private void buildSearchResultsContainer() {
        LinearLayout gridView = findViewById(R.id.gridSecrets);
        if (gridView == null) return;
        android.view.ViewParent vp = gridView.getParent();
        if (!(vp instanceof LinearLayout)) return;
        LinearLayout outerParent = (LinearLayout) vp;

        llSearchResults = new LinearLayout(this);
        llSearchResults.setOrientation(LinearLayout.VERTICAL);
        llSearchResults.setPadding(0, dp(8), 0, 0);
        llSearchResults.setVisibility(View.GONE);

        int idx = outerParent.indexOfChild(gridView);
        outerParent.addView(llSearchResults, idx + 1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadNoteSummary();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.secrets_toolbar_menu, menu);

        MenuItem searchItem = menu.findItem(R.id.menu_search);
        if (searchItem != null) {
            SearchView searchView = (SearchView) searchItem.getActionView();
            if (searchView != null) {
                styleSearchView(searchView);
                searchView.setQueryHint("Search inside secrets\u2026");
                searchView.setMaxWidth(Integer.MAX_VALUE);
                if (searchQuery != null && !searchQuery.isEmpty()) {
                    searchItem.expandActionView();
                    searchView.setQuery(searchQuery, false);
                    searchView.clearFocus();
                }
                searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        searchQuery = query == null ? "" : query.trim();
                        runSearch(searchQuery);
                        searchView.clearFocus();
                        return true;
                    }
                    @Override
                    public boolean onQueryTextChange(String newText) {
                        searchQuery = newText == null ? "" : newText.trim();
                        runSearch(searchQuery);
                        return true;
                    }
                });
                searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
                    @Override public boolean onMenuItemActionExpand(MenuItem item) { return true; }
                    @Override
                    public boolean onMenuItemActionCollapse(MenuItem item) {
                        searchQuery = "";
                        showAllCards();
                        return true;
                    }
                });
            }
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        return super.onOptionsItemSelected(item);
    }

    // ─── Search ──────────────────────────────────────────────────────────────

    /** Show all 6 cards, hide results panel. */
    private void showAllCards() {
        setVisible(notes,    true);
        setVisible(links,    true);
        setVisible(diary,    true);
        setVisible(voice,    true);
        setVisible(contacts, true);
        setVisible(idCards,  true);
        if (llSearchResults != null) llSearchResults.setVisibility(View.GONE);
        if (tvSearchEmpty != null)   tvSearchEmpty.setVisibility(View.GONE);
    }

    /**
     * Hide all 6 cards, search across all 6 data stores in background,
     * then show grouped text results.
     */
    private void runSearch(String query) {
        if (query == null || query.trim().isEmpty()) {
            showAllCards();
            return;
        }

        // Hide the cards while searching
        setVisible(notes,    false);
        setVisible(links,    false);
        setVisible(diary,    false);
        setVisible(voice,    false);
        setVisible(contacts, false);
        setVisible(idCards,  false);
        if (llSearchResults != null) llSearchResults.setVisibility(View.GONE);
        if (tvSearchEmpty != null)   tvSearchEmpty.setVisibility(View.GONE);

        final String lower = query.trim().toLowerCase(Locale.ROOT);

        new Thread(() -> {
            List<ResultGroup> groups = new ArrayList<>();

            // 1. Notes  – search title
            groups.add(searchNotes(lower));

            // 2. Links – search name
            groups.add(searchLinks(lower));

            // 3. Diary – search date string
            groups.add(searchDiary(lower));

            // 4. Voice – search fileName from DB
            groups.add(searchVoice(lower));

            // 5. Contacts – decrypt & search name
            groups.add(searchContacts(lower));

            // 6. ID Cards – search name + category from meta files
            groups.add(searchIdCards(lower));

            runOnUiThread(() -> showResults(groups, query));
        }).start();
    }

    private void showResults(List<ResultGroup> groups, String query) {
        if (llSearchResults == null) return;
        llSearchResults.removeAllViews();

        int totalHits = 0;
        for (ResultGroup g : groups) totalHits += g.items.size();

        if (totalHits == 0) {
            llSearchResults.setVisibility(View.GONE);
            if (tvSearchEmpty != null) {
                tvSearchEmpty.setText("No results found for \"" + query + "\"");
                tvSearchEmpty.setVisibility(View.VISIBLE);
            }
            return;
        }

        if (tvSearchEmpty != null) tvSearchEmpty.setVisibility(View.GONE);

        for (ResultGroup group : groups) {
            if (group.items.isEmpty()) continue;

            // Section header
            TextView header = new TextView(this);
            header.setText(group.category.toUpperCase(Locale.ROOT));
            header.setTextColor(0xFF9A97B8);   // vault_text_muted
            header.setTextSize(11f);
            header.setLetterSpacing(0.12f);
            header.setPadding(0, 28, 0, 8);
            llSearchResults.addView(header);

            for (ResultItem item : group.items) {
                View row = buildResultRow(item, group.intentClass);
                llSearchResults.addView(row);
            }
        }

        llSearchResults.setVisibility(View.VISIBLE);
    }

    private View buildResultRow(ResultItem item, Class<?> targetClass) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        int padV = dp(12), padH = dp(14);
        row.setPadding(padH, padV, padH, padV);
        row.setBackgroundResource(R.drawable.bg_stat_card);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);

        TextView tvName = new TextView(this);
        tvName.setText(item.title);
        tvName.setTextColor(0xFFEDEBFF);  // vault_text_primary
        tvName.setTextSize(14f);
        row.addView(tvName);

        if (item.subtitle != null && !item.subtitle.isEmpty()) {
            TextView tvSub = new TextView(this);
            tvSub.setText(item.subtitle);
            tvSub.setTextColor(0xFF9A97B8); // vault_text_muted
            tvSub.setTextSize(12f);
            tvSub.setPadding(0, dp(2), 0, 0);
            row.addView(tvSub);
        }

        if (targetClass != null) {
            row.setClickable(true);
            row.setFocusable(true);
            // Resolve the ripple attr safely
            android.util.TypedValue tv = new android.util.TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                row.setForeground(androidx.core.content.ContextCompat.getDrawable(this, tv.resourceId));
            }
            row.setOnClickListener(v -> startActivity(new Intent(this, targetClass)));
        }

        return row;
    }

    private int dp(int px) {
        return Math.round(px * getResources().getDisplayMetrics().density);
    }

    // ─── Per-category search ──────────────────────────────────────────────────

    private ResultGroup searchNotes(String lower) {
        ResultGroup g = new ResultGroup("📝 Notes", NotesActivity.class);
        if (cryptoManager == null) return g;
        try {
            File folder = new File(getFilesDir(), "notes");
            if (!folder.exists()) return g;
            File[] files = folder.listFiles((d, n) -> n.endsWith(".json.enc"));
            if (files == null) return g;
            for (File f : files) {
                try {
                    String json = cryptoManager.decrypt(readString(f, StandardCharsets.UTF_8));
                    JSONObject obj = new JSONObject(json);
                    String title   = obj.optString("title", "");
                    String content = obj.optString("content", "");
                    if (title.toLowerCase(Locale.ROOT).contains(lower)
                            || content.toLowerCase(Locale.ROOT).contains(lower)) {
                        String preview = content.replace("\n", " ");
                        if (preview.length() > 50) preview = preview.substring(0, 50) + "…";
                        g.items.add(new ResultItem(
                                title.isEmpty() ? "(untitled note)" : title, preview));
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return g;
    }

    private ResultGroup searchLinks(String lower) {
        ResultGroup g = new ResultGroup("🔗 Links", LinkVaultActivity.class);
        if (cryptoManager == null) return g;
        try {
            File file = new File(getFilesDir(), "secret_links.dat");
            if (!file.exists()) return g;
            String decrypted = cryptoManager.decrypt(
                    readString(file, StandardCharsets.ISO_8859_1));
            String[] lines = decrypted.split("\n");
            for (String line : lines) {
                if (line.trim().isEmpty()) continue;
                int tab = line.indexOf('\t');
                String name = tab > 0 ? line.substring(0, tab) : line.trim();
                String url  = tab > 0 ? line.substring(tab + 1) : "";
                if (name.toLowerCase(Locale.ROOT).contains(lower)
                        || url.toLowerCase(Locale.ROOT).contains(lower)) {
                    g.items.add(new ResultItem(name, url));
                }
            }
        } catch (Exception ignored) {}
        return g;
    }

    private ResultGroup searchDiary(String lower) {
        ResultGroup g = new ResultGroup("📔 Diary", EncryptedDiaryActivity.class);
        try {
            File folder = new File(getFilesDir(), "diary");
            if (!folder.exists()) return g;
            File[] files = folder.listFiles((d, n) -> n.endsWith(".json.enc"));
            if (files == null) return g;
            // Sort newest first
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            
            SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat displayFormat = new SimpleDateFormat("MMM dd, yyyy", Locale.US);
            
            for (File f : files) {
                // File name = date string like "2024-05-07"
                String dateName = f.getName().replace(".json.enc", "");
                try {
                    java.util.Date d = parseFormat.parse(dateName);
                    String displayDate = d != null ? displayFormat.format(d) : dateName;
                    if (dateName.contains(lower)
                            || displayDate.toLowerCase(Locale.ROOT).contains(lower)) {
                        g.items.add(new ResultItem(displayDate, "Diary entry"));
                    }
                } catch (Exception ignored) {
                    if (dateName.toLowerCase(Locale.ROOT).contains(lower)) {
                        g.items.add(new ResultItem(dateName, "Diary entry"));
                    }
                }
            }
        } catch (Exception ignored) {}
        return g;
    }

    private ResultGroup searchVoice(String lower) {
        ResultGroup g = new ResultGroup("🎙️ Voice", VoiceMemoActivity.class);
        if (database == null) return g;
        try {
            List<com.example.stegovaultmp.database.FileItem> recordings =
                    database.fileDao().getVoiceMemoFiles();
            for (com.example.stegovaultmp.database.FileItem item : recordings) {
                String name = item.fileName == null ? "" : item.fileName;
                if (name.toLowerCase(Locale.ROOT).contains(lower)) {
                    g.items.add(new ResultItem(name, item.getDisplaySize()));
                }
            }
        } catch (Exception ignored) {}
        return g;
    }

    private ResultGroup searchContacts(String lower) {
        ResultGroup g = new ResultGroup("👤 Contacts", SecretContactsActivity.class);
        if (cryptoManager == null || database == null) return g;
        try {
            List<SecretContact> list = database.secretContactDao().getAllContacts();
            for (SecretContact c : list) {
                if (c.encryptedPayload == null || c.iv == null) continue;
                try {
                    byte[] cipher = Base64.decode(c.encryptedPayload, Base64.NO_WRAP);
                    byte[] iv     = Base64.decode(c.iv, Base64.NO_WRAP);
                    byte[] plain  = cryptoManager.decryptBytes(cipher, iv);
                    JSONObject obj = new JSONObject(new String(plain, StandardCharsets.UTF_8));
                    String name  = obj.optString("name", "");
                    String phone = obj.optString("phone", "");
                    String email = obj.optString("email", "");
                    String combined = (name + " " + phone + " " + email).toLowerCase(Locale.ROOT);
                    if (combined.contains(lower)) {
                        String sub = phone.isEmpty() ? email : phone;
                        g.items.add(new ResultItem(name.isEmpty() ? "Secret contact" : name, sub));
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return g;
    }

    private ResultGroup searchIdCards(String lower) {
        ResultGroup g = new ResultGroup("🪪 ID Cards", CardScannerActivity.class);
        if (cryptoManager == null) return g;
        try {
            File folder = new File(getFilesDir(), "card_ids");
            if (!folder.exists()) return g;
            File[] files = folder.listFiles((d, n) -> n.endsWith(".meta.enc"));
            if (files == null) return g;
            for (File metaFile : files) {
                try {
                    String decrypted = cryptoManager.decrypt(
                            readString(metaFile, StandardCharsets.ISO_8859_1));
                    JSONObject obj = new JSONObject(decrypted);
                    String name     = obj.optString("name", "");
                    String category = obj.optString("category", "");
                    String idNumber = obj.optString("idNumber", "");
                    String combined = (name + " " + category + " " + idNumber).toLowerCase(Locale.ROOT);
                    if (combined.contains(lower)) {
                        g.items.add(new ResultItem(
                                name.isEmpty() ? "Unknown Document" : name,
                                category + (idNumber.isEmpty() ? "" : " • " + idNumber)));
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return g;
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private String readString(File f, java.nio.charset.Charset charset) throws Exception {
        FileInputStream fis = new FileInputStream(f);
        byte[] buf = new byte[(int) f.length()];
        //noinspection ResultOfMethodCallIgnored
        fis.read(buf);
        fis.close();
        return new String(buf, charset);
    }

    private static class ResultGroup {
        final String category;
        final Class<?> intentClass;
        final List<ResultItem> items = new ArrayList<>();
        ResultGroup(String category, Class<?> intentClass) {
            this.category = category;
            this.intentClass = intentClass;
        }
    }

    private static class ResultItem {
        final String title;
        final String subtitle;
        ResultItem(String title, String subtitle) {
            this.title    = title;
            this.subtitle = subtitle;
        }
    }

    // ─── Misc ─────────────────────────────────────────────────────────────────

    private void styleSearchView(SearchView searchView) {
        EditText searchEditText = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
        if (searchEditText != null) {
            searchEditText.setTextColor(0xFFEDEBFF);
            searchEditText.setHintTextColor(0xFF9A97B8);
            searchEditText.setBackgroundColor(Color.TRANSPARENT);
        }
        ImageView closeButton = searchView.findViewById(androidx.appcompat.R.id.search_close_btn);
        if (closeButton != null) closeButton.setColorFilter(0xFF9A97B8);
        ImageView searchMagIcon = searchView.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (searchMagIcon != null) searchMagIcon.setColorFilter(0xFF00E5FF);
    }

    private void loadNoteSummary() {
        new Thread(() -> {
            File noteFolder = new File(getFilesDir(), "notes");
            int noteCount = 0;
            if (noteFolder.exists()) {
                File[] files = noteFolder.listFiles(
                        (dir, name) -> name.toLowerCase().endsWith(".json.enc"));
                if (files != null) noteCount = files.length;
            }
            final String countText = noteCount == 0 ? "No notes yet"
                    : noteCount == 1 ? "1 note" : noteCount + " notes";
            runOnUiThread(() -> {
                if (tvNotesCount != null) tvNotesCount.setText(countText);
            });
        }).start();
    }

    private void setVisible(View view, boolean visible) {
        if (view != null) view.setVisibility(visible ? View.VISIBLE : View.GONE);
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
            startActivity(new Intent(this, ShareShardsActivity.class));
            finish();
            return true;
        }
        if (id == R.id.nav_secrets) return true;
        if (id == R.id.nav_more) {
            startActivity(new Intent(this, MoreActivity.class));
            finish();
            return true;
        }
        return false;
    }
}
