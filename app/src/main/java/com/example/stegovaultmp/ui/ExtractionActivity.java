package com.example.stegovaultmp.ui;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.ai.StegoHelper;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.utils.AuditLogger;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class ExtractionActivity extends BaseSecureActivity {
    
    private static final String TAG = "ExtractionActivity";
    private static final String STEGO_MARKER = "STEGO_START";
    
    private ImageView selectedImage;
    private VideoView videoView;
    private ImageButton btnPlayPause, btnBackward, btnForward;
    private SeekBar seekBar;
    private TextView statusText, fileNameText, scannerText;
    private ProgressBar progressBar;
    private LinearLayout scannerOverlay, playerControls;
    private MediaController mediaController;
    
    // Scanner animation views
    private View scannerLine1, scannerLine2, scannerLine3;
    
    private Bitmap extractedBitmap = null;
    private String extractedFileName = "";
    private String extractedFilePath = "";
    private File lastDecryptedFile = null;
    private CryptoManager cryptoManager;
    private Handler handler = new Handler();
    
    private ActivityResultLauncher<Intent> imagePickerLauncher;
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "=== EXTRACTION ACTIVITY DESTROYED ===");
    }
    
    @Override
    protected void onPause() {
        super.onPause();
        Log.d(TAG, "=== EXTRACTION ACTIVITY PAUSED ===");
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "=== EXTRACTION ACTIVITY RESUMED ===");
    }
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_extraction);
        
        try {
            CryptoManager.initializeContext(this);
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Crypto init failed", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        
        initViews();
        setupImagePicker();
        AuditLogger.log(
                this,
                "Extracted a file"
        );
    }
    
    private void initViews() {
        selectedImage = findViewById(R.id.selectedImage);
        videoView = findViewById(R.id.videoView);
        playerControls = findViewById(R.id.playerControls);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnBackward = findViewById(R.id.btnBackward);
        btnForward = findViewById(R.id.btnForward);
        seekBar = findViewById(R.id.seekBar);
        statusText = findViewById(R.id.statusText);
        fileNameText = findViewById(R.id.fileNameText);
        progressBar = findViewById(R.id.progressBar);
        scannerOverlay = findViewById(R.id.scannerOverlay);
        scannerText = findViewById(R.id.scannerText);
        
        // Initialize scanner animation views
        scannerLine1 = findViewById(R.id.scannerLine1);
        scannerLine2 = findViewById(R.id.scannerLine2);
        scannerLine3 = findViewById(R.id.scannerLine3);

        // Optional: setup built-in media controller for VideoView if desired
        mediaController = new MediaController(this);
        mediaController.setAnchorView(videoView);
        videoView.setMediaController(mediaController);

        // Initially hide video controls and scanner
        videoView.setVisibility(View.GONE);
        seekBar.setVisibility(View.GONE);
        btnPlayPause.setVisibility(View.GONE);
        btnBackward.setVisibility(View.GONE);
        btnForward.setVisibility(View.GONE);
        scannerOverlay.setVisibility(View.GONE);
        
        // Set up button listeners
        findViewById(R.id.btnSelectImage).setOnClickListener(v -> {
            Log.d(TAG, "=== SELECT IMAGE BUTTON CLICKED ===");
            selectImage();
        });
        findViewById(R.id.btnExtract).setOnClickListener(v -> {
            Log.d(TAG, "=== EXTRACT BUTTON CLICKED ===");
            extractHiddenData();
        });
        findViewById(R.id.btnOpenExtracted).setOnClickListener(v -> {
            Log.d(TAG, "=== OPEN EXTRACTED BUTTON CLICKED ===");
            openExtractedFile();
        });
        findViewById(R.id.btnBack).setOnClickListener(v -> {
            Log.d(TAG, "=== BACK BUTTON CLICKED - FINISHING ACTIVITY ===");
            finish();
        });

    }

    private void copyAesKeyToClipboard() {
        try {
            byte[] keyBytes = cryptoManager.getRawKey();
            String base64Key = android.util.Base64.encodeToString(keyBytes, android.util.Base64.NO_WRAP);

            android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            android.content.ClipData clip = android.content.ClipData.newPlainText("AES Key", base64Key);
            if (clipboard != null) {
                clipboard.setPrimaryClip(clip);
            }

            Toast.makeText(this, "AES key copied to clipboard", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Log.e(TAG, "Failed to copy AES key", e);
            Toast.makeText(this, "Unable to retrieve AES key", Toast.LENGTH_LONG).show();
        }
    }
    
    private void setupImagePicker() {
        imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Uri imageUri = result.getData().getData();
                    loadImage(imageUri);
                }
            }
        );
    }
    
    private void selectImage() {
        Intent intent = new Intent(Intent.ACTION_PICK);
        intent.setType("image/*");
        imagePickerLauncher.launch(intent);
    }
    
    private void loadImage(Uri imageUri) {
        try {
            InputStream inputStream = getContentResolver().openInputStream(imageUri);
            extractedBitmap = BitmapFactory.decodeStream(inputStream);
            inputStream.close();
            
            if (extractedBitmap != null) {
                selectedImage.setImageBitmap(extractedBitmap);
                
                // Get file name
                String[] projection = {MediaStore.Images.Media.DISPLAY_NAME};
                android.database.Cursor cursor = getContentResolver().query(imageUri, projection, null, null, null);
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
                    extractedFileName = cursor.getString(nameIndex);
                    cursor.close();
                }
                
                statusText.setText("Image loaded. Ready to extract hidden data.");
                fileNameText.setText("Selected: " + extractedFileName);
                
                // Enable extract button
                findViewById(R.id.btnExtract).setEnabled(true);
            } else {
                statusText.setText("Failed to load image");
                Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error loading image: " + e.getMessage(), e);
            statusText.setText("Error loading image");
            Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
    
    private void extractHiddenData() {
        if (extractedBitmap == null) {
            Toast.makeText(this, "Please select an image first", Toast.LENGTH_SHORT).show();
            return;
        }
        
        extractWithScanningEffect();
    }
    
    /**
     * AI Extraction with Scanning Effect (from StegoVaultCopy)
     */
    private void extractWithScanningEffect() {
        scannerOverlay.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                // Quick validation: check image size
                int imageSize = extractedBitmap.getWidth() * extractedBitmap.getHeight();
                int maxPossibleData = (imageSize * 6) / 8;
                Log.d(TAG, "Image validation - Size: " + extractedBitmap.getWidth() + "x" + extractedBitmap.getHeight() + ", Max capacity: " + maxPossibleData + " bytes");
                
                if (maxPossibleData < 100) {
                    runOnUiThread(() -> {
                        scannerOverlay.setVisibility(View.GONE);
                        statusText.setText("⚠️ Image too small for steganography.\nTry a larger image (at least 100KB).");
                        Toast.makeText(this, "Image too small for hidden data", Toast.LENGTH_LONG).show();
                    });
                    return;
                }
                
                // Convert image to bytes for analysis
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                extractedBitmap.compress(Bitmap.CompressFormat.PNG, 100, bos);
                byte[] imageBytes = bos.toByteArray();
                
                updateScanner(30, "SCANNING SEED PIXELS...");
                Log.d(TAG, "Starting AI extraction for image: " + extractedFileName);
                
                // Try LSB extraction first (this is what VaultActivity uses for hiding)
                updateScanner(30, "ANALYZING STEGANOGRAPHY PIXELS...");
                byte[] decryptedBytes = null; // Declare outside try blocks
                
                try {
                    byte[] embeddedData = StegoHelper.extract(extractedBitmap);
                    Log.d(TAG, "LSB extracted " + embeddedData.length + " bytes");
                    Log.d(TAG, "First 16 bytes: " + bytesToHex(embeddedData.length > 16 ? 16 : embeddedData.length, embeddedData));
                    runOnUiThread(() -> Toast.makeText(this, "Extracted " + embeddedData.length + " bytes", Toast.LENGTH_SHORT).show());
                    
                    // Show IV input dialog for manual decryption
                    runOnUiThread(() -> showIVInputDialog(embeddedData));
                    
                } catch (Exception e) {
                    Log.e(TAG, "LSB extraction failed: " + e.getMessage(), e);
                    
                    // Try AI extraction as fallback (STEGO_MARKER method)
                    updateScanner(60, "TRYING AI EXTRACTION...");
                    String content = new String(imageBytes, "ISO-8859-1");
                    int index = content.indexOf(STEGO_MARKER);
                    Log.d(TAG, "STEGO_MARKER found at index: " + index);

                    if (index == -1) {
                        throw new Exception("No steganographic data found in this image");
                    } else {
                        // AI extraction found marker - treat as raw data (not encrypted)
                        byte[] rawData = new byte[imageBytes.length - (index + STEGO_MARKER.length())];
                        System.arraycopy(imageBytes, index + STEGO_MARKER.length(), rawData, 0, rawData.length);
                        Log.d(TAG, "AI extracted raw data: " + rawData.length + " bytes");
                        
                        runOnUiThread(() -> {
                            updateScanner(90, "FINALIZING RECONSTRUCTION...");
                            scannerOverlay.setVisibility(View.GONE);
                            startUniversalDisplay(rawData);
                        });
                    }
                }
                
            } catch (Exception e) {
                Log.e(TAG, "AI Extraction error: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    scannerOverlay.setVisibility(View.GONE);
                    
                    // Check if it's a capacity/stego data issue
                    if (e.getMessage() != null && e.getMessage().contains("Not a valid stego image")) {
                        statusText.setText("⚠️ This image doesn't contain hidden data.\n\nTry selecting an image that was created with StegoVault's hiding feature.");
                        Toast.makeText(this, "No hidden data found in this image", Toast.LENGTH_LONG).show();
                    } else {
                        statusText.setText("AI EXTRACTION ERROR: " + e.getMessage());
                        Toast.makeText(this, "Extraction failed", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }
    
    /**
     * Convert bytes to hex string for debugging
     */
    private String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
    
    /**
     * Try different decryption variants for compatibility
     */
    private byte[] attemptDecryptionWithVariants(byte[] encryptedBytes) {
        // Try multiple IV methods to handle different encryption approaches
        
        // Method 1: Zero IV (StegoVault default)
        try {
            byte[] zeroIv = new byte[12]; // 12 bytes for GCM
            return cryptoManager.decryptBytes(encryptedBytes, zeroIv);
        } catch (Exception e1) {
            Log.w(TAG, "Zero IV failed: " + e1.getMessage());
        }
        
        // Method 2: Fixed pattern IV (StegoVaultCopy style)
        try {
            byte[] patternIv = {(byte)0x01, (byte)0x23, (byte)0x45, (byte)0x67, 
                                   (byte)0x89, (byte)0xAB, (byte)0xCD, (byte)0xEF,
                                   (byte)0xFE, (byte)0xDC, (byte)0xBA, (byte)0x98};
            return cryptoManager.decryptBytes(encryptedBytes, patternIv);
        } catch (Exception e2) {
            Log.w(TAG, "Pattern IV failed: " + e2.getMessage());
        }
        
        // Method 3: Try extracting IV from data (if embedded)
        try {
            if (encryptedBytes.length > 12) {
                byte[] extractedIv = new byte[12];
                System.arraycopy(encryptedBytes, 0, extractedIv, 0, 12);
                byte[] dataWithoutIv = new byte[encryptedBytes.length - 12];
                System.arraycopy(encryptedBytes, 12, dataWithoutIv, 0, dataWithoutIv.length);
                return cryptoManager.decryptBytes(dataWithoutIv, extractedIv);
            }
        } catch (Exception e3) {
            Log.w(TAG, "Extracted IV failed: " + e3.getMessage());
        }
        
        // Method 4: Try with first 12 bytes as data (no IV)
        try {
            if (encryptedBytes.length > 12) {
                byte[] dataWithoutHeader = new byte[encryptedBytes.length - 12];
                System.arraycopy(encryptedBytes, 12, dataWithoutHeader, 0, dataWithoutHeader.length);
                return dataWithoutHeader; // Return raw data
            }
        } catch (Exception e4) {
            Log.w(TAG, "Raw data extraction failed: " + e4.getMessage());
        }
        
        Log.e(TAG, "All decryption variants failed");
        return encryptedBytes; // Return as-is if all fail
    }
    
    /**
     * Update scanner progress with effects
     */
    private void updateScanner(int progress, String text) {
        runOnUiThread(() -> {
            progressBar.setProgress(progress);
            scannerText.setText(text);
            
            // Animate scanner lines
            animateScannerLines();
        });
        try { Thread.sleep(700); } catch (Exception ignored) {}
    }
    
    /**
     * Animate scanner lines with pulse effect
     */
    private void animateScannerLines() {
        if (scannerLine1 != null && scannerLine2 != null && scannerLine3 != null) {
            // Create pulsing animation for scanner lines
            scannerLine1.animate().alpha(0.2f).setDuration(300).withEndAction(() -> {
                scannerLine1.animate().alpha(0.8f).setDuration(300).start();
            }).start();
            
            scannerLine2.animate().alpha(0.1f).setDuration(300).withEndAction(() -> {
                scannerLine2.animate().alpha(0.6f).setDuration(300).start();
            }).start();
            
            scannerLine3.animate().alpha(0.0f).setDuration(300).withEndAction(() -> {
                scannerLine3.animate().alpha(0.4f).setDuration(300).start();
            }).start();
        }
    }
    
    /**
     * Universal display for all media types (from StegoVaultCopy)
     */
    private void startUniversalDisplay(byte[] data) {
        Log.d(TAG, "=== STARTING UNIVERSAL DISPLAY ===");
        Log.d(TAG, "Data size: " + data.length + " bytes");
        Log.d(TAG, "First 16 bytes: " + bytesToHex(data.length > 16 ? 16 : data.length, data));
        runOnUiThread(() -> Toast.makeText(this, "Extraction successful", Toast.LENGTH_SHORT).show());

        resetViews();

        // Save decrypted data for later opening (all supported types)
        try {
            File outDir = new File(getCacheDir(), "extracted");
            if (!outDir.exists()) outDir.mkdirs();

            String ext = getFileExtensionFromData(data);
            extractedFileName = "extracted_" + System.currentTimeMillis() + ext;
            File outFile = new File(outDir, extractedFileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(data);
            }
            extractedFilePath = outFile.getAbsolutePath();
            lastDecryptedFile = outFile;
            Log.d(TAG, "Saved decrypted data to: " + extractedFilePath);
        } catch (Exception e) {
            Log.e(TAG, "Failed to save decrypted data: " + e.getMessage(), e);
            runOnUiThread(() -> Toast.makeText(this, "Failed to save extracted file", Toast.LENGTH_LONG).show());
        }

        // Update status and enable open button
        statusText.setText("Extraction complete. Tap Open Extracted File.");
        findViewById(R.id.btnOpenExtracted).setEnabled(true);

        Log.d(TAG, "=== UNIVERSAL DISPLAY COMPLETED ===");
    }

    /**
     * Shows a dialog asking the user to enter the IV (and optionally the key) for decryption.
     * This is used after extracting the encrypted payload from the stego image.
     */
    private void showIVInputDialog(byte[] encryptedData) {
        androidx.appcompat.app.AlertDialog.Builder builder = new androidx.appcompat.app.AlertDialog.Builder(this);
        builder.setTitle("🔑 Enter IV (and optional key)");

        // Create layout with two input fields: IV and optional key.
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(32, 16, 32, 0);

        final EditText ivInput = new EditText(this);
        ivInput.setHint("IV (hex or base64)");
        ivInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        layout.addView(ivInput);

        final EditText keyInput = new EditText(this);
        keyInput.setHint("Optional key (base64) - share with recipient");
        keyInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        layout.addView(keyInput);

        builder.setView(layout);

        builder.setPositiveButton("Decrypt", (dialog, which) -> {
            String ivText = ivInput.getText().toString().trim();
            String keyText = keyInput.getText().toString().trim();

            if (ivText.isEmpty()) {
                Toast.makeText(this, "Please enter an IV", Toast.LENGTH_SHORT).show();
                return;
            }

            new Thread(() -> {
                try {
                    byte[] ivBytes;
                    if (ivText.matches("[0-9a-fA-F]+") && ivText.length() % 2 == 0) {
                        ivBytes = hexStringToByteArray(ivText);
                    } else {
                        ivBytes = android.util.Base64.decode(ivText, android.util.Base64.NO_WRAP);
                    }

                    if (ivBytes.length != 12) {
                        runOnUiThread(() -> Toast.makeText(this, "IV must be 12 bytes (24 hex chars)", Toast.LENGTH_LONG).show());
                        return;
                    }

                    CryptoManager activeCrypto = cryptoManager;
                    if (!keyText.isEmpty()) {
                        // Allow decrypting on another device when the key is shared along with the IV
                        try {
                            byte[] keyBytes = android.util.Base64.decode(keyText, android.util.Base64.NO_WRAP);
                            if (keyBytes.length == 32) {
                                activeCrypto = new CryptoManager(keyBytes);
                            } else {
                                runOnUiThread(() -> Toast.makeText(this, "Key must be 32 bytes (base64)", Toast.LENGTH_LONG).show());
                                return;
                            }
                        } catch (IllegalArgumentException iae) {
                            runOnUiThread(() -> Toast.makeText(this, "Key must be valid base64", Toast.LENGTH_LONG).show());
                            return;
                        }
                    }

                    updateScanner(60, "DECRYPTING WITH PROVIDED IV...");
                    byte[] decryptedBytes = activeCrypto.decryptBytes(encryptedData, ivBytes);

                    runOnUiThread(() -> {
                        updateScanner(90, "FINALIZING RECONSTRUCTION...");
                        scannerOverlay.setVisibility(View.GONE);
                        Toast.makeText(this, "Decryption successful!", Toast.LENGTH_SHORT).show();
                        startUniversalDisplay(decryptedBytes);
                    });

                } catch (Exception e) {
                    Log.e(TAG, "Manual IV decryption failed: " + e.getMessage());
                    runOnUiThread(() -> {
                        scannerOverlay.setVisibility(View.GONE);
                        Toast.makeText(this, "Decryption failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        statusText.setText("DECRYPTION FAILED - Wrong IV or key");
                    });
                }
            }).start();
        });

        builder.setNegativeButton("Cancel", (dialog, which) -> {
            scannerOverlay.setVisibility(View.GONE);
            statusText.setText("Extraction cancelled");
        });

        builder.setCancelable(false);
        builder.show();
    }
    
    private byte[] hexStringToByteArray(String hex) {
        int len = hex.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            data[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                                 + Character.digit(hex.charAt(i+1), 16));
        }
        return data;
    }
    
    /**
     * Handle media or file with advanced detection
     */
    private void handleMediaOrFile(byte[] data) {
        try {
            Log.d(TAG, "Handling media or file, size: " + data.length);
            
            // Use the enhanced file type detection
            String fileExtension = getFileExtensionFromData(data);
            String timestamp = String.valueOf(System.currentTimeMillis());
            
            // Set appropriate filename and status based on detected type
            if (fileExtension.equals(".jpg") || fileExtension.equals(".png") || fileExtension.equals(".gif") || 
                fileExtension.equals(".bmp") || fileExtension.equals(".webp")) {
                extractedFileName = "extracted_image_" + timestamp + fileExtension;
                statusText.setText("IMAGE PATTERN DETECTED");
                Log.d(TAG, "Image file detected: " + fileExtension);
            } else if (fileExtension.equals(".pdf")) {
                extractedFileName = "extracted_document_" + timestamp + fileExtension;
                statusText.setText("DOCUMENT PATTERN DETECTED");
                Log.d(TAG, "PDF document detected");
            } else if (fileExtension.equals(".docx") || fileExtension.equals(".doc") || fileExtension.equals(".rtf")) {
                extractedFileName = "extracted_document_" + timestamp + fileExtension;
                statusText.setText("DOCUMENT PATTERN DETECTED");
                Log.d(TAG, "Word document detected: " + fileExtension);
            } else if (fileExtension.equals(".mp3") || fileExtension.equals(".flac") || fileExtension.equals(".ogg") || 
                      fileExtension.equals(".wav") || fileExtension.equals(".m4a")) {
                extractedFileName = "extracted_audio_" + timestamp + fileExtension;
                statusText.setText("AUDIO PATTERN DETECTED");
                Log.d(TAG, "Audio file detected: " + fileExtension);
            } else if (fileExtension.equals(".mp4") || fileExtension.equals(".avi") || fileExtension.equals(".3gp") || 
                      fileExtension.equals(".mov") || fileExtension.equals(".mkv")) {
                extractedFileName = "extracted_video_" + timestamp + fileExtension;
                statusText.setText("VIDEO PATTERN DETECTED");
                Log.d(TAG, "Video file detected: " + fileExtension);
            } else if (fileExtension.equals(".zip") || fileExtension.equals(".rar")) {
                extractedFileName = "extracted_archive_" + timestamp + fileExtension;
                statusText.setText("ARCHIVE PATTERN DETECTED");
                Log.d(TAG, "Archive file detected: " + fileExtension);
            } else if (fileExtension.equals(".txt")) {
                extractedFileName = "extracted_text_" + timestamp + fileExtension;
                statusText.setText("TEXT PATTERN DETECTED");
                Log.d(TAG, "Text file detected");
            } else {
                extractedFileName = "extracted_file_" + timestamp + fileExtension;
                statusText.setText("UNKNOWN FILE TYPE - OPENING WITH SYSTEM");
                Log.d(TAG, "Unknown file type: " + fileExtension);
            }
            
            // Handle media playback for video/audio files
            if (fileExtension.equals(".mp4") || fileExtension.equals(".avi") || fileExtension.equals(".3gp") || 
                fileExtension.equals(".mov") || fileExtension.equals(".mkv") || fileExtension.equals(".mp3") || 
                fileExtension.equals(".flac") || fileExtension.equals(".ogg") || fileExtension.equals(".wav") || 
                fileExtension.equals(".m4a")) {
                
                // Setup video view for media playback
                selectedImage.setVisibility(View.GONE);
                videoView.setVisibility(View.VISIBLE);
                playerControls.setVisibility(View.VISIBLE);
                
                // Save media file temporarily for playback
                File tempFile = new File(getCacheDir(), extractedFileName);
                try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                    fos.write(data);
                }

                // Update extractedFilePath so open button uses it
                extractedFilePath = tempFile.getAbsolutePath();

                videoView.setVideoPath(tempFile.getAbsolutePath());
                videoView.setOnPreparedListener(mp -> {
                    seekBar.setMax(videoView.getDuration());
                    videoView.start();
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
                    updateSeekBar();
                });
            }
            
        } catch (Exception e) {
            Log.e(TAG, "Error handling media/file: " + e.getMessage(), e);
            try {
                statusText.setText("TEXT: " + new String(data, StandardCharsets.UTF_8));
            } catch (Exception textEx) {
                statusText.setText("BINARY DATA - " + data.length + " bytes");
            }
        }
    }
    
    /**
     * Advanced media type detection
     */
    private boolean isMedia(byte[] data) {
        if (data.length < 12) return false;
        
        // Check for MP3 (ID3 tag or MPEG frame sync)
        boolean isMP3 = (data[0] == 'I' && data[1] == 'D' && data[2] == '3') ||
                       (data[0] == (byte)0xFF && (data[1] & 0xE0) == 0xE0);
        
        // Check for WAV
        boolean isWAV = data.length >= 12 && 
                       (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F' &&
                        data[8] == 'W' && data[9] == 'A' && data[10] == 'V' && data[11] == 'E');
        
        // Check for MP4/M4A
        boolean isMP4 = data.length >= 8 &&
                       (data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p');
        
        // Check for FLAC
        boolean isFLAC = data.length >= 4 &&
                        (data[0] == 'f' && data[1] == 'L' && data[2] == 'a' && data[3] == 'C');
        
        // Check for OGG
        boolean isOGG = data.length >= 4 &&
                       (data[0] == 'O' && data[1] == 'g' && data[2] == 'g' && data[3] == 'S');
        
        // Original video checks
        boolean isVideo = (data[4] == 0x66 && data[5] == 0x74) || 
                         (data[0] == (byte)0xFF && data[1] == (byte)0xFB);
        
        return isMP3 || isWAV || isMP4 || isFLAC || isOGG || isVideo;
    }
    
    /**
     * Get file extension from data magic numbers
     */
    private String getFileExtensionFromData(byte[] data) {
        if (data.length < 4) return ".bin";
        
        Log.d(TAG, "Detecting file type from " + data.length + " bytes");
        Log.d(TAG, "First 16 bytes: " + bytesToHex(data.length > 16 ? 16 : data.length, data));
        
        // Image formats
        if (data.length >= 3 && data[0] == (byte)0xFF && data[1] == (byte)0xD8 && data[2] == (byte)0xFF) {
            Log.d(TAG, "Detected: JPEG");
            return ".jpg";
        }
        if (data.length >= 8 && data[0] == (byte)0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47 && 
            data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) {
            Log.d(TAG, "Detected: PNG");
            return ".png";
        }
        if (data.length >= 6 && data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8' && 
            (data[4] == '7' || data[4] == '9') && data[5] == 'a') {
            Log.d(TAG, "Detected: GIF");
            return ".gif";
        }
        if (data.length >= 4 && data[0] == 'B' && data[1] == 'M') {
            Log.d(TAG, "Detected: BMP");
            return ".bmp";
        }
        if (data.length >= 12 && new String(data, 0, 12).startsWith("RIFF") && new String(data, 8, 4).equals("WEBP")) {
            Log.d(TAG, "Detected: WEBP");
            return ".webp";
        }
        
        // Audio formats
        if (data.length >= 3 && data[0] == (byte)0xFF && (data[1] & 0xE0) == 0xE0) {
            // MP3 has frame sync bits 0xFFF (always 1) and MPEG version bits in data[1]
            Log.d(TAG, "Detected: MP3 (frame sync)");
            return ".mp3";
        }
        if (data.length >= 3 && data[0] == 'I' && data[1] == 'D' && data[2] == '3') {
            Log.d(TAG, "Detected: MP3 (ID3 tag)");
            return ".mp3";
        }
        if (data.length >= 4 && new String(data, 0, 4).equals("fLaC")) {
            Log.d(TAG, "Detected: FLAC");
            return ".flac";
        }
        if (data.length >= 4 && new String(data, 0, 4).equals("OggS")) {
            Log.d(TAG, "Detected: OGG");
            return ".ogg";
        }
        if (data.length >= 12 && new String(data, 0, 4).equals("RIFF") && new String(data, 8, 4).equals("WAVE")) {
            Log.d(TAG, "Detected: WAV");
            return ".wav";
        }
        if (data.length >= 4 && new String(data, 0, 4).equals("M4A ")) {
            Log.d(TAG, "Detected: M4A");
            return ".m4a";
        }
        if (data.length >= 8 && new String(data, 4, 4).equals("ftyp")) {
            String ftyp = new String(data, 8, Math.min(4, data.length - 8));
            if (ftyp.equals("M4A ") || ftyp.equals("mp41") || ftyp.equals("mp42") || ftyp.equals("isom")) {
                Log.d(TAG, "Detected: M4A/MP4 Audio");
                return ".m4a";
            }
        }
        
        // Video formats
        if (data.length >= 12 && new String(data, 0, 4).equals("RIFF") && new String(data, 8, 4).equals("AVI ")) {
            Log.d(TAG, "Detected: AVI");
            return ".avi";
        }
        if (data.length >= 8 && new String(data, 4, 4).equals("ftyp")) {
            String ftyp = new String(data, 8, Math.min(4, data.length - 8));
            if (ftyp.equals("mp41") || ftyp.equals("mp42") || ftyp.equals("isom")) {
                Log.d(TAG, "Detected: MP4");
                return ".mp4";
            }
        }
        if (data.length >= 4 && new String(data, 0, 4).equals("3GP5")) {
            Log.d(TAG, "Detected: 3GP");
            return ".3gp";
        }
        if (data.length >= 4 && new String(data, 0, 4).equals("MOV")) {
            Log.d(TAG, "Detected: MOV");
            return ".mov";
        }
        if (data.length >= 4 && new String(data, 0, 4).equals("MKV")) {
            Log.d(TAG, "Detected: MKV");
            return ".mkv";
        }
        
        // Document formats
        if (data.length >= 4 && new String(data, 0, 4).equals("%PDF")) {
            Log.d(TAG, "Detected: PDF");
            return ".pdf";
        }
        if (data.length >= 8 && data[0] == 0xD0 && data[1] == 0xCF && data[2] == 0x11 && data[3] == 0xE0 && 
            data[4] == (byte)0xA1 && data[5] == (byte)0xB1 && data[6] == 0x1A && data[7] == (byte)0xE1) {
            // Microsoft Office documents (DOC, DOCX, XLS, XLSX, PPT, PPTX)
            Log.d(TAG, "Detected: Microsoft Office Document");
            return ".docx"; // Default to .docx
        }
        if (data.length >= 6 && new String(data, 0, 6).equals("{\\rtf")) {
            Log.d(TAG, "Detected: RTF");
            return ".rtf";
        }
        
        // Archive formats
        if (data.length >= 4 && (data[0] == 0x50 && data[1] == 0x4B && (data[2] == 0x03 || data[2] == 0x05 || data[2] == 0x07))) {
            // ZIP-based container; could be DOCX/PPTX/XLSX, or ZIP
            String officeExt = detectOfficeExtension(data);
            if (officeExt != null) {
                Log.d(TAG, "Detected: " + officeExt.toUpperCase().substring(1));
                return officeExt;
            }
            Log.d(TAG, "Detected: ZIP");
            return ".zip";
        }
        if (data.length >= 4 && data[0] == 'R' && data[1] == 'a' && data[2] == 'r' && data[3] == ' ') {
            Log.d(TAG, "Detected: RAR");
            return ".rar";
        }
        
        // Text formats
        if (isTextData(data)) {
            Log.d(TAG, "Detected: Text");
            return ".txt";
        }

        // Fallback detection: scan for magic bytes beyond offset 0 to cover skipped headers
        if (findPattern(data, new byte[]{'I', 'D', '3'}, 4096) >= 0 ||
            findPattern(data, new byte[]{(byte)0xFF, (byte)0xFB}, 4096) >= 0) {
            Log.d(TAG, "Detected: MP3 (scanned signature)");
            return ".mp3";
        }
        int ftypIndex = findPattern(data, "ftyp".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 4096);
        if (ftypIndex >= 0) {
            // Try to interpret container type
            if (ftypIndex + 8 < data.length) {
                String ftyp = new String(data, ftypIndex + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
                if (ftyp.equals("mp41") || ftyp.equals("mp42") || ftyp.equals("isom")) {
                    Log.d(TAG, "Detected: MP4 (scanned signature)");
                    return ".mp4";
                }
                if (ftyp.equals("M4A ")) {
                    Log.d(TAG, "Detected: M4A (scanned signature)");
                    return ".m4a";
                }
            }
            Log.d(TAG, "Detected: MP4 (ftyp present)");
            return ".mp4";
        }
        
        Log.d(TAG, "Unknown file type, defaulting to .bin");
        return ".bin";
    }

    /**
     * Find a sequence of bytes inside the data (up to maxOffset).
     */
    private int findPattern(byte[] data, byte[] pattern, int maxOffset) {
        int limit = Math.min(maxOffset, data.length - pattern.length + 1);
        for (int i = 0; i < limit; i++) {
            boolean match = true;
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    match = false;
                    break;
                }
            }
            if (match) return i;
        }
        return -1;
    }

    /**
     * Detects Office Open XML file types (DOCX, XLSX, PPTX) inside a ZIP stream.
     */
    private String detectOfficeExtension(byte[] data) {
        try (java.io.ByteArrayInputStream bis = new java.io.ByteArrayInputStream(data);
             java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(bis)) {
            java.util.zip.ZipEntry entry;
            boolean hasWord = false;
            boolean hasXl = false;
            boolean hasPpt = false;

            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("word/")) hasWord = true;
                if (name.startsWith("xl/")) hasXl = true;
                if (name.startsWith("ppt/")) hasPpt = true;
                if (hasWord || hasXl || hasPpt) break;
            }

            if (hasWord) return ".docx";
            if (hasXl) return ".xlsx";
            if (hasPpt) return ".pptx";
        } catch (Exception e) {
            Log.w(TAG, "Office detection failed: " + e.getMessage());
        }
        return null;
    }
    
    /**
     * Helper method to convert bytes to hex for debugging
     */
    private String bytesToHex(int length, byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(length, bytes.length); i++) {
            sb.append(String.format("%02x", bytes[i]));
        }
        return sb.toString();
    }
    
    /**
     * Check if data is text content
     */
    private boolean isTextData(byte[] data) {
        int textChars = 0;
        for (int i = 0; i < Math.min(100, data.length); i++) {
            byte b = data[i];
            if (b >= 32 && b <= 126) textChars++;
            else if (b == 9 || b == 10 || b == 13) textChars++; // Tab, LF, CR
        }
        return textChars > Math.min(80, data.length * 0.8);
    }
    
    /**
     * Reset all views for new content
     */
    private void resetViews() {
        if (selectedImage != null) selectedImage.setVisibility(View.GONE);
        if (videoView != null) videoView.setVisibility(View.GONE);
        if (playerControls != null) playerControls.setVisibility(View.GONE);
        if (videoView != null && videoView.isPlaying()) videoView.stopPlayback();
    }
    
    private void showExtractedContent(String fileExtension, byte[] fileData) {
        if (fileExtension.startsWith(".jpg") || fileExtension.startsWith(".png") || fileExtension.startsWith(".gif")) {
            // Show image
            selectedImage.setVisibility(View.VISIBLE);
            videoView.setVisibility(View.GONE);
            seekBar.setVisibility(View.GONE);
            btnPlayPause.setVisibility(View.GONE);
            btnBackward.setVisibility(View.GONE);
            btnForward.setVisibility(View.GONE);
            
            // Load and display the extracted image
            Bitmap extractedImage = BitmapFactory.decodeByteArray(fileData, 0, fileData.length);
            if (extractedImage != null) {
                selectedImage.setImageBitmap(extractedImage);
            }
            
        } else if (fileExtension.startsWith(".mp4") || fileExtension.startsWith(".avi") || fileExtension.startsWith(".mkv")) {
            // Show video with controls
            selectedImage.setVisibility(View.GONE);
            videoView.setVisibility(View.VISIBLE);
            seekBar.setVisibility(View.VISIBLE);
            btnPlayPause.setVisibility(View.VISIBLE);
            btnBackward.setVisibility(View.VISIBLE);
            btnForward.setVisibility(View.VISIBLE);
            
            // Save video to temporary file and play
            try {
                File videoFile = new File(extractedFilePath);
                videoView.setVideoPath(videoFile.getAbsolutePath());
                videoView.start();
                
                // Set up media controls
                setupMediaControls();
                
            } catch (Exception e) {
                Log.e(TAG, "Error setting up video: " + e.getMessage(), e);
            }
            
        } else if (fileExtension.startsWith(".mp3") || fileExtension.startsWith(".wav") || fileExtension.startsWith(".aac")) {
            // Show audio controls (simplified for audio)
            selectedImage.setVisibility(View.GONE);
            videoView.setVisibility(View.VISIBLE); // We'll use VideoView for audio too
            seekBar.setVisibility(View.VISIBLE);
            btnPlayPause.setVisibility(View.VISIBLE);
            btnBackward.setVisibility(View.GONE);
            btnForward.setVisibility(View.GONE);
            
            // For audio, we'd need a proper audio player, but VideoView can handle some audio formats
            fileNameText.setText("Audio file extracted (VideoView playback limited)");
            
        } else if (fileExtension.startsWith(".pdf") || fileExtension.startsWith(".doc") || fileExtension.startsWith(".txt")) {
            // Show document info
            selectedImage.setVisibility(View.GONE);
            videoView.setVisibility(View.GONE);
            seekBar.setVisibility(View.GONE);
            btnPlayPause.setVisibility(View.GONE);
            btnBackward.setVisibility(View.GONE);
            btnForward.setVisibility(View.GONE);
            
            fileNameText.setText("Document extracted: " + extractedFileName);
            statusText.setText("Use 'Open File' button to view with appropriate app");
        }
        
        // Enable open file button
        findViewById(R.id.btnOpenExtracted).setEnabled(true);
    }
    
    private void setupMediaControls() {
        btnPlayPause.setOnClickListener(v -> {
            if (videoView.isPlaying()) {
                videoView.pause();
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
            } else {
                videoView.start();
                btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
            }
        });
        
        btnBackward.setOnClickListener(v -> {
            int currentPosition = videoView.getCurrentPosition();
            videoView.seekTo(Math.max(0, currentPosition - 10000)); // Skip back 10 seconds
        });
        
        btnForward.setOnClickListener(v -> {
            int currentPosition = videoView.getCurrentPosition();
            videoView.seekTo(currentPosition + 10000); // Skip forward 10 seconds
        });
        
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { 
                if (u) videoView.seekTo(p); 
            }
            @Override public void onStartTrackingTouch(SeekBar s) {} 
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
    }
    
    private void updateSeekBar() {
        if (videoView != null && videoView.isPlaying()) {
            seekBar.setProgress(videoView.getCurrentPosition());
            handler.postDelayed(this::updateSeekBar, 1000);
        }
    }
    
    private String detectFileTypeFromData(byte[] data) {
        // Simple file type detection based on magic numbers
        if (data.length < 4) return ".bin";
        
        // Check for common file signatures
        if (data[0] == (byte)0xFF && data[1] == (byte)0xD8 && data[2] == (byte)0xFF) {
            return ".jpg"; // JPEG signature
        } else if (data[0] == (byte)0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47) {
            return ".png"; // PNG signature
        } else if (data[0] == (byte)0x25 && data[1] == (byte)0x50 && data[2] == (byte)0x44 && data[3] == (byte)0x5A) {
            return ".pdf"; // PDF signature
        } else if (new String(data, 0, 4).startsWith("%PDF")) {
            return ".pdf"; // PDF text signature
        } else if (new String(data, 0, 4).startsWith("RIFF") && data.length > 8) {
            return ".avi"; // AVI signature
        } else if (data.length > 12 && 
                   new String(data, 4, 4).equals("ftyp") &&
                   new String(data, 8, 4).equals("mp42")) {
            return ".mp4"; // MP4 signature
        } else if (data.length > 12 && new String(data, 0, 3).equals("ID3")) {
            return ".mp3"; // MP3 signature
        } else {
            return ".bin"; // Default to binary
        }
    }
    
    private void openExtractedFile() {
        if (extractedFileName.isEmpty()) {
            Toast.makeText(this, "No file to open", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            File extractedFile;
            if (extractedFilePath != null && !extractedFilePath.isEmpty()) {
                extractedFile = new File(extractedFilePath);
            } else {
                File tempDir = new File(getCacheDir(), "extracted");
                if (!tempDir.exists()) tempDir.mkdirs();
                extractedFile = new File(tempDir, extractedFileName);
            }

            if (!extractedFile.exists()) {
                Toast.makeText(this, "Extracted file not found", Toast.LENGTH_SHORT).show();
                return;
            }

            String mimeType = getMimeTypeFromFile(extractedFile.getName());
            mimeType = resolveMimeTypeForPlayback(extractedFile, mimeType);

            // Always show a chooser so user can pick their preferred app for playback/viewing
            Uri fileUri = FileProvider.getUriForFile(
                this,
                "com.example.stegovaultmp.fileprovider",
                extractedFile
            );

            // If no app handles the strict mime type, widen it to a general audio/video mime
            mimeType = widenMimeTypeForChooser(fileUri, mimeType);

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(fileUri, mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent chooser = Intent.createChooser(intent, "Open extracted file with");
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(chooser);

            return;

        } catch (android.content.ActivityNotFoundException e) {
            Log.e(TAG, "No app found to open file: " + e.getMessage(), e);
            Toast.makeText(this, "No application available to open this file type", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Log.e(TAG, "Error opening file: " + e.getMessage(), e);
            Toast.makeText(this, "Error opening file", Toast.LENGTH_SHORT).show();
        }
    }
    
    private String getMimeTypeFromFile(String fileName) {
        String lower = fileName.toLowerCase();

        // Use Android's built-in MIME type mapping where possible.
        String ext = android.webkit.MimeTypeMap.getFileExtensionFromUrl(fileName);
        if (ext != null && !ext.isEmpty()) {
            String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime != null && !mime.isEmpty()) {
                return mime;
            }
        }

        // Fallback manual mapping for common types not covered by MimeTypeMap
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".3gp")) return "video/3gpp";
        if (lower.endsWith(".mov")) return "video/quicktime";
        if (lower.endsWith(".avi")) return "video/x-msvideo";
        if (lower.endsWith(".mkv")) return "video/x-matroska";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".m4a")) return "audio/mp4";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (lower.endsWith(".doc")) return "application/msword";
        if (lower.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (lower.endsWith(".xls")) return "application/vnd.ms-excel";
        if (lower.endsWith(".pptx")) return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        if (lower.endsWith(".ppt")) return "application/vnd.ms-powerpoint";
        if (lower.endsWith(".txt")) return "text/plain";

        return "application/octet-stream";
    }


    /**
     * Adjust MIME type for playback when the extracted data may be a video stored with an audio-like container.
     */
    private String resolveMimeTypeForPlayback(File file, String mimeType) {
        if (mimeType == null) return "application/octet-stream";

        // Some videos are stored in MP4 containers where the file extension suggests audio (e.g., ".m4a").
        // In these cases we want to allow video players to be shown.
        if (mimeType.startsWith("audio/") && file.getName().toLowerCase().endsWith(".m4a")) {
            try {
                android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever();
                retriever.setDataSource(file.getAbsolutePath());
                String hasVideo = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
                retriever.release();

                if ("yes".equalsIgnoreCase(hasVideo)) {
                    return "video/mp4";
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to detect video tracks in m4a file: " + e.getMessage());
            }
        }

        return mimeType;
    }

    /**
     * Widen mime type for chooser if no apps are found for the strict mime.
     */
    private String widenMimeTypeForChooser(Uri fileUri, String mimeType) {
        if (mimeType == null) return "application/octet-stream";

        Intent testIntent = new Intent(Intent.ACTION_VIEW);
        testIntent.setDataAndType(fileUri, mimeType);
        testIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        if (getPackageManager().queryIntentActivities(testIntent, 0).isEmpty()) {
            if (mimeType.startsWith("audio/")) {
                return "audio/*";
            }
            if (mimeType.startsWith("video/")) {
                return "video/*";
            }
        }

        return mimeType;
    }
}
