package com.example.stegovaultmp.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.cardview.widget.CardView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.example.stegovaultmp.utils.AuditLogger;
import org.json.JSONObject;
import android.content.Intent;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

public class NotesActivity extends AppCompatActivity {

    private static final String TAG = "NotesActivity";
    private static final String NOTES_FOLDER = "notes";
    private static final String NOTE_EXTENSION = ".json.enc";

    private static final SimpleDateFormat DATE_FORMAT =
            new SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.US);

    private CryptoManager cryptoManager;

    private GridLayout llNotes;
    private TextView tvNotesCount;
    private TextView tvEmpty;

    private FloatingActionButton fabAdd;
    private EditText etSearch;
    private ImageView ivToggleView;
    private ActivityResultLauncher<Intent> addNoteLauncher;
    private int viewMode = 0;
    // 0 = list
// 1 = grid
// 2 = compact grid
    private String currentSearch = "";

    private File notesFolder;
    private final List<NoteItem> notes = new ArrayList<>();
    private boolean isLoading = false;

    private final int[] noteColors = {

            // Dark base cards with purple tint
            Color.parseColor("#1E1B2E"), // deep dark purple (primary card)
            Color.parseColor("#221A3A"), // slightly lighter purple-black
            Color.parseColor("#241733"), // muted violet dark
            Color.parseColor("#1A1625"), // near-black purple shade

            // Accent dark tones (still readable text contrast)
            Color.parseColor("#2A1F3D"), // soft royal purple dark
            Color.parseColor("#1C2230"), // blue-purple dark hybrid
            Color.parseColor("#2B1B2F"), // wine-purple dark tone

            // Subtle highlight card (rare emphasis)
            Color.parseColor("#33214A")  // soft glowing purple dark
    };

    private static class NoteItem {
        String fileName;
        String title;
        String content;
        long timestamp;
        boolean pinned = false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notes);

        Toolbar toolbar = findViewById(R.id.toolbarNotes);
        setSupportActionBar(toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Secret Notes");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        toolbar.setNavigationOnClickListener(v -> onBackPressed());

        // Crypto init
        CryptoManager.initializeContext(this);

        try {
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Crypto init failed", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Views
        llNotes = findViewById(R.id.llNotes);
        tvNotesCount = findViewById(R.id.tvNotesCount);
        tvEmpty = findViewById(R.id.tvNotesEmpty);
        fabAdd = findViewById(R.id.fabAddNote);

        etSearch = findViewById(R.id.etSearch);
        ivToggleView = findViewById(R.id.ivToggleView);

        // Folder setup
        notesFolder = new File(getFilesDir(), NOTES_FOLDER);
        if (!notesFolder.exists()) notesFolder.mkdirs();

        // FAB → Add note
        fabAdd.setOnClickListener(v -> {
            Intent intent = new Intent(NotesActivity.this, AddNoteActivity.class);
            addNoteLauncher.launch(intent);
        });
        addNoteLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {

                        String title = result.getData().getStringExtra("title");
                        String content = result.getData().getStringExtra("content");

                        saveNote(null, title, content);
                    }
                }
        );
        // SEARCH
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentSearch = s.toString().trim().toLowerCase(Locale.US);
                renderNotes();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        // VIEW TOGGLE → now uses dialog system (NOT boolean grid mode)
        ivToggleView.setOnClickListener(v -> showViewOptions());

        // Load notes
        loadNotes();
        AuditLogger.log(
                this,
                "A note has been saved"
        );
    }
    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        getMenuInflater().inflate(R.menu.menu_notes, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(android.view.MenuItem item) {

        if (item.getItemId() == R.id.action_search) {
            toggleSearchBar();
            return true;
        }

        if (item.getItemId() == R.id.action_view) {
            showViewOptions();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }
    @Override
    protected void onResume() {
        super.onResume();
        loadNotes();
    }
    private void toggleSearchBar() {
        etSearch.setVisibility(
                etSearch.getVisibility() == View.VISIBLE
                        ? View.GONE
                        : View.VISIBLE
        );
    }
    private void showViewOptions() {

        String[] options = {
                "List View",
                "Grid View",
                "Compact Grid"
        };

        new AlertDialog.Builder(this)
                .setTitle("View Mode")
                .setItems(options, (d, which) -> {

                    viewMode = which;
                    renderNotes();

                }).show();
    }

    private void loadNotes() {

        if (isLoading) return;
        isLoading = true;

        new Thread(() -> {

            notes.clear();

            File[] files = notesFolder.listFiles((d, n) ->
                    n.endsWith(NOTE_EXTENSION));

            if (files != null) {

                Arrays.sort(files, (a, b) ->
                        Long.compare(b.lastModified(), a.lastModified()));

                for (File file : files) {

                    try {

                        String json = cryptoManager.decrypt(read(file));
                        JSONObject obj = new JSONObject(json);

                        NoteItem n = new NoteItem();
                        n.fileName = file.getName();
                        n.title = obj.optString("title");
                        n.content = obj.optString("content");
                        n.timestamp = obj.optLong("timestamp");
                        n.pinned = obj.optBoolean("pinned", false);

                        notes.add(n);

                    } catch (Exception e) {
                        Log.e(TAG, "load error", e);
                    }
                }

                notes.sort((a, b) -> {
                    if (a.pinned != b.pinned)
                        return a.pinned ? -1 : 1;
                    return Long.compare(b.timestamp, a.timestamp);
                });
            }

            runOnUiThread(() -> {
                renderNotes();
                isLoading = false;
            });

        }).start();
    }

    private void renderNotes() {

        llNotes.removeAllViews();

        int spanCount;
        int screenWidth = getResources().getDisplayMetrics().widthPixels;

        switch (viewMode) {
            case 1: // GRID
                spanCount = 2;
                break;
            case 2: // COMPACT
                spanCount = 3;
                break;
            case 0: // LIST
            default:
                spanCount = 1;
                break;
        }

        llNotes.setColumnCount(spanCount);

        tvNotesCount.setText(notes.size() + " Notes");

        for (NoteItem note : notes) {

            // SEARCH FILTER
            if (!TextUtils.isEmpty(currentSearch)) {
                String combined = (note.title + " " + note.content).toLowerCase(Locale.US);
                if (!combined.contains(currentSearch)) continue;
            }

            CardView card = new CardView(this);

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.setMargins(20, 20, 20, 10);

            if (viewMode == 0) {
                lp.width = GridLayout.LayoutParams.MATCH_PARENT;
            } else {
                lp.width = screenWidth / spanCount - 40;
            }

            lp.height = GridLayout.LayoutParams.WRAP_CONTENT;

            card.setLayoutParams(lp);
            card.setRadius(25f);
            card.setCardElevation(8f);

            // ✅ FIXED: stable color per note (NO RANDOM FLICKER)
            int colorIndex = Math.abs(note.fileName.hashCode()) % noteColors.length;
            card.setCardBackgroundColor(Color.WHITE);

            LinearLayout container = new LinearLayout(this);
            container.setOrientation(LinearLayout.VERTICAL);

            int pad = (viewMode == 2) ? 20 : 30;
            container.setPadding(pad, pad, pad, pad);

            // TITLE
            TextView title = new TextView(this);
            title.setText(note.pinned ? "📌 " + note.title : note.title);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextSize(viewMode == 2 ? 16f : 18f);
            title.setTextColor(Color.BLACK);

            // CONTENT PREVIEW
            TextView content = new TextView(this);

            if (viewMode != 2) {
                String preview = note.content.replace("\n", " ");
                int limit = (viewMode == 1) ? 80 : 120;

                if (preview.length() > limit) {
                    preview = preview.substring(0, limit) + "...";
                }

                content.setText(preview);
                content.setTextColor(Color.BLACK);
            }

            // DATE
            TextView date = new TextView(this);
            date.setText(DATE_FORMAT.format(new Date(note.timestamp)));
            date.setTextSize(12f);
            date.setTextColor(Color.GRAY);

            container.addView(title);

            if (viewMode != 2) {
                container.addView(content);
            }

            container.addView(date);

            card.addView(container);

            // CLICK → OPEN NOTE
            card.setOnClickListener(v -> showNoteDetails(note));

            // LONG PRESS MENU
            card.setOnLongClickListener(v -> {

                PopupMenu p = new PopupMenu(this, v);
                p.getMenu().add(note.pinned ? "Unpin" : "Pin");
                p.getMenu().add("Edit");
                p.getMenu().add("Delete");

                p.setOnMenuItemClickListener(item -> {

                    String t = item.getTitle().toString();

                    if (t.equals("Edit")) {
                        showNoteDialog(note);
                    } else if (t.equals("Delete")) {
                        deleteNote(note);
                    } else {
                        note.pinned = !note.pinned;
                        saveNote(note, note.title, note.content);
                    }

                    return true;
                });

                p.show();
                return true;
            });

            llNotes.addView(card);
        }

        tvEmpty.setVisibility(llNotes.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private void showNoteDialog(NoteItem existing) {

        View v = LayoutInflater.from(this).inflate(R.layout.dialog_add_note, null);

        EditText t = v.findViewById(R.id.etNoteTitle);
        EditText c = v.findViewById(R.id.etNoteContent);

        if (existing != null) {
            t.setText(existing.title);
            c.setText(existing.content);
        }

        AlertDialog d = new AlertDialog.Builder(this).setView(v).create();
        d.show();

        v.findViewById(R.id.btnCancelNote).setOnClickListener(x -> d.dismiss());

        v.findViewById(R.id.btnSaveNote).setOnClickListener(x -> {
            saveNote(existing,
                    t.getText().toString(),
                    c.getText().toString());
            d.dismiss();
        });
    }

    private void showNoteDetails(NoteItem n) {
        new AlertDialog.Builder(this)
                .setTitle(n.title)
                .setMessage(n.content)
                .setPositiveButton("OK", null)
                .show();
    }

    private void deleteNote(NoteItem n) {
        new File(notesFolder, n.fileName).delete();
        loadNotes();
    }

    private void saveNote(NoteItem e, String t, String c) {

        new Thread(() -> {
            try {
                JSONObject o = new JSONObject();
                o.put("title", t);
                o.put("content", c);
                o.put("timestamp", System.currentTimeMillis());
                o.put("pinned", e != null && e.pinned);

                String name = e == null
                        ? "note_" + System.currentTimeMillis() + NOTE_EXTENSION
                        : e.fileName;

                write(new File(notesFolder, name),
                        cryptoManager.encrypt(o.toString()));

                runOnUiThread(this::loadNotes);

            } catch (Exception ex) {
                Log.e(TAG, "save error", ex);
            }
        }).start();
    }

    private String read(File f) throws Exception {
        FileInputStream i = new FileInputStream(f);
        byte[] b = new byte[(int) f.length()];
        i.read(b);
        i.close();
        return new String(b, StandardCharsets.UTF_8);
    }

    private void write(File f, String d) throws Exception {
        FileOutputStream o = new FileOutputStream(f);
        o.write(d.getBytes(StandardCharsets.UTF_8));
        o.close();
    }
}