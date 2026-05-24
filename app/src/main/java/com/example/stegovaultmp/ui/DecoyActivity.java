package com.example.stegovaultmp.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.database.FileItem;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

public class DecoyActivity extends BaseSecureActivity implements FileAdapter.OnFileClickListener {

    private RecyclerView rvFiles;
    private FileAdapter adapter;
    private TextView tvVaultTitle;
    private TextView chipAll;
    private TextView chipImages;
    private TextView chipDocs;
    private TextView chipAudio;
    private FloatingActionButton fabAdd;
    private BottomNavigationView bottomSelectionNav;
    private FileItem selectedFile;
    private boolean selectionMode = false;
    private String activeTypeFilter = "all";

    private static final String METADATA_FILE_NAME = "decoy_uploaded_files.json";

    private List<FileItem> uploadedFiles = new ArrayList<>();
    
    private ActivityResultLauncher<Intent> filePickerLauncher;
    private ActivityResultLauncher<String[]> permissionLauncher;
    private ActivityResultLauncher<Void> cameraLauncher;
    private ActivityResultLauncher<String> cameraPermissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        android.util.Log.d("DecoyActivity", "DecoyActivity started");
        runOnUiThread(() ->
                Toast.makeText(this, "My Files opened", Toast.LENGTH_SHORT).show()
        );

        setContentView(R.layout.activity_decoy);

        Toolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) setSupportActionBar(toolbar);

        if (getSupportActionBar() != null)
            getSupportActionBar().setTitle("My Files");

        setupActivityResultLaunchers();
        initViews();
        loadUploadedFiles();
        setupRecyclerView();
        loadDecoyFiles();

        getOnBackPressedDispatcher().addCallback(this,
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        finishAndRemoveTask();
                    }
                });
    }
    
    private void setupActivityResultLaunchers() {
        // File picker launcher
        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            handleFileSelected(uri);
                        }
                    }
                });
        
        // Camera launch result
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicturePreview(),
                bitmap -> {
                    if (bitmap != null) {
                        handleCameraBitmap(bitmap);
                    } else {
                        Toast.makeText(this, "Camera capture failed", Toast.LENGTH_SHORT).show();
                    }
                });

        // Permission launcher for file picker and camera requests
        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                permissions -> {
                    boolean allGranted = true;
                    for (Boolean granted : permissions.values()) {
                        if (!granted) {
                            allGranted = false;
                            break;
                        }
                    }
                    if (allGranted) {
                        openFilePicker();
                    } else {
                        Toast.makeText(this, "Permissions denied", Toast.LENGTH_SHORT).show();
                    }
                });

        cameraPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        openCamera();
                    } else {
                        Toast.makeText(this, "Camera permission denied", Toast.LENGTH_SHORT).show();
                    }
                });
    }
    

    private void initViews() {

        tvVaultTitle = findViewById(R.id.tvVaultTitle);
        rvFiles = findViewById(R.id.rvFiles);
        chipAll = findViewById(R.id.chipAll);
        chipImages = findViewById(R.id.chipImages);
        chipDocs = findViewById(R.id.chipDocs);
        chipAudio = findViewById(R.id.chipAudio);
        fabAdd = findViewById(R.id.fabAdd);
        bottomSelectionNav = findViewById(R.id.bottomSelectionNav);
        View mainNav = findViewById(R.id.bottomMainNav);

        tvVaultTitle.setText("My Files");

        // Hide the main bottom nav in Decoy mode
        if (mainNav != null) {
            mainNav.setVisibility(View.GONE);
        }
        if (bottomSelectionNav != null) {
            bottomSelectionNav.setVisibility(View.GONE);
            bottomSelectionNav.getMenu().clear();
            bottomSelectionNav.inflateMenu(R.menu.bottom_selection_nav_menu_decoy);
            bottomSelectionNav.setOnItemSelectedListener(item -> {
                int id = item.getItemId();
                if (id == R.id.nav_sel_share) {
                    performShare(selectedFile);
                    return true;
                }
                if (id == R.id.nav_sel_rename) {
                    performRename(selectedFile);
                    return true;
                }
                if (id == R.id.nav_sel_delete) {
                    performDelete(selectedFile);
                    return true;
                }
                if (id == R.id.nav_sel_cancel) {
                    hideSelectionBar();
                    return true;
                }
                return false;
            });
        }

        // Configure filter chips
        if (chipAll != null) {
            chipAll.setOnClickListener(v -> {
                activeTypeFilter = "all";
                updateTypeChipUi();
                loadDecoyFiles();
            });
        }
        if (chipImages != null) {
            chipImages.setOnClickListener(v -> {
                activeTypeFilter = "image";
                updateTypeChipUi();
                loadDecoyFiles();
            });
        }
        if (chipDocs != null) {
            chipDocs.setOnClickListener(v -> {
                activeTypeFilter = "document";
                updateTypeChipUi();
                loadDecoyFiles();
            });
        }
        if (chipAudio != null) {
            chipAudio.setOnClickListener(v -> {
                activeTypeFilter = "audio";
                updateTypeChipUi();
                loadDecoyFiles();
            });
        }

        // Show add button and set click listener
        fabAdd.setVisibility(View.VISIBLE);
        fabAdd.setOnClickListener(v -> checkPermissionsAndOpenFilePicker());

        FloatingActionButton fabCamera = findViewById(R.id.fabCamera);
        if (fabCamera != null) {
            fabCamera.setVisibility(View.VISIBLE);
            fabCamera.setOnClickListener(v -> {
                if (hasCameraPermission()) {
                    openCamera();
                } else {
                    requestCameraPermission();
                }
            });
        }
    }

    private void setupRecyclerView() {

        rvFiles.setLayoutManager(new LinearLayoutManager(this));

        adapter = new FileAdapter(null);
        adapter.setContext(this);
        adapter.setOnFileClickListener(this);

        rvFiles.setAdapter(adapter);
    }

    private void loadDecoyFiles() {
        List<FileItem> filtered = new ArrayList<>();
        if (uploadedFiles != null) {
            for (FileItem file : uploadedFiles) {
                if (file == null) {
                    continue;
                }
                if ("all" .equals(activeTypeFilter)) {
                    filtered.add(file);
                } else if (file.fileType != null && file.fileType.startsWith(activeTypeFilter)) {
                    filtered.add(file);
                }
            }
        }

        adapter.updateFiles(filtered);
        updateTypeChipUi();
        if (chipAll != null) {
            int count = uploadedFiles != null ? uploadedFiles.size() : 0;
            chipAll.setText("All (" + count + ")");
        }
    }

    @Override
    public void onFileClick(FileItem file) {
        openFile(file);
    }

    @Override
    public void onFileLongClick(FileItem file) {
        selectedFile = file;
        selectionMode = true;
        showSelectionBar();
    }
    
    private void showSelectionBar() {
        if (bottomSelectionNav != null) {
            bottomSelectionNav.setVisibility(View.VISIBLE);
        }
    }
    
    private void hideSelectionBar() {
        selectionMode = false;
        selectedFile = null;
        if (bottomSelectionNav != null) {
            bottomSelectionNav.setVisibility(View.GONE);
        }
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
        int resId = active ? getResources().getIdentifier("bg_chip_active", "drawable", getPackageName())
                          : getResources().getIdentifier("bg_chip", "drawable", getPackageName());
        chip.setBackgroundResource(resId);
        
        // Change text color based on active state
        if (active) {
            chip.setTextColor(getResources().getColor(getResources().getIdentifier("vault_bg_start", "color", getPackageName()), null));
            chip.setAlpha(1.0f);
            chip.setScaleX(1.05f);
            chip.setScaleY(1.05f);
            chip.setElevation(8f);
        } else {
            chip.setTextColor(getResources().getColor(getResources().getIdentifier("vault_text_primary", "color", getPackageName()), null));
            chip.setAlpha(0.7f);
            chip.setScaleX(1.0f);
            chip.setScaleY(1.0f);
            chip.setElevation(2f);
        }
    }
    
    private void performShare(FileItem file) {
        if (file == null) {
            Toast.makeText(this, "No file selected", Toast.LENGTH_SHORT).show();
            return;
        }
        File shareFile = new File(file.filePath);
        if (!shareFile.exists()) {
            Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(this, getApplicationContext().getPackageName() + ".fileprovider", shareFile);
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType(getMimeType(file.fileName));
        shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(shareIntent, "Share " + file.fileName));
        hideSelectionBar();
    }
    
    private void performRename(FileItem file) {
        if (file == null) {
            Toast.makeText(this, "No file selected", Toast.LENGTH_SHORT).show();
            return;
        }
        android.widget.EditText input = new android.widget.EditText(this);
        input.setText(file.fileName);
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
                    if (newName.equals(file.fileName)) {
                        return;
                    }
                    File oldFile = new File(file.filePath);
                    if (!oldFile.exists()) {
                        Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    File newFile = new File(oldFile.getParent(), newName);
                    if (oldFile.renameTo(newFile)) {
                        file.fileName = newName;
                        file.filePath = newFile.getAbsolutePath();
                        saveUploadedFiles();
                        loadDecoyFiles();
                        Toast.makeText(this, "File renamed", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Rename failed", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
        hideSelectionBar();
    }

    private void performDelete(FileItem file) {
        if (file == null) {
            Toast.makeText(this, "No file selected", Toast.LENGTH_SHORT).show();
            return;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Delete file")
                .setMessage("Are you sure you want to delete " + file.fileName + "?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    File targetFile = new File(file.filePath);
                    if (targetFile.exists() && !targetFile.delete()) {
                        Toast.makeText(this, "Could not delete file", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    uploadedFiles.remove(file);
                    saveUploadedFiles();
                    loadDecoyFiles();
                    Toast.makeText(this, "File deleted", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
        hideSelectionBar();
    }
    
    private void loadUploadedFiles() {
        uploadedFiles.clear();
        File metadataFile = new File(getFilesDir(), METADATA_FILE_NAME);
        if (!metadataFile.exists()) {
            return;
        }
        try {
            String json = readFile(metadataFile);
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                String fileName = obj.optString("fileName");
                String filePath = obj.optString("filePath");
                String fileType = obj.optString("fileType");
                long fileSize = obj.optLong("fileSize", 0);
                long dateAdded = obj.optLong("dateAdded", System.currentTimeMillis());
                File file = new File(filePath);
                if (file.exists()) {
                    FileItem item = new FileItem(fileName, filePath, "", fileSize, false, fileType);
                    item.dateAdded = dateAdded;
                    uploadedFiles.add(item);
                }
            }
        } catch (Exception e) {
            android.util.Log.e("DecoyActivity", "Failed to load uploaded files", e);
        }
    }
    
    private void saveUploadedFiles() {
        try {
            JSONArray array = new JSONArray();
            for (FileItem file : uploadedFiles) {
                JSONObject obj = new JSONObject();
                obj.put("fileName", file.fileName);
                obj.put("filePath", file.filePath);
                obj.put("fileType", file.fileType);
                obj.put("fileSize", file.fileSize);
                obj.put("dateAdded", file.dateAdded);
                array.put(obj);
            }
            writeFile(new File(getFilesDir(), METADATA_FILE_NAME), array.toString());
        } catch (Exception e) {
            android.util.Log.e("DecoyActivity", "Failed to save uploaded files", e);
        }
    }
    
    private String readFile(File file) throws IOException {
        try (InputStream is = new java.io.FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int read = is.read(data);
            return new String(data, 0, read, StandardCharsets.UTF_8);
        }
    }
    
    private void writeFile(File file, String content) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }
    
    // ===== File Operations =====
    
    private void checkPermissionsAndOpenFilePicker() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+
            String[] permissions = {
                    "android.permission.READ_MEDIA_IMAGES",
                    "android.permission.READ_MEDIA_VIDEO",
                    "android.permission.READ_MEDIA_AUDIO"
            };
            
            List<String> permissionsToRequest = new ArrayList<>();
            for (String permission : permissions) {
                if (ContextCompat.checkSelfPermission(this, permission)
                        != PackageManager.PERMISSION_GRANTED) {
                    permissionsToRequest.add(permission);
                }
            }
            
            if (!permissionsToRequest.isEmpty()) {
                permissionLauncher.launch(permissionsToRequest.toArray(new String[0]));
            } else {
                openFilePicker();
            }
        } else {
            // Android 12 and below
            if (ContextCompat.checkSelfPermission(this, "android.permission.READ_EXTERNAL_STORAGE")
                    != PackageManager.PERMISSION_GRANTED) {
                permissionLauncher.launch(new String[]{"android.permission.READ_EXTERNAL_STORAGE"});
            } else {
                openFilePicker();
            }
        }
    }
    
    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/pdf",
                "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "text/plain",
                "image/jpeg",
                "image/png",
                "image/gif",
                "image/webp",
                "audio/mpeg",
                "audio/wav",
                "audio/ogg",
                "video/mp4",
                "video/mpeg",
                "video/quicktime",
                "application/zip"
        });
        filePickerLauncher.launch(intent);
    }

    private void openCamera() {
        cameraLauncher.launch(null);
    }

    private void handleCameraBitmap(Bitmap bitmap) {
        String fileName = "photo_" + System.currentTimeMillis() + ".jpg";
        File savedFile = saveBitmapToInternalStorage(bitmap, fileName);
        if (savedFile != null) {
            FileItem fileItem = new FileItem(
                    fileName,
                    savedFile.getAbsolutePath(),
                    "",
                    savedFile.length(),
                    false,
                    "image"
            );
            fileItem.dateAdded = System.currentTimeMillis();
            uploadedFiles.add(fileItem);
            saveUploadedFiles();
            loadDecoyFiles();
            Toast.makeText(this, "Photo captured and uploaded", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Failed to save captured photo", Toast.LENGTH_SHORT).show();
        }
    }

    private File saveBitmapToInternalStorage(Bitmap bitmap, String fileName) {
        try {
            File internalDir = new File(getFilesDir(), "decoy_files");
            if (!internalDir.exists()) {
                internalDir.mkdirs();
            }
            File destinationFile = new File(internalDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(destinationFile)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            }
            return destinationFile;
        } catch (IOException e) {
            android.util.Log.e("DecoyActivity", "Error saving camera image", e);
            return null;
        }
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCameraPermission() {
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
    }
    
    private void handleFileSelected(Uri fileUri) {
        try {
            String fileName = getFileNameFromUri(fileUri);
            long fileSize = getFileSizeFromUri(fileUri);
            String fileType = getFileType(fileName);
            
            // Copy file to app's internal storage
            File internalFile = copyFileToInternalStorage(fileUri, fileName);
            
            if (internalFile != null) {
                FileItem fileItem = new FileItem(
                        fileName,
                        internalFile.getAbsolutePath(),
                        "",
                        fileSize,
                        false,
                        fileType
                );
                fileItem.dateAdded = System.currentTimeMillis();
                
                uploadedFiles.add(fileItem);
                saveUploadedFiles();
                loadDecoyFiles(); // Refresh the list
                
                Toast.makeText(this, "File uploaded: " + fileName, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Error uploading file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            android.util.Log.e("DecoyActivity", "Error handling file", e);
        }
    }
    
    private String getFileNameFromUri(Uri uri) {
        String fileName = "file_" + System.currentTimeMillis();
        if (uri.getScheme().equals("content")) {
            try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (nameIndex >= 0) {
                        fileName = cursor.getString(nameIndex);
                    }
                }
            }
        } else if (uri.getScheme().equals("file")) {
            fileName = new File(uri.getPath()).getName();
        }
        return fileName;
    }
    
    private long getFileSizeFromUri(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE);
                if (sizeIndex >= 0) {
                    return cursor.getLong(sizeIndex);
                }
            }
        } catch (Exception e) {
            android.util.Log.e("DecoyActivity", "Error getting file size", e);
        }
        return 0;
    }
    
    private String getFileType(String fileName) {
        String extension = "";
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex > 0) {
            extension = fileName.substring(dotIndex + 1).toLowerCase();
        }
        
        if (isDocumentType(extension)) return "document";
        if (isImageType(extension)) return "image";
        if (isAudioType(extension)) return "audio";
        if (isVideoType(extension)) return "video";
        return "file";
    }
    
    private boolean isDocumentType(String extension) {
        return extension.matches("pdf|doc|docx|xls|xlsx|ppt|pptx|txt|csv");
    }
    
    private boolean isImageType(String extension) {
        return extension.matches("jpg|jpeg|png|gif|bmp|webp");
    }
    
    private boolean isAudioType(String extension) {
        return extension.matches("mp3|wav|ogg|m4a|flac|aac");
    }
    
    private boolean isVideoType(String extension) {
        return extension.matches("mp4|avi|mkv|mov|flv|wmv|webm|3gp");
    }
    
    private File copyFileToInternalStorage(Uri sourceUri, String fileName) {
        try {
            File internalDir = new File(getFilesDir(), "decoy_files");
            if (!internalDir.exists()) {
                internalDir.mkdirs();
            }
            
            File destinationFile = new File(internalDir, fileName);
            
            try (InputStream inputStream = getContentResolver().openInputStream(sourceUri);
                 FileOutputStream outputStream = new FileOutputStream(destinationFile)) {
                
                if (inputStream == null) {
                    throw new IOException("Cannot open input stream");
                }
                
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                }
                
                return destinationFile;
            }
        } catch (IOException e) {
            android.util.Log.e("DecoyActivity", "Error copying file", e);
            return null;
        }
    }
    
    private void openFile(FileItem file) {
        try {
            File fileToOpen = new File(file.filePath);
            
            if (!fileToOpen.exists()) {
                Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show();
                return;
            }
            
            Uri fileUri;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                fileUri = FileProvider.getUriForFile(this, 
                        getApplicationContext().getPackageName() + ".fileprovider",
                        fileToOpen);
            } else {
                fileUri = Uri.fromFile(fileToOpen);
            }
            
            String mimeType = getMimeType(fileToOpen.getAbsolutePath());
            
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(fileUri, mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            
            if (intent.resolveActivity(getPackageManager()) != null) {
                startActivity(intent);
            } else {
                Toast.makeText(this, "No application available to open this file", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Error opening file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            android.util.Log.e("DecoyActivity", "Error opening file", e);
        }
    }
    
    private String getMimeType(String filePath) {
        String mimeType = "application/octet-stream";
        
        String extension = MimeTypeMap.getFileExtensionFromUrl(filePath);
        if (!extension.isEmpty()) {
            String mimeTypeFromMap = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            if (mimeTypeFromMap != null) {
                mimeType = mimeTypeFromMap;
            }
        }
        
        return mimeType;
    }
    
    // ===== Navigation Handlers =====
    
    private boolean handleMainNavAction(int id) {
        if (id == R.id.nav_files) {
            return true;
        }
        if (id == R.id.nav_trust_share) {
            startActivity(new Intent(this, com.example.stegovaultmp.ui.TrustShareActivity.class));
            return true;
        }
        if (id == R.id.nav_share_shards) {
            startActivity(new Intent(this, com.example.stegovaultmp.ui.ShareShardsActivity.class));
            return true;
        }
        if (id == R.id.nav_secrets) {
            startActivity(new Intent(this, com.example.stegovaultmp.ui.SecretsActivity.class));
            return true;
        }
        return false;
    }
    
}