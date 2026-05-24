package com.example.stegovaultmp.ui;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Log;
import android.graphics.Color;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.app.AlertDialog;

import com.example.stegovaultmp.utils.ThemeManager;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.stegovaultmp.utils.AuditLogger;
import com.example.stegovaultmp.R;
import com.example.stegovaultmp.ai.StegoHelper;
import com.example.stegovaultmp.ai.TFLiteManager;
import com.example.stegovaultmp.ai.TextureSynthesizer;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.database.FileItem;
import com.example.stegovaultmp.database.VaultDatabase;
import com.example.stegovaultmp.utils.SettingsManager;
import com.example.stegovaultmp.utils.ZipUtils;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.stegovaultmp.utils.ImageAnalyzer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class VaultActivity extends BaseSecureActivity implements FileAdapter.OnFileClickListener {

    private static final String TAG = "VaultActivity";
    public static final String EXTRA_SESSION_KEY_BASE64 = "extra_session_key_base64";
        private static final String[] MANUAL_TAGS = {
            "College", "Personal", "Finance", "Work", "Starred", "Recent", "Draft", "Locked"
        };
    
    private RecyclerView rvFiles;
    private FileAdapter adapter;
    private VaultDatabase database;
    private TextView tvVaultTitle;
    private TextView tvEmptyState;
    private TextView chipAll;
    private TextView chipImages;
    private TextView chipDocs;
    private TextView chipAudio;
    private BottomNavigationView bottomMainNav;
    private BottomNavigationView bottomSelectionNav;
    private FloatingActionButton fabAdd;
    private FloatingActionButton fabCamera;
    private TextView tvCoverAnalysisStatus;
    private Uri cameraImageUri;
    private File stealthPhotoFile;
    private ActivityResultLauncher<Intent> filePickerLauncher;
    private ActivityResultLauncher<Intent> coverPhotoLauncher;
    private ActivityResultLauncher<Intent> recoverKeyLauncher;
    private ActivityResultLauncher<Intent> cameraLauncher;
    private ActivityResultLauncher<Intent> extractZipLauncher;
    private Uri pendingCoverPhotoUri = null; // set before filePickerLauncher launches
    private boolean usePhotoCover = false;
    private CryptoManager cryptoManager;
    private TextureSynthesizer textureSynthesizer;

    // Selection mode for share/delete
    private boolean selectionMode = false;
    private Set<FileItem> selectedFiles = new HashSet<>();
    private List<FileItem> cachedRealFiles = new ArrayList<>();
    private String searchQuery = "";
    private String activeTypeFilter = "all";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_vault);
        AuditLogger.log(this, "Vault opened");
        Log.d(TAG, "========================================");
        Log.d(TAG, "🔐 VAULT ACTIVITY STARTED");
        Log.d(TAG, "========================================");
        Log.d(TAG, "📂 App internal storage: " + getFilesDir().getAbsolutePath());
        Log.d(TAG, "📂 Cache directory: " + getCacheDir().getAbsolutePath());
        Log.d(TAG, "📂 Database path: " + getDatabasePath("vault_database").getAbsolutePath());
        Log.d(TAG, "========================================");

        try {
            CryptoManager.initializeContext(this);
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Crypto init failed", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        
        // Try to load AI model (optional feature)
        try {
            TFLiteManager tfLiteManager = new TFLiteManager(this);
            textureSynthesizer = new TextureSynthesizer(tfLiteManager);
            if (tfLiteManager.isAvailable()) {
                Log.d(TAG, "🎨 Chameleon AI: ACTIVE");
                runOnUiThread(() -> Toast.makeText(this, "🎨 Chameleon AI: ACTIVE", Toast.LENGTH_SHORT).show());
            } else {
                Log.d(TAG, "💾 Standard encryption mode");
            }
        } catch (Exception e) {
            Log.e(TAG, "⚠️ AI model not available: " + e.getMessage());
            textureSynthesizer = new TextureSynthesizer(null);
        }

        filePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    handleSelectedFile(uri);
                } else {
                    pendingCoverPhotoUri = null;
                    usePhotoCover = false;
                }
            }
        );

        extractZipLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    handleExtractZipFile(uri);
                }
            }
        );

        // Launcher for picking cover photo from gallery
        coverPhotoLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    pendingCoverPhotoUri = result.getData().getData();
                    Log.d(TAG, "🖼️ Cover photo selected: " + pendingCoverPhotoUri);
                    analyzeCoverPhotoSecurity(pendingCoverPhotoUri);
                    // Secret file picker will be launched after analysis in updateCoverAnalysisLabel
                } else {
                    pendingCoverPhotoUri = null;
                    usePhotoCover = false;
                    runOnUiThread(() -> {
                        if (tvCoverAnalysisStatus != null) {
                            tvCoverAnalysisStatus.setVisibility(View.GONE);
                        }
                    });
                }
            }
        );

        recoverKeyLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    try {
                        cryptoManager = new CryptoManager();
                        Toast.makeText(this, "Recovered key applied", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(this, "Failed to apply recovered key", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        );
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {

                    if (result.getResultCode() == Activity.RESULT_OK) {

                        if (stealthPhotoFile != null && stealthPhotoFile.exists()) {

                            encryptStealthPhoto(stealthPhotoFile);

                        }

                    }
                });

        initViews();
        setupRecyclerView();
        setupDatabase();
        loadRealFiles();
        
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (selectionMode) {
                    clearSelection();
                } else {
                    finishAndRemoveTask();
                }
            }
        });
    }

    private void initViews() {
        Log.d(TAG, "🎨 Initializing vault UI...");

        Toolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle("NeuroVault");
            }
        }

        tvVaultTitle = findViewById(R.id.tvVaultTitle);
        tvEmptyState = findViewById(R.id.tvEmptyState);
        chipAll = findViewById(R.id.chipAll);
        chipImages = findViewById(R.id.chipImages);
        chipDocs = findViewById(R.id.chipDocs);
        chipAudio = findViewById(R.id.chipAudio);
        rvFiles = findViewById(R.id.rvFiles);
        fabAdd = findViewById(R.id.fabAdd);
        fabCamera = findViewById(R.id.fabCamera);
        tvCoverAnalysisStatus = findViewById(R.id.tvCoverAnalysisStatus);
        bottomMainNav = findViewById(R.id.bottomMainNav);
        bottomSelectionNav = findViewById(R.id.bottomSelectionNav);
        
        // Update title based on AI availability
        if (textureSynthesizer != null) {
            tvVaultTitle.setText("Secure Vault");
        } else {
            tvVaultTitle.setText("Secure Vault");
        }
        
        fabAdd.setOnClickListener(v -> {
            Log.d(TAG, "➕ FAB button clicked - opening file picker");
            openFilePicker();
        });

        android.view.View btnExtractZip = findViewById(R.id.btnExtractZip);
        if (btnExtractZip != null) {
            btnExtractZip.setOnClickListener(v -> openExtractZipPicker());
        }

        if (chipAll != null) {
            chipAll.setOnClickListener(v -> {
                activeTypeFilter = "all";
                updateTypeChipUi();
                applySearchFilter();
            });
        }
        if (chipImages != null) {
            chipImages.setOnClickListener(v -> {
                activeTypeFilter = "image";
                updateTypeChipUi();
                applySearchFilter();
            });
        }
        if (chipDocs != null) {
            chipDocs.setOnClickListener(v -> {
                activeTypeFilter = "document";
                updateTypeChipUi();
                applySearchFilter();
            });
        }
        if (chipAudio != null) {
            chipAudio.setOnClickListener(v -> {
                activeTypeFilter = "audio";
                updateTypeChipUi();
                applySearchFilter();
            });
        }

        if (fabCamera != null) {
            fabCamera.setOnClickListener(v -> openStealthCamera());
        } else {
            Log.d(TAG, "fabCamera not present in layout; stealth camera disabled");
        }

        if (bottomMainNav != null) {
            bottomMainNav.setSelectedItemId(R.id.nav_files);
            bottomMainNav.setOnItemSelectedListener(item -> {
                return handleMainNavAction(item.getItemId());
            });
            bottomMainNav.setOnItemReselectedListener(item -> {
                handleMainNavAction(item.getItemId());
            });
        }

        if (bottomSelectionNav != null) {
            bottomSelectionNav.setOnItemSelectedListener(item -> {
                int id = item.getItemId();
                if (id == R.id.nav_sel_share) {
                    performShareSelected();
                    return true;
                }
                if (id == R.id.nav_sel_tag) {
                    performTagSelected();
                    return true;
                }
                if (id == R.id.nav_sel_rename) {
                    performRenameSelected();
                    return true;
                }
                if (id == R.id.nav_sel_delete) {
                    performDeleteSelected();
                    return true;
                }
                if (id == R.id.nav_sel_cancel) {
                    clearSelection();
                    return true;
                }
                return false;
            });
        }

        updateSelectionUi();
        updateTypeChipUi();
        Log.d(TAG, "✅ UI initialized successfully");
    }

    private void setupRecyclerView() {
        rvFiles.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(this, 2));
        adapter = new FileAdapter(null);
        adapter.setContext(this);
        adapter.setCryptoManager(cryptoManager);
        adapter.setOnFileClickListener(this);
        rvFiles.setAdapter(adapter);
    }

    private void setupDatabase() {
        database = VaultDatabase.getDatabase(this);
    }

    private void loadRealFiles() {
        new Thread(() -> {
            List<FileItem> realFiles = database.fileDao().getRealFiles();
            Log.d(TAG, "📋 Loaded " + realFiles.size() + " files from database");
            for (FileItem file : realFiles) {
                Log.d(TAG, "  - " + file.fileName + " (" + file.getDisplaySize() + ")");
            }
            runOnUiThread(() -> {
                cachedRealFiles = realFiles;
                updateAllChipCount();
                applySearchFilter();
                if (realFiles.isEmpty()) {
                    Toast.makeText(this, "No files in vault", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }
    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == 1001) {

            if (grantResults.length > 0
                    && grantResults[0]
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {

                openStealthCamera();

            } else {

                Toast.makeText(
                        this,
                        "Camera permission denied",
                        Toast.LENGTH_SHORT
                ).show();
            }
        }
    }
    private void openStealthCamera() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{android.Manifest.permission.CAMERA},
                    1001
            );

            return;
        }

        try {

            File stealthDir = new File(getCacheDir(), "stealth_cam");

            if (!stealthDir.exists()) {
                stealthDir.mkdirs();
            }

            stealthPhotoFile = new File(
                    stealthDir,
                    "stealth_" + System.currentTimeMillis() + ".jpg"
            );

            cameraImageUri = FileProvider.getUriForFile(
                    this,
                    "com.example.stegovaultmp.fileprovider",
                    stealthPhotoFile
            );

            Intent cameraIntent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);

            cameraIntent.putExtra(
                    android.provider.MediaStore.EXTRA_OUTPUT,
                    cameraImageUri
            );

            cameraIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            cameraIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            cameraLauncher.launch(cameraIntent);

        } catch (Exception e) {

            Toast.makeText(
                    this,
                    "Camera error: " + e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }
    private void encryptStealthPhoto(File photoFile) {

        new Thread(() -> {

            try {

                byte[] originalBytes;

                InputStream inputStream =
                        new java.io.FileInputStream(photoFile);

                originalBytes = readAllBytes(inputStream);

                inputStream.close();

                CryptoManager.EncryptedData encrypted =
                        cryptoManager.encryptBytes(originalBytes);

                Bitmap coverImage;

                if (textureSynthesizer != null) {

                    coverImage =
                            textureSynthesizer.synthesize(
                                    encrypted.cipherText
                            );

                } else {

                    coverImage =
                            createCryptoNoiseBitmap(
                                    256,
                                    256,
                                    encrypted.cipherText
                            );
                }

                Bitmap stegoImage =
                        StegoHelper.embed(
                                encrypted.cipherText,
                                coverImage
                        );

                File vaultDir =
                        new File(getFilesDir(), "vault");

                if (!vaultDir.exists()) {
                    vaultDir.mkdirs();
                }

                String vaultName =
                        "stealth_"
                                + System.currentTimeMillis()
                                + "_stego.png";

                File encryptedFile =
                        new File(vaultDir, vaultName);

                FileOutputStream fos =
                        new FileOutputStream(encryptedFile);

                stegoImage.compress(
                        Bitmap.CompressFormat.PNG,
                        100,
                        fos
                );

                fos.close();

                String ivBase64 =
                        Base64.encodeToString(
                                encrypted.iv,
                                Base64.NO_WRAP
                        );

                FileItem item = new FileItem(
                        "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date()) + ".jpg",
                        encryptedFile.getAbsolutePath(),
                        ivBase64,
                        photoFile.length(),
                        false,
                        "image",
                        "Hidden"
                );

                database.fileDao().insertFile(item);

                // DELETE ORIGINAL PHOTO IMMEDIATELY
                photoFile.delete();

                runOnUiThread(() -> {

                    loadRealFiles();

                    Toast.makeText(
                            this,
                            "📷 Stealth photo encrypted",
                            Toast.LENGTH_LONG
                    ).show();
                });

            } catch (Exception e) {

                runOnUiThread(() -> {

                    Toast.makeText(
                            this,
                            "Encrypt failed: " + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
            }

        }).start();
    }

    private void applySearchFilter() {
        if (adapter == null) {
            return;
        }
        List<FileItem> typeFiltered = new ArrayList<>();
        if (cachedRealFiles != null) {
            for (FileItem file : cachedRealFiles) {
                if (matchesTypeFilter(file)) {
                    typeFiltered.add(file);
                }
            }
        }

        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            adapter.updateFiles(typeFiltered);
            updateEmptyState(typeFiltered, false);
            return;
        }

        List<FileItem> exactMatches = new ArrayList<>();
        List<FileItem> partialMatches = new ArrayList<>();
        if (typeFiltered != null) {
            for (FileItem file : typeFiltered) {
                String name = file.fileName == null ? "" : file.fileName.toLowerCase(Locale.ROOT).trim();
                String baseName = normalizeSearchName(name);
                if (name.equals(q) || baseName.equals(q)) {
                    exactMatches.add(file);
                } else if (name.contains(q) || baseName.contains(q)) {
                    partialMatches.add(file);
                } else if (matchesTag(file, q)) {
                    partialMatches.add(file);
                }
            }
        }

        List<FileItem> results = exactMatches.isEmpty() ? partialMatches : exactMatches;
        adapter.updateFiles(results);
        updateEmptyState(results, true);
    }

    private void updateAllChipCount() {
        if (chipAll != null) {
            int count = cachedRealFiles == null ? 0 : cachedRealFiles.size();
            chipAll.setText("All (" + count + ")");
        }
    }

    private boolean matchesTypeFilter(FileItem file) {
        if (file == null || activeTypeFilter == null || "all".equals(activeTypeFilter)) {
            return true;
        }
        String type = file.fileType == null ? "" : file.fileType.toLowerCase(Locale.ROOT);
        if ("image".equals(activeTypeFilter)) {
            return type.startsWith("image");
        }
        if ("document".equals(activeTypeFilter)) {
            return type.startsWith("document");
        }
        if ("audio".equals(activeTypeFilter)) {
            return type.startsWith("audio");
        }
        return true;
    }

    private void updateTypeChipUi() {
        setChipActive(chipAll, "all".equals(activeTypeFilter));
        setChipActive(chipImages, "image".equals(activeTypeFilter));
        setChipActive(chipDocs, "document".equals(activeTypeFilter));
        setChipActive(chipAudio, "audio".equals(activeTypeFilter));
    }

    private void setChipActive(TextView chip, boolean active) {
        if (chip == null) {
            return;
        }
        chip.setBackgroundResource(active ? R.drawable.bg_chip_active : R.drawable.bg_chip);
        
        // Change text color based on active state
        if (active) {
            chip.setTextColor(getResources().getColor(R.color.vault_bg_start, null));
            chip.setAlpha(1.0f);
            chip.setScaleX(1.05f);
            chip.setScaleY(1.05f);
            chip.setElevation(8f);
        } else {
            chip.setTextColor(getResources().getColor(R.color.vault_text_primary, null));
            chip.setAlpha(0.7f);
            chip.setScaleX(1.0f);
            chip.setScaleY(1.0f);
            chip.setElevation(2f);
        }
    }

    private void updateEmptyState(List<FileItem> files, boolean isSearchActive) {
        if (tvEmptyState == null) {
            return;
        }
        if (isSearchActive && (files == null || files.isEmpty())) {
            tvEmptyState.setText("Files not found");
            tvEmptyState.setVisibility(View.VISIBLE);
        } else {
            tvEmptyState.setVisibility(View.GONE);
        }
    }

    private String normalizeSearchName(String name) {
        if (name == null) {
            return "";
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        if (normalized.endsWith("_stego.png")) {
            normalized = normalized.substring(0, normalized.length() - "_stego.png".length());
        }
        int dot = normalized.lastIndexOf('.');
        if (dot > 0) {
            normalized = normalized.substring(0, dot);
        }
        return normalized;
    }

    private boolean matchesTag(FileItem file, String q) {
        if (file == null || q == null || q.isEmpty()) {
            return false;
        }
        List<String> tags = file.getStatusTags();
        if (tags.isEmpty()) {
            return false;
        }
        String query = q.trim().toLowerCase(Locale.ROOT);
        for (String tag : tags) {
            if (tag == null) {
                continue;
            }
            String t = tag.trim().toLowerCase(Locale.ROOT);
            if (t.equals(query)) {
                return true;
            }
            if (query.length() >= 3 && t.startsWith(query)) {
                return true;
            }
        }
        return false;
    }

    private void openFilePicker() {
        Log.d(TAG, "📁 Showing cover type chooser...");
        if (tvCoverAnalysisStatus != null) {
            tvCoverAnalysisStatus.setVisibility(View.GONE);
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Choose cover image type")
            .setItems(new CharSequence[]{"📷 Use a photo from gallery (natural look)", "🎨 Use AI / noise texture"}, (dialog, which) -> {
                if (which == 0) {
                    usePhotoCover = true;
                    // Pick a cover photo first, then secret file
                    Intent photoIntent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    photoIntent.addCategory(Intent.CATEGORY_OPENABLE);
                    photoIntent.setType("image/*");
                    coverPhotoLauncher.launch(photoIntent);
                } else {
                    usePhotoCover = false;
                    pendingCoverPhotoUri = null;
                    launchSecretFilePicker();
                }
            })
            .show();
    }

    private void launchSecretFilePicker() {
        Log.d(TAG, "📁 Opening secret file picker...");
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        filePickerLauncher.launch(intent);
    }

    private void analyzeCoverPhotoSecurity(Uri uri) {
        new Thread(() -> {
            try {
                InputStream photoStream = getContentResolver().openInputStream(uri);
                Bitmap bitmap = BitmapFactory.decodeStream(photoStream);
                if (photoStream != null) {
                    photoStream.close();
                }
                if (bitmap == null) {
                    throw new IllegalStateException("Unable to decode cover bitmap");
                }

                ImageAnalyzer.SecurityAnalysis analysis = ImageAnalyzer.analyzeImageSecurity(bitmap);
                bitmap.recycle();

                runOnUiThread(() -> updateCoverAnalysisLabel(analysis));
            } catch (Exception e) {
                Log.e(TAG, "Cover analysis failed", e);
                runOnUiThread(() -> {
                    if (tvCoverAnalysisStatus != null) {
                        tvCoverAnalysisStatus.setText("⚠️ Cover analysis failed");
                        tvCoverAnalysisStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark));
                        tvCoverAnalysisStatus.setVisibility(View.VISIBLE);
                    }
                });
            }
        }).start();
    }

    private void updateCoverAnalysisLabel(ImageAnalyzer.SecurityAnalysis analysis) {
        if (tvCoverAnalysisStatus == null || analysis == null) {
            return;
        }
        
        int percentage = analysis.getSecurityPercentage();
        String statusText = "Security: " + percentage + "% - " + analysis.securityLevel;
        tvCoverAnalysisStatus.setText(statusText);
        
        if (analysis.securityLevel.contains("Low") || percentage < 50) {
            tvCoverAnalysisStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark));
            // Prompt user to select another cover image
            new AlertDialog.Builder(this)
                .setTitle("Low Security Cover")
                .setMessage("This cover image has low security (" + percentage + "%). Hidden data may be detectable. Select a different cover image?")
                .setPositiveButton("Select Another", (dialog, which) -> {
                    // Relaunch cover photo picker
                    hideCoverAnalysisStatus();
                    Intent photoIntent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    photoIntent.addCategory(Intent.CATEGORY_OPENABLE);
                    photoIntent.setType("image/*");
                    coverPhotoLauncher.launch(photoIntent);
                })
                .setNegativeButton("Continue Anyway", (dialog, which) -> {
                    // Continue with current cover
                    launchSecretFilePicker();
                })
                .setCancelable(false)
                .show();
        } else {
            // Medium or High security - proceed
            if (analysis.securityLevel.contains("High")) {
                tvCoverAnalysisStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_dark));
            } else {
                tvCoverAnalysisStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_dark));
            }
            tvCoverAnalysisStatus.setVisibility(View.VISIBLE);
            launchSecretFilePicker();
        }
    }

    private void hideCoverAnalysisStatus() {
        if (tvCoverAnalysisStatus != null) {
            tvCoverAnalysisStatus.setVisibility(View.GONE);
        }
    }

    private void handleSelectedFile(Uri uri) {
        Log.d(TAG, "📥 File selected from picker: " + uri.toString());
        new Thread(() -> {
            try {
                // Step 1: Get file metadata
                Cursor cursor = getContentResolver().query(uri, null, null, null, null);
                if (cursor == null || !cursor.moveToFirst()) return;
                
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                
                String fileName = cursor.getString(nameIndex);
                long fileSize = cursor.getLong(sizeIndex);
                cursor.close();
                
                // Step 2: Read original file bytes
                InputStream inputStream = getContentResolver().openInputStream(uri);
                byte[] originalBytes = readAllBytes(inputStream);
                inputStream.close();
                
                // Step 3: Encrypt the bytes
                CryptoManager.EncryptedData encrypted = cryptoManager.encryptBytes(originalBytes);
                Log.d(TAG, "🔐 File encrypted: " + encrypted.cipherText.length + " bytes");
                
                // Step 4: Generate cover carrier bitmap
                Bitmap coverImage = null;

                if (usePhotoCover && pendingCoverPhotoUri != null) {
                    // Use the gallery photo as the carrier
                    try {
                        InputStream photoStream = getContentResolver().openInputStream(pendingCoverPhotoUri);
                        coverImage = BitmapFactory.decodeStream(photoStream);
                        photoStream.close();
                        // Scale to reasonable size for embedding
                        if (coverImage != null) {
                            coverImage = Bitmap.createScaledBitmap(coverImage, 512, 512, true);
                            Log.d(TAG, "🖼️ Using gallery photo as carrier: 512x512");
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "⚠️ Failed to load cover photo: " + e.getMessage());
                    }
                    pendingCoverPhotoUri = null;
                    usePhotoCover = false;
                }

                if (coverImage == null && textureSynthesizer != null) {
                    Log.d(TAG, "🎨 Generating AI cover image with Chameleon Engine...");
                    runOnUiThread(() -> Toast.makeText(this, "🎨 Synthesizing neural texture...", Toast.LENGTH_SHORT).show());
                    try {
                        coverImage = textureSynthesizer.synthesize(encrypted.cipherText);
                        if (coverImage != null) {
                            Log.d(TAG, "✅ AI cover generated: " + coverImage.getWidth() + "x" + coverImage.getHeight());
                            runOnUiThread(() -> Toast.makeText(this, "✨ AI texture created!", Toast.LENGTH_SHORT).show());
                        } else {
                            Log.w(TAG, "⚠️ AI returned null — using colorful noise");
                        }
                    } catch (Exception aiEx) {
                        Log.e(TAG, "⚠️ AI inference failed — using colorful noise", aiEx);
                    }
                }

                // Always fall back to vivid crypto-noise if AI didn't produce output
                if (coverImage == null) {
                    coverImage = createCryptoNoiseBitmap(256, 256, encrypted.cipherText);
                    Log.d(TAG, "🎨 Using crypto-noise carrier");
                }
                
                // Step 5: Embed encrypted bytes into cover image using LSB steganography
                File vaultDir = new File(getFilesDir(), "vault");
                if (!vaultDir.exists()) vaultDir.mkdirs();

                Log.d(TAG, "📂 Vault directory: " + vaultDir.getAbsolutePath());

                long timestamp = System.currentTimeMillis();

                // Embed ciphertext into cover image — the stego PNG IS the vault file
                Log.d(TAG, "🔏 Embedding " + encrypted.cipherText.length + " bytes into cover image...");
                Bitmap stegoImage = StegoHelper.embed(encrypted.cipherText, coverImage);
                Log.d(TAG, "✅ Stego image size: " + stegoImage.getWidth() + "x" + stegoImage.getHeight());

                String stegoFileName = timestamp + "_" + fileName + "_stego.png";
                File savedFile = new File(vaultDir, stegoFileName);
                FileOutputStream stegoFos = new FileOutputStream(savedFile);
                stegoImage.compress(Bitmap.CompressFormat.PNG, 100, stegoFos);
                stegoFos.close();
                Log.d(TAG, "✅ Stego image saved: " + savedFile.getAbsolutePath()
                        + " (" + savedFile.length() + " bytes)");
                
                // Step 6: Save metadata + IV to database (filePath points to stego PNG)
                String ivBase64 = Base64.encodeToString(encrypted.iv, Base64.NO_WRAP);
                
                FileItem newFile = new FileItem(
                    fileName,
                    savedFile.getAbsolutePath(),
                    ivBase64,  // 🔑 Store IV for decryption
                    fileSize,
                    false,
                    detectFileType(fileName),
                    "Hidden"
                );
                
                database.fileDao().insertFile(newFile);
                AuditLogger.log(this, "Encrypted file stored: " + fileName);
                
                Log.d(TAG, "💾 Database entry created for: " + fileName);
                Log.d(TAG, "🔑 IV stored in database: " + ivBase64.substring(0, 10) + "...");
                
                // Make final for lambda
                final boolean hasAICover = (coverImage != null);
                
                runOnUiThread(() -> {
                    hideCoverAnalysisStatus();
                    loadRealFiles();
                    String message = hasAICover 
                        ? "✓ Encrypted with AI cover: " + fileName 
                        : "✓ Encrypted & stored: " + fileName;
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                });
                
            } catch (Exception e) {
                Log.e(TAG, "❌ File processing failed", e);
                runOnUiThread(() ->
                    Toast.makeText(VaultActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.vault_toolbar_menu, menu);

        MenuItem searchItem = menu.findItem(R.id.menu_search);
        if (searchItem != null) {
            SearchView searchView = (SearchView) searchItem.getActionView();
            if (searchView != null) {
                styleSearchView(searchView);
                searchView.setQueryHint("Search files, tags…");
                searchView.setMaxWidth(Integer.MAX_VALUE);
                // Pre-fill query if one is active
                if (searchQuery != null && !searchQuery.isEmpty()) {
                    searchItem.expandActionView();
                    searchView.setQuery(searchQuery, false);
                    searchView.clearFocus();
                }
                searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        searchQuery = query == null ? "" : query.trim();
                        clearSelection();
                        applySearchFilter();
                        searchView.clearFocus();
                        return true;
                    }
                    @Override
                    public boolean onQueryTextChange(String newText) {
                        searchQuery = newText == null ? "" : newText.trim();
                        clearSelection();
                        applySearchFilter();
                        return true;
                    }
                });
                searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
                    @Override
                    public boolean onMenuItemActionExpand(MenuItem item) {
                        return true;
                    }
                    @Override
                    public boolean onMenuItemActionCollapse(MenuItem item) {
                        searchQuery = "";
                        clearSelection();
                        applySearchFilter();
                        return true;
                    }
                });
            }
        }
        return true;
    }

    private void styleSearchView(SearchView searchView) {
        // Text color
        EditText searchEditText = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
        if (searchEditText != null) {
            searchEditText.setTextColor(0xFFEDEBFF);       // vault_text_primary
            searchEditText.setHintTextColor(0xFF9A97B8);   // vault_text_muted
            searchEditText.setBackgroundColor(Color.TRANSPARENT);
        }
        // Close/X icon tint
        ImageView closeButton = searchView.findViewById(androidx.appcompat.R.id.search_close_btn);
        if (closeButton != null) {
            closeButton.setColorFilter(0xFF9A97B8);
        }
        // Search magnifier icon inside the field
        ImageView searchMagIcon = searchView.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (searchMagIcon != null) {
            searchMagIcon.setColorFilter(0xFF00E5FF); // vault_accent
        }
    }
    private void showThemeDialog() {

        String[] options = {
                "Light",
                "Dark",
                "System Default"
        };

        new AlertDialog.Builder(this)
                .setTitle("Choose Theme")
                .setItems(options, (dialog, which) -> {

                    switch (which) {

                        case 0:

                            ThemeManager.saveTheme(
                                    this,
                                    ThemeManager.LIGHT
                            );

                            break;

                        case 1:

                            ThemeManager.saveTheme(
                                    this,
                                    ThemeManager.DARK
                            );

                            break;

                        case 2:

                            ThemeManager.saveTheme(
                                    this,
                                    ThemeManager.SYSTEM
                            );

                            break;
                    }

                    recreate();
                })
                .show();
    }

    private void showScreenshotProtectionDialog() {
        boolean currentlyAllow = SettingsManager.isAllowScreenshotsInDebug(this);
        String[] options = {
                "ON (block screenshots)",
                "OFF (allow screenshots - debug only)"
        };
        int checked = currentlyAllow ? 1 : 0;
        new AlertDialog.Builder(this)
                .setTitle("Screenshot Protection")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    boolean allowScreenshots = (which == 1);
                    SettingsManager.setAllowScreenshotsInDebug(this, allowScreenshots);
                    applyScreenshotProtection();
                    Toast.makeText(
                            this,
                            allowScreenshots
                                    ? "Screenshots allowed (debug only)"
                                    : "Screenshot protection enabled",
                            Toast.LENGTH_SHORT
                    ).show();
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        return super.onOptionsItemSelected(item);
    }

    private void toggleSelection(FileItem file) {
        if (selectedFiles.contains(file)) {
            selectedFiles.remove(file);
        } else {
            selectedFiles.add(file);
        }
        if (selectedFiles.isEmpty()) selectionMode = false;
        adapter.setSelectionMode(selectionMode, selectedFiles);
        updateSelectionUi();
    }

    private void clearSelection() {
        selectionMode = false;
        selectedFiles.clear();
        adapter.clearSelection();
        updateSelectionUi();
    }

    private void updateSelectionUi() {
        if (bottomMainNav != null) {
            bottomMainNav.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
        }
        if (bottomSelectionNav != null) {
            bottomSelectionNav.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
            if (selectionMode) {
                updateSelectionActions();
            }
        }
    }

    private void updateSelectionActions() {
        if (bottomSelectionNav == null) {
            return;
        }
        int count = selectedFiles.size();
        Menu menu = bottomSelectionNav.getMenu();
        if (menu == null) {
            return;
        }
        MenuItem tagItem    = menu.findItem(R.id.nav_sel_tag);
        MenuItem renameItem = menu.findItem(R.id.nav_sel_rename);
        MenuItem shareItem  = menu.findItem(R.id.nav_sel_share);
        MenuItem deleteItem = menu.findItem(R.id.nav_sel_delete);
        MenuItem cancelItem = menu.findItem(R.id.nav_sel_cancel);

        boolean single = count == 1;
        if (tagItem    != null) tagItem.setVisible(single);
        if (renameItem != null) renameItem.setVisible(single);
        if (shareItem  != null) shareItem.setVisible(count >= 1);
        if (deleteItem != null) deleteItem.setVisible(count >= 1);
        if (cancelItem != null) cancelItem.setVisible(true);

        // ── Button swap: relabel Share → Reconstruct for sharded selections ───────
        if (shareItem != null && single) {
            FileItem only = selectedFiles.iterator().next();
            if (only.isSharded) {
                shareItem.setTitle("Reconstruct");
                shareItem.setIcon(R.drawable.ic_nav_shards); // reuse shards icon
            } else {
                shareItem.setTitle("Share");
                shareItem.setIcon(R.drawable.ic_nav_trust);  // original share icon
            }
        } else if (shareItem != null) {
            // Multiple selection: always show generic Share label
            shareItem.setTitle("Share");
            shareItem.setIcon(R.drawable.ic_nav_trust);
        }
    }

    private void showFiles() {
        clearSelection();
        searchQuery = "";
        loadRealFiles();
    }

    private void openTrustShare() {
        Intent i = new Intent(this, TrustShareActivity.class);
        i.putExtra(EXTRA_SESSION_KEY_BASE64, Base64.encodeToString(cryptoManager.getRawKey(), Base64.NO_WRAP));
        startActivity(i);
        if (bottomMainNav != null) {
            bottomMainNav.setSelectedItemId(R.id.nav_files);
        }
        AuditLogger.log(this, "Trust Share screen has been opened");
    }

    private void openSplitKeyFiles() {
        Intent i = new Intent(this, SplitKeyFilesActivity.class);
        i.putExtra(EXTRA_SESSION_KEY_BASE64, Base64.encodeToString(cryptoManager.getRawKey(), Base64.NO_WRAP));
        startActivity(i);
        if (bottomMainNav != null) {
            bottomMainNav.setSelectedItemId(R.id.nav_files);
        }
        AuditLogger.log(this,"Split Key Files has been opened");
    }

    private void openReceivedFiles() {
        startActivity(ReceivedFilesActivity.createIntent(this, ReceivedFilesActivity.INBOX_TRUST));
        AuditLogger.log(this,"Received Files has been opened");
    }

    private void openRecoverKey() {
        recoverKeyLauncher.launch(new Intent(this, RecoverKeyActivity.class));
        if (bottomMainNav != null) {
            bottomMainNav.setSelectedItemId(R.id.nav_files);
        }
        AuditLogger.log(this, "Recovery key applied");
    }

    private boolean handleMainNavAction(int id) {
        if (id == R.id.nav_files) {
            showFiles();
            return true;
        }
        if (id == R.id.nav_trust_share) {
            openTrustShare();
            return true;
        }
        if (id == R.id.nav_share_shards) {
            Intent shardsIntent = new Intent(this, ShareShardsActivity.class);
            shardsIntent.putExtra(EXTRA_SESSION_KEY_BASE64,
                    Base64.encodeToString(cryptoManager.getRawKey(), Base64.NO_WRAP));
            startActivity(shardsIntent);
            return true;
        }
        if (id == R.id.nav_secrets) {
            startActivity(new Intent(this, SecretsActivity.class));
            return true;
        }
        if (id == R.id.nav_more) {
            startActivity(new Intent(this, MoreActivity.class));
            return true;
        }
        return false;
    }



    private void performShareSelected() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Long-press a file to select it first", Toast.LENGTH_SHORT).show();
            return;
        }
        for (FileItem f : selectedFiles) {
            onShareClick(f);
        }
        clearSelection();
        AuditLogger.log(this,"Share selection has been performed");
    }

    private void performDeleteSelected() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Long-press a file to select it first", Toast.LENGTH_SHORT).show();
            return;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Delete " + selectedFiles.size() + " file(s)?")
            .setPositiveButton("Delete", (d, w) -> new Thread(() -> {
                for (FileItem f : selectedFiles) {
                    new File(f.filePath).delete();
                    database.fileDao().deleteFile(f);
                    AuditLogger.log(this, "Deleted file: " + f.fileName);
                }
                runOnUiThread(() -> {
                    loadRealFiles();
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
                });
                clearSelection();
            }).start())
            .setNegativeButton("Cancel", null)
            .show();
        AuditLogger.log(this,"Deleted a file");
    }

    private void performTagSelected() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Long-press a file to select it first", Toast.LENGTH_SHORT).show();
            return;
        }

        if (selectedFiles.size() == 1) {
            FileItem target = selectedFiles.iterator().next();
            showViewTagsDialog(target);
            return;
        }

        showEditTagsDialog(new ArrayList<>(selectedFiles));
    }

    private void showEditTagsDialog(List<FileItem> files) {
        if (files == null || files.isEmpty()) {
            return;
        }

        final boolean[] checked = new boolean[MANUAL_TAGS.length];
        for (int i = 0; i < MANUAL_TAGS.length; i++) {
            boolean allHaveTag = true;
            for (FileItem file : files) {
                if (!file.hasStatusTag(MANUAL_TAGS[i])) {
                    allHaveTag = false;
                    break;
                }
            }
            checked[i] = allHaveTag;
        }

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Manage tags")
                .setMultiChoiceItems(MANUAL_TAGS, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Save", (dialog, which) -> new Thread(() -> {
                    int appliedCount = 0;
                    for (FileItem file : files) {
                        for (int i = 0; i < MANUAL_TAGS.length; i++) {
                            if (checked[i]) {
                                file.addStatusTag(MANUAL_TAGS[i]);
                            } else {
                                file.removeStatusTag(MANUAL_TAGS[i]);
                            }
                        }
                        database.fileDao().updateFile(file);
                        appliedCount++;
                    }
                    final int finalAppliedCount = appliedCount;
                    runOnUiThread(() -> {
                        loadRealFiles();
                        Toast.makeText(this, "Tags saved for " + finalAppliedCount + " file(s)", Toast.LENGTH_SHORT).show();
                        clearSelection();
                    });
                }).start())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showViewTagsDialog(FileItem file) {
        if (file == null) {
            return;
        }
        List<String> tags = getVisibleTags(file);
        String message = tags.isEmpty() ? "No tags" : joinTags(tags);

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Tags for " + (file.fileName == null ? "file" : file.fileName))
                .setMessage(message)
                .setPositiveButton("OK", null)
                .setNegativeButton("Edit Tags", (dialog, which) -> showEditTagsDialog(java.util.Collections.singletonList(file)))
                .show();
    }

    private List<String> getVisibleTags(FileItem file) {
        List<String> tags = new ArrayList<>(file.getStatusTags());
        boolean isStego = file.filePath != null && file.filePath.endsWith("_stego.png");
        if (tags.isEmpty() && isStego) {
            tags.add("Hidden");
        }
        return tags;
    }

    private String joinTags(List<String> tags) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) {
                builder.append(" • ");
            }
            builder.append(tags.get(i));
        }
        return builder.toString();
    }

    private void performRenameSelected() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Long-press a file to select it first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (selectedFiles.size() != 1) {
            Toast.makeText(this, "Select exactly one file to rename", Toast.LENGTH_SHORT).show();
            return;
        }

        FileItem target = selectedFiles.iterator().next();
        EditText input = new EditText(this);
        input.setText(target.fileName);
        input.setSelection(input.getText().length());

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Rename file")
                .setView(input)
                .setPositiveButton("Save", (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty()) {
                        Toast.makeText(this, "Name cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (newName.equals(target.fileName)) {
                        clearSelection();
                        return;
                    }
                    new Thread(() -> {
                        target.fileName = newName;
                        database.fileDao().updateFile(target);
                        runOnUiThread(() -> {
                            loadRealFiles();
                            Toast.makeText(this, "Renamed", Toast.LENGTH_SHORT).show();
                            clearSelection();
                        });
                    }).start();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    public void onShareClick(FileItem file) {
        try {
            File encryptedFile = new File(file.filePath);
            if (!encryptedFile.exists()) {
                Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show();
                return;
            }

            byte[] ivBytes = file.iv == null ? new byte[0] : Base64.decode(file.iv, Base64.NO_WRAP);
            byte[] rawKey = cryptoManager.getRawKey();

            File zipFile = ZipUtils.createShareBundle(
                this,
                encryptedFile,
                file.fileName,
                ivBytes,
                rawKey,
                    "vault_share"
            );

            Uri uri = FileProvider.getUriForFile(
                    this, "com.example.stegovaultmp.fileprovider", zipFile);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/zip");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share encrypted file"));
            AuditLogger.log(this, "Shared file: " + file.fileName);
        } catch (Exception e) {
            Toast.makeText(this, "Sharing failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showShareSelectionDialog(List<File> shareFiles) {
        if (shareFiles == null || shareFiles.isEmpty()) {
            return;
        }

        CharSequence[] items = new CharSequence[shareFiles.size() + 1];
        for (int i = 0; i < shareFiles.size(); i++) {
            items[i] = "Share " + shareFiles.get(i).getName();
        }
        items[shareFiles.size()] = "Done";

        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Choose a share to send")
            .setMessage("Send each share to different people if needed. Any 2 shares can recover the key.")
            .setItems(items, (dialog, which) -> {
                if (which < shareFiles.size()) {
                    shareSingleTextFile(shareFiles.get(which));
                    // Re-open so user can send remaining shares to different recipients.
                    showShareSelectionDialog(shareFiles);
                }
            })
            .show();
    }

    private void shareSingleTextFile(File shareFile) {
        if (shareFile == null || !shareFile.exists()) {
            Toast.makeText(this, "Share file not found", Toast.LENGTH_SHORT).show();
            return;
        }

        Uri uri = FileProvider.getUriForFile(this, "com.example.stegovaultmp.fileprovider", shareFile);
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(shareIntent, "Share " + shareFile.getName()));
        AuditLogger.log(this,"File has been shared");
    }

    @Override
    public void onFileClick(FileItem file) {
        AuditLogger.log(this, "Opened file: " + file.fileName);
        if (selectionMode) {
            toggleSelection(file);
            return;
        }

        // ── Shard guard: block opening if master key has been purged ───────────────
        if (file.isSharded) {
            Toast.makeText(this, FileAdapter.SHARD_MESSAGE, Toast.LENGTH_LONG).show();
            return;
        }

        Log.d(TAG, "🔓 Opening file: " + file.fileName);

        new Thread(() -> {
            try {
                // Step 1: Read encrypted file
                File encryptedFile = new File(file.filePath);
                Log.d(TAG, "📂 Reading encrypted file: " + encryptedFile.getAbsolutePath());
                
                if (!encryptedFile.exists()) {
                    Log.e(TAG, "❌ File not found: " + file.filePath);
                    runOnUiThread(() -> Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show());
                    return;
                }
                
                byte[] encryptedBytes;

                if (file.filePath.endsWith("_stego.png")) {
                    // New stego mode: extract ciphertext from image pixels
                    Log.d(TAG, "🔏 Extracting hidden data from stego image...");
                    Bitmap stegoImage = BitmapFactory.decodeFile(file.filePath);
                    if (stegoImage == null) throw new Exception("Could not load stego image");
                    encryptedBytes = StegoHelper.extract(stegoImage);
                    Log.d(TAG, "📊 Extracted encrypted bytes: " + encryptedBytes.length);
                } else {
                    // Legacy .enc mode
                    InputStream inputStream = new java.io.FileInputStream(encryptedFile);
                    encryptedBytes = readAllBytes(inputStream);
                    inputStream.close();
                    Log.d(TAG, "📊 Encrypted size (legacy): " + encryptedBytes.length + " bytes");
                }

                // Step 2: Decrypt using stored IV
                byte[] ivBytes = Base64.decode(file.iv, Base64.NO_WRAP);
                Log.d(TAG, "🔑 Decrypting with IV...");
                byte[] decryptedBytes = cryptoManager.decryptBytes(encryptedBytes, ivBytes);
                Log.d(TAG, "✅ Decrypted size: " + decryptedBytes.length + " bytes");
                
                // Step 3: Save decrypted file temporarily
                File tempDir = new File(getCacheDir(), "temp_view");
                if (!tempDir.exists()) tempDir.mkdirs();
                
                String outputName = ensureOutputFileName(file.fileName, file.fileType);
                File tempFile = new File(tempDir, outputName);
                FileOutputStream fos = new FileOutputStream(tempFile);
                fos.write(decryptedBytes);
                fos.close();
                
                Log.d(TAG, "💾 Temp file created: " + tempFile.getAbsolutePath());
                
                // Step 4: Open with system viewer
                runOnUiThread(() -> {
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    Uri fileUri = androidx.core.content.FileProvider.getUriForFile(
                        this,
                        "com.example.stegovaultmp.fileprovider",
                        tempFile
                    );
                    intent.setDataAndType(fileUri, getMimeType(file.fileName));
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Log.d(TAG, "📱 Opening with system viewer");
                    startActivity(intent);
                });
                
            } catch (Exception e) {
                runOnUiThread(() -> 
                    Toast.makeText(this, "Decrypt error: " + e.getMessage(), Toast.LENGTH_SHORT).show()
                );
            }
        }).start();
    }

    @Override
    public void onFileLongClick(FileItem file) {
        if (!selectionMode) selectionMode = true;
        toggleSelection(file);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bottomMainNav != null) {
            bottomMainNav.setSelectedItemId(R.id.nav_files);
        }
        loadRealFiles();
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();
        AuditLogger.log(this, "Vault closed");
    }
    // ─── Legacy long-press dialog (kept for reference, unreachable via normal flow)
    @SuppressWarnings("unused")
    private void showFileOptionsDialog(FileItem file) {
        CharSequence[] options = {"View cover image", "Share cover image", "Delete"};
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(file.fileName)
            .setItems(options, (dialog, which) -> {
                if (which == 0) {
                    // View cover image full screen
                    android.app.AlertDialog.Builder imgDialog = new android.app.AlertDialog.Builder(this);
                    android.widget.ImageView iv = new android.widget.ImageView(this);
                    Bitmap bmp = BitmapFactory.decodeFile(file.filePath);
                    if (bmp != null) {
                        iv.setImageBitmap(bmp);
                        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                        iv.setPadding(16, 16, 16, 16);
                        imgDialog.setTitle("Cover image: " + file.fileName)
                            .setView(iv)
                            .setPositiveButton("Close", null)
                            .show();
                    } else {
                        Toast.makeText(this, "Cannot load cover image", Toast.LENGTH_SHORT).show();
                    }
                } else if (which == 1) {
                    // Share the stego/cover image
                    File shareFile = new File(file.filePath);
                    if (!shareFile.exists()) {
                        Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Uri shareUri = androidx.core.content.FileProvider.getUriForFile(
                        this, "com.example.stegovaultmp.fileprovider", shareFile);
                    Intent shareIntent = new Intent(Intent.ACTION_SEND);
                    shareIntent.setType("image/png");
                    shareIntent.putExtra(Intent.EXTRA_STREAM, shareUri);
                    shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(shareIntent, "Share cover image"));
                } else {
                    // Delete
                    new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Delete file?")
                        .setMessage("Permanently delete \"" + file.fileName + "\" from the vault?")
                        .setPositiveButton("Delete", (d2, w2) -> new Thread(() -> {
                            new File(file.filePath).delete();
                            database.fileDao().deleteFile(file);
                            Log.d(TAG, "🗑️ Deleted: " + file.fileName);
                            runOnUiThread(() -> {
                                loadRealFiles();
                                Toast.makeText(this, "Deleted: " + file.fileName, Toast.LENGTH_SHORT).show();
                            });
                        }).start())
                        .setNegativeButton("Cancel", null)
                        .show();
                }
            })
            .show();
    }

    // ─── Extract ZIP Bundle ────────────────────────────────────────────────────

    private void openExtractZipPicker() {
        // Use */* so Android opens the system file manager (not gallery).
        // On many devices, setting type to "application/zip" routes to the gallery picker.
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        extractZipLauncher.launch(intent);
    }

    /**
     * Processes a shared StegoVault ZIP bundle:
     *   1. Unzip stego image + metadata.json
     *   2. Parse IV and AES key from JSON
     *   3. Extract ciphertext from stego image (LSB)
     *   4. Decrypt using bundled key
     *   5. Open decrypted file with system viewer
     */
    private void handleExtractZipFile(Uri zipUri) {
        Toast.makeText(this, "📦 Extracting bundle…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                // ── Step 1: unzip into a temp dir ─────────────────────────────
                File extractDir = new File(getCacheDir(), "extract_" + System.currentTimeMillis());
                if (!extractDir.exists()) extractDir.mkdirs();

                InputStream zipStream = getContentResolver().openInputStream(zipUri);
                if (zipStream == null) throw new Exception("Cannot open ZIP file");

                java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(zipStream);
                java.util.zip.ZipEntry entry;
                File stegoFile = null;
                File metaFile  = null;

                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName();
                    File outFile = new File(extractDir, name);
                    FileOutputStream fos = new FileOutputStream(outFile);
                    byte[] buf = new byte[4096];
                    int len;
                    while ((len = zis.read(buf)) != -1) fos.write(buf, 0, len);
                    fos.close();
                    zis.closeEntry();

                    if (name.equals("metadata.json")) {
                        metaFile = outFile;
                    } else if (!name.startsWith("__MACOSX")) {
                        stegoFile = outFile; // the stego image
                    }
                }
                zis.close();

                if (stegoFile == null) throw new Exception("No stego image found in ZIP");
                if (metaFile  == null) throw new Exception("metadata.json missing from ZIP");

                // ── Step 2: parse metadata.json ──────────────────────────────
                byte[] metaBytes = readAllBytes(new java.io.FileInputStream(metaFile));
                String metaJson  = new String(metaBytes, java.nio.charset.StandardCharsets.UTF_8);
                org.json.JSONObject meta = new org.json.JSONObject(metaJson);

                String originalName = meta.optString("originalName", meta.optString("name", "extracted_file"));
                String ivBase64     = meta.optString("iv",  null);
                String keyBase64    = meta.optString("key", null);

                if (ivBase64 == null || ivBase64.isEmpty())
                    throw new Exception("IV missing in metadata.json");
                if (keyBase64 == null || keyBase64.isEmpty())
                    throw new Exception("AES key missing in metadata.json");

                byte[] ivBytes  = Base64.decode(ivBase64,  Base64.NO_WRAP);
                byte[] keyBytes = Base64.decode(keyBase64, Base64.NO_WRAP);

                // ── Step 3: extract ciphertext from stego image ──────────────
                Bitmap stegoBitmap = BitmapFactory.decodeFile(stegoFile.getAbsolutePath());
                if (stegoBitmap == null) throw new Exception("Cannot decode stego image");
                byte[] cipherBytes = StegoHelper.extract(stegoBitmap);
                stegoBitmap.recycle();

                // ── Step 4: decrypt with the bundled key ─────────────────────
                CryptoManager bundledCrypto = new CryptoManager(keyBytes);
                byte[] plainBytes = bundledCrypto.decryptBytes(cipherBytes, ivBytes);

                // ── Step 5: write to temp file and open viewer ────────────────
                File tempDir = new File(getCacheDir(), "temp_view");
                if (!tempDir.exists()) tempDir.mkdirs();

                String outputName = ensureOutputFileName(originalName, detectFileType(originalName));
                File outFile = new File(tempDir, outputName);
                FileOutputStream fos2 = new FileOutputStream(outFile);
                fos2.write(plainBytes);
                fos2.close();

                AuditLogger.log(this, "Extracted & decrypted shared file: " + originalName);

                // Capture effectively-final references for lambdas
                final byte[] finalPlainBytes = plainBytes;
                final String  finalName      = outputName;
                final String  finalOrigName  = originalName;
                final File    finalOutFile   = outFile;

                runOnUiThread(() -> {
                    Toast.makeText(this, "\u2705 Decrypted: " + finalOrigName, Toast.LENGTH_SHORT).show();

                    CharSequence[] options = {
                        "View file",
                        "Download to Phone",
                        "Save to Vault (encrypted)",
                        "Cancel"
                    };

                    // Pass null listener so setItems does NOT auto-dismiss on tap
                    androidx.appcompat.app.AlertDialog dialog =
                        new androidx.appcompat.app.AlertDialog.Builder(this)
                            .setTitle("What to do with \"" + finalOrigName + "\"?")
                            .setItems(options, null)
                            .setCancelable(true)
                            .show();

                    // Override ListView clicks — dismiss only on Cancel
                    dialog.getListView().setOnItemClickListener((parent, v, position, id) -> {
                        switch (position) {
                            case 0: // View — keep dialog open
                                try {
                                    Uri fileUri = androidx.core.content.FileProvider.getUriForFile(
                                        this, "com.example.stegovaultmp.fileprovider", finalOutFile);
                                    Intent view = new Intent(Intent.ACTION_VIEW);
                                    view.setDataAndType(fileUri, getMimeType(finalOrigName));
                                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                    startActivity(view);
                                } catch (Exception ex) {
                                    Toast.makeText(this, "No app can open this file type", Toast.LENGTH_SHORT).show();
                                }
                                break;

                            case 1: // Download — keep dialog open
                                saveExtractedToDownloads(finalPlainBytes, finalOrigName);
                                break;

                            case 2: // Save to Vault — keep dialog open
                                saveExtractedToVault(finalPlainBytes, finalOrigName);
                                break;

                            case 3: // Cancel — dismiss
                                dialog.dismiss();
                                break;
                        }
                    });
                });


            } catch (Exception e) {
                Log.e(TAG, "❌ Extract ZIP failed", e);
                runOnUiThread(() ->
                    Toast.makeText(this, "Extract failed: " + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    // ── Save extracted file to public Downloads folder ──────────────────────────
    private void saveExtractedToDownloads(byte[] plainBytes, String fileName) {
        new Thread(() -> {
            try {
                String safeName = ensureOutputFileName(fileName, detectFileType(fileName));
                String mimeType = getMimeType(safeName);

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    // API 29+: use MediaStore — no WRITE_EXTERNAL_STORAGE needed
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, safeName);
                    cv.put(android.provider.MediaStore.Downloads.MIME_TYPE, mimeType);
                    cv.put(android.provider.MediaStore.Downloads.IS_PENDING, 1);

                    Uri downloadUri = getContentResolver().insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);

                    if (downloadUri == null) throw new Exception("Could not create Downloads entry");

                    try (java.io.OutputStream os = getContentResolver().openOutputStream(downloadUri)) {
                        if (os == null) throw new Exception("Cannot open output stream");
                        os.write(plainBytes);
                    }

                    cv.clear();
                    cv.put(android.provider.MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(downloadUri, cv, null, null);

                } else {
                    // API < 29: write directly to Downloads folder
                    java.io.File downloadsDir =
                        android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS);
                    if (!downloadsDir.exists()) downloadsDir.mkdirs();
                    java.io.File dest = new java.io.File(downloadsDir, safeName);
                    try (FileOutputStream fos = new FileOutputStream(dest)) {
                        fos.write(plainBytes);
                    }
                }

                AuditLogger.log(this, "Downloaded extracted file: " + safeName);
                runOnUiThread(() ->
                    Toast.makeText(this,
                        "📥 Saved to Downloads: " + safeName, Toast.LENGTH_LONG).show()
                );

            } catch (Exception e) {
                Log.e(TAG, "❌ Download failed", e);
                runOnUiThread(() ->
                    Toast.makeText(this,
                        "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    // ── Re-encrypt extracted file and save it into the vault ────────────────────
    private void saveExtractedToVault(byte[] plainBytes, String originalName) {
        new Thread(() -> {
            try {
                String safeName = ensureOutputFileName(originalName, detectFileType(originalName));

                // Step 1: encrypt with the vault's own key
                CryptoManager.EncryptedData encrypted = cryptoManager.encryptBytes(plainBytes);

                // Step 2: create a cover bitmap and embed ciphertext via LSB steganography
                Bitmap coverImage = null;
                if (textureSynthesizer != null) {
                    try { coverImage = textureSynthesizer.synthesize(encrypted.cipherText); }
                    catch (Exception ignored) {}
                }
                if (coverImage == null) {
                    coverImage = createCryptoNoiseBitmap(256, 256, encrypted.cipherText);
                }
                Bitmap stegoImage = StegoHelper.embed(encrypted.cipherText, coverImage);

                // Step 3: save stego PNG to vault dir
                File vaultDir = new File(getFilesDir(), "vault");
                if (!vaultDir.exists()) vaultDir.mkdirs();

                String stegoName = System.currentTimeMillis() + "_" + safeName + "_stego.png";
                File stegoFile = new File(vaultDir, stegoName);
                try (FileOutputStream fos = new FileOutputStream(stegoFile)) {
                    stegoImage.compress(Bitmap.CompressFormat.PNG, 100, fos);
                }
                stegoImage.recycle();

                // Step 4: insert into database
                String ivBase64 = Base64.encodeToString(encrypted.iv, Base64.NO_WRAP);
                FileItem item = new FileItem(
                    safeName,
                    stegoFile.getAbsolutePath(),
                    ivBase64,
                    plainBytes.length,
                    false,
                    detectFileType(safeName),
                    "Received"
                );
                database.fileDao().insertFile(item);

                AuditLogger.log(this, "Saved extracted file to vault: " + safeName);
                runOnUiThread(() -> {
                    loadRealFiles();
                    Toast.makeText(this,
                        "🔐 Saved to Vault: " + safeName, Toast.LENGTH_LONG).show();
                });

            } catch (Exception e) {
                Log.e(TAG, "❌ Save to vault failed", e);
                runOnUiThread(() ->
                    Toast.makeText(this,
                        "Save to vault failed: " + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    // Helper methods
    private byte[] readAllBytes(InputStream inputStream) throws Exception {
        byte[] buffer = new byte[8192];
        int bytesRead;
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        while ((bytesRead = inputStream.read(buffer)) != -1) {
            output.write(buffer, 0, bytesRead);
        }
        return output.toByteArray();
    }

    private String detectFileType(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.matches(".*\\.(jpg|jpeg|png|gif|bmp|webp|heic|heif|tiff|tif|svg)$")) return "image";
        if (lower.matches(".*\\.(pdf|doc|docx|txt|xls|xlsx|ppt|pptx|csv|rtf|odt|ods|odp)$")) return "document";
        if (lower.matches(".*\\.(mp4|avi|mkv|mov|webm|3gp|flv|wmv|ts)$")) return "video";
        if (lower.matches(".*\\.(m4a|mp3|wav|aac|ogg|flac|opus|wma|amr)$")) return "audio/voice";
        return "other";
    }

    /**
     * Creates a vivid colorful bitmap seeded by encrypted data.
     * Uses HSV-style color cycling so channels differ — never grey.
     */
    private Bitmap createCryptoNoiseBitmap(int width, int height, byte[] seed) {
        // Build a longer seed by hashing the ciphertext bytes
        long seedVal = 0;
        for (int i = 0; i < Math.min(seed.length, 32); i++) {
            seedVal = seedVal * 31 + (seed[i] & 0xFF);
        }
        java.util.Random rng = new java.util.Random(seedVal);

        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            // Pick a random hue angle (0-360) and convert to RGB so colors are vivid
            float hue = rng.nextFloat() * 360f;
            float sat = 0.7f + rng.nextFloat() * 0.3f;  // 70-100% saturation
            float val = 0.6f + rng.nextFloat() * 0.4f;  // 60-100% value
            int color = android.graphics.Color.HSVToColor(new float[]{hue, sat, val});
            pixels[i] = color;
        }

        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bmp.setPixels(pixels, 0, width, 0, 0, width, height);
        return bmp;
    }

    private String getMimeType(String fileName) {
        if (fileName == null) return "*/*";
        String lower = fileName.toLowerCase();
        // Images
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png"))  return "image/png";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif"))  return "image/gif";
        if (lower.endsWith(".bmp"))  return "image/bmp";
        if (lower.endsWith(".heic") || lower.endsWith(".heif")) return "image/heic";
        if (lower.endsWith(".tiff") || lower.endsWith(".tif")) return "image/tiff";
        if (lower.endsWith(".svg"))  return "image/svg+xml";
        // Documents
        if (lower.endsWith(".pdf"))  return "application/pdf";
        if (lower.endsWith(".txt"))  return "text/plain";
        if (lower.endsWith(".csv"))  return "text/csv";
        if (lower.endsWith(".rtf"))  return "application/rtf";
        if (lower.endsWith(".doc"))  return "application/msword";
        if (lower.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (lower.endsWith(".xls"))  return "application/vnd.ms-excel";
        if (lower.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (lower.endsWith(".ppt"))  return "application/vnd.ms-powerpoint";
        if (lower.endsWith(".pptx")) return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        if (lower.endsWith(".odt"))  return "application/vnd.oasis.opendocument.text";
        // Audio
        if (lower.endsWith(".mp3"))  return "audio/mpeg";
        if (lower.endsWith(".m4a"))  return "audio/mp4";
        if (lower.endsWith(".wav"))  return "audio/wav";
        if (lower.endsWith(".aac"))  return "audio/aac";
        if (lower.endsWith(".ogg"))  return "audio/ogg";
        if (lower.endsWith(".flac")) return "audio/flac";
        if (lower.endsWith(".opus")) return "audio/opus";
        if (lower.endsWith(".wma"))  return "audio/x-ms-wma";
        if (lower.endsWith(".amr"))  return "audio/amr";
        // Video
        if (lower.endsWith(".mp4"))  return "video/mp4";
        if (lower.endsWith(".mkv"))  return "video/x-matroska";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".avi"))  return "video/x-msvideo";
        if (lower.endsWith(".mov"))  return "video/quicktime";
        if (lower.endsWith(".3gp"))  return "video/3gpp";
        if (lower.endsWith(".ts"))   return "video/mp2t";
        // ZIP
        if (lower.endsWith(".zip"))  return "application/zip";
        return "*/*";
    }

    private String ensureOutputFileName(String fileName, String fileType) {
        String safeName = (fileName == null || fileName.trim().isEmpty()) ? "vault_file" : fileName.trim();
        String lower = safeName.toLowerCase(Locale.ROOT);
        if (lower.contains(".")) {
            return safeName;
        }
        if ("image".equalsIgnoreCase(fileType)) {
            return safeName + ".jpg";
        }
        if ("document".equalsIgnoreCase(fileType)) {
            return safeName + ".txt";
        }
        if ("video".equalsIgnoreCase(fileType)) {
            return safeName + ".mp4";
        }
        return safeName + ".bin";
    }

    // Menu handlers for 5 new features
    private void openSecretLinks() {
        startActivity(new Intent(this, LinkVaultActivity.class));
        AuditLogger.log(this, "Opened Secret Links");
    }

    private void openCardScanner() {
        startActivity(new Intent(this, CardScannerActivity.class));
        AuditLogger.log(this, "Opened Card Scanner");
    }

    private void openEncryptedDiary() {
        startActivity(new Intent(this, EncryptedDiaryActivity.class));
        AuditLogger.log(this, "Opened Encrypted Diary");
    }

    private void openVoiceMemo() {
        startActivity(new Intent(this, VoiceMemoActivity.class));
        AuditLogger.log(this, "Opened Voice Memo");
    }

    private void openSecretContacts() {
        startActivity(new Intent(this, SecretContactsActivity.class));
        AuditLogger.log(this, "Opened Secret Contacts");
    }
}