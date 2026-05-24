package com.example.stegovaultmp.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import com.example.stegovaultmp.ui.AuditLogActivity;
import com.example.stegovaultmp.utils.AuditLogger;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.FileProvider;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CardScannerActivity extends AppCompatActivity {

    private static final String CARD_FOLDER = "card_ids";
    private static final String META_SUFFIX = ".meta.enc";
    private static final String IMAGE_SUFFIX = ".png.enc";
    private static final SimpleDateFormat FILE_NAME_FORMAT = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);

    private CryptoManager cryptoManager;
    private ActivityResultLauncher<Uri> cameraLauncher;
    private ActivityResultLauncher<String[]> importImageLauncher;
    private Uri tempPhotoUri;
    private String pendingCustomName = null;
    private EditText etSearch;
    private TextView tvStatus;
    private ListView listCards;
    private Button btnCapture;
    private Button btnImport;
    private Button btnSearch;
    private ArrayAdapter<CardRecord> cardsAdapter;
    private List<CardRecord> cards;
    private TextRecognizer textRecognizer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_card_scanner);

        CryptoManager.initializeContext(this);
        try {
            cryptoManager = new CryptoManager();
        } catch (Exception e) {
            Toast.makeText(this, "Encryption unavailable: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Card / ID Scanner");
        }

        etSearch = findViewById(R.id.etSearch);
        tvStatus = findViewById(R.id.tvStatus);
        listCards = findViewById(R.id.listCards);
        btnCapture = findViewById(R.id.btnCaptureCard);
        btnImport = findViewById(R.id.btnImportCard);
        btnSearch = findViewById(R.id.btnSearch);

        cards = new ArrayList<>();
        cardsAdapter = new ArrayAdapter<CardRecord>(this, android.R.layout.simple_list_item_2, android.R.id.text1, cards) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                TextView title = view.findViewById(android.R.id.text1);
                TextView subtitle = view.findViewById(android.R.id.text2);
                CardRecord record = getItem(position);
                if (record != null) {
                    title.setText(record.name);
                    title.setTextColor(0xFFFFFFFF);
                    subtitle.setText(record.category + " • " + record.displayId());
                    subtitle.setTextColor(0xFFAAAAAA);
                }
                return view;
            }
        };
        listCards.setAdapter(cardsAdapter);

        btnCapture.setOnClickListener(v -> {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                androidx.core.app.ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.CAMERA}, 101);
            } else {
                launchCamera();
            }
        });
        btnImport.setOnClickListener(v -> importImageLauncher.launch(new String[]{"image/*"}));
        btnSearch.setOnClickListener(v -> loadCards(etSearch.getText().toString().trim()));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                loadCards(s.toString().trim());
            }
        });

        listCards.setOnItemClickListener((parent, view, position, id) -> showCardPreview(cards.get(position)));
        listCards.setOnItemLongClickListener((parent, view, position, id) -> {
            confirmDeleteCard(cards.get(position));
            return true;
        });

        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                success -> {
                    if (success && tempPhotoUri != null) {
                        promptForNameAndProcess(tempPhotoUri);
                    } else {
                        Toast.makeText(this, "Camera capture failed", Toast.LENGTH_SHORT).show();
                    }
                });

        importImageLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null) {
                        promptForNameAndProcess(uri);
                    }
                });

        loadCards("");
        AuditLogger.log(
                this,
                "A card has been scanned and saved"
        );
    }

    private void setStatus(String status) {
        if (tvStatus != null) {
            tvStatus.setText(status);
        }
    }

    private void launchCamera() {
        try {
            File photoFile = File.createTempFile("scan_", ".jpg", getCacheDir());
            tempPhotoUri = FileProvider.getUriForFile(this, "com.example.stegovaultmp.fileprovider", photoFile);
            cameraLauncher.launch(tempPhotoUri);
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, "Failed to create temp file", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101 && grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            launchCamera();
        }
    }

    private void promptForNameAndProcess(Uri uri) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Name your document");
        final EditText input = new EditText(this);
        input.setHint("e.g. Driver's License");
        builder.setView(input);
        builder.setPositiveButton("Process", (dialog, which) -> {
            pendingCustomName = input.getText().toString().trim();
            loadImportedImage(uri);
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private void loadImportedImage(Uri uri) {
        setStatus("Loading image...");
        new Thread(() -> {
            try {
                InputStream inputStream = getContentResolver().openInputStream(uri);
                if (inputStream == null) throw new Exception("Unable to open image");
                Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
                inputStream.close();
                if (bitmap == null) throw new Exception("Unable to decode image");
                runOnUiThread(() -> processCapturedBitmap(bitmap));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void processCapturedBitmap(Bitmap bitmap) {
        setStatus("Saving document...");
        new Thread(() -> {
            try {
                CardRecord record = new CardRecord();
                record.name = (pendingCustomName != null && !pendingCustomName.isEmpty()) ? pendingCustomName : "Unnamed Document";
                pendingCustomName = null;
                record.category = "Image";
                record.idNumber = "";
                record.expiryDate = "";
                record.rawText = "";

                String baseName = FILE_NAME_FORMAT.format(new Date());
                record.imageFileName = baseName + IMAGE_SUFFIX;
                record.metaFileName = baseName + META_SUFFIX;

                saveCardFiles(record, bitmap);
            } catch (Exception e) {
                runOnUiThread(() -> {
                    setStatus("Document save failed");
                    Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private Bitmap autoCropAndEnhance(Bitmap bitmap) {
        Bitmap scaled = scaleBitmap(bitmap, 1200);
        Bitmap cropped = cropDocumentArea(scaled);
        return enhanceBitmap(cropped);
    }

    private Bitmap scaleBitmap(Bitmap src, int maxSize) {
        if (src == null) return null;
        int width = src.getWidth();
        int height = src.getHeight();
        if (width <= maxSize && height <= maxSize) return src;
        float ratio = Math.min((float) maxSize / width, (float) maxSize / height);
        return Bitmap.createScaledBitmap(src, Math.round(width * ratio), Math.round(height * ratio), true);
    }

    private Bitmap cropDocumentArea(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int threshold = 240;
        int top = 0;
        int bottom = height - 1;
        int left = 0;
        int right = width - 1;

        int[] rowPixels = new int[width];
        for (int y = 0; y < height; y++) {
            bitmap.getPixels(rowPixels, 0, width, 0, y, width, 1);
            int dark = 0;
            for (int x = 0; x < width; x++) {
                if (isDarkPixel(rowPixels[x], threshold)) dark++;
            }
            if (dark > width * 0.02) {
                top = y;
                break;
            }
        }

        for (int y = height - 1; y >= 0; y--) {
            bitmap.getPixels(rowPixels, 0, width, 0, y, width, 1);
            int dark = 0;
            for (int x = 0; x < width; x++) {
                if (isDarkPixel(rowPixels[x], threshold)) dark++;
            }
            if (dark > width * 0.02) {
                bottom = y;
                break;
            }
        }

        int[] colPixels = new int[height];
        for (int x = 0; x < width; x++) {
            bitmap.getPixels(colPixels, 0, 1, x, 0, 1, height);
            int dark = 0;
            for (int y = 0; y < height; y++) {
                if (isDarkPixel(colPixels[y], threshold)) dark++;
            }
            if (dark > height * 0.02) {
                left = x;
                break;
            }
        }

        for (int x = width - 1; x >= 0; x--) {
            bitmap.getPixels(colPixels, 0, 1, x, 0, 1, height);
            int dark = 0;
            for (int y = 0; y < height; y++) {
                if (isDarkPixel(colPixels[y], threshold)) dark++;
            }
            if (dark > height * 0.02) {
                right = x;
                break;
            }
        }

        if (right - left < width * 0.4 || bottom - top < height * 0.4) {
            return bitmap;
        }

        left = Math.max(0, left - 20);
        right = Math.min(width - 1, right + 20);
        top = Math.max(0, top - 20);
        bottom = Math.min(height - 1, bottom + 20);

        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top);
    }

    private boolean isDarkPixel(int color, int threshold) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        return r < threshold || g < threshold || b < threshold;
    }

    private Bitmap enhanceBitmap(Bitmap bitmap) {
        if (bitmap == null) return null;
        Bitmap enhanced = bitmap.copy(Bitmap.Config.ARGB_8888, true);
        int width = enhanced.getWidth();
        int height = enhanced.getHeight();
        int[] pixels = new int[width * height];
        enhanced.getPixels(pixels, 0, width, 0, 0, width, height);
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            int r = Color.red(color);
            int g = Color.green(color);
            int b = Color.blue(color);
            int gray = (r + g + b) / 3;
            gray = adjustContrast(gray, 1.2f);
            gray = Math.min(255, Math.max(0, gray + 10));
            pixels[i] = Color.argb(Color.alpha(color), gray, gray, gray);
        }
        enhanced.setPixels(pixels, 0, width, 0, 0, width, height);
        return enhanced;
    }

    private int adjustContrast(int value, float contrast) {
        float factor = (259 * (contrast + 255)) / (255 * (259 - contrast));
        return Math.round(factor * (value - 128) + 128);
    }

    private void runOcr(Bitmap documentBitmap) {
        try {
            InputImage image = InputImage.fromBitmap(documentBitmap, 0);
            textRecognizer.process(image)
                    .addOnSuccessListener(text -> handleRecognizedText(text, documentBitmap))
                    .addOnFailureListener(e -> {
                        setStatus("OCR failed");
                        Toast.makeText(this, "OCR failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
        } catch (Exception e) {
            setStatus("OCR initialization failed");
            Toast.makeText(this, "OCR error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void handleRecognizedText(Text visionText, Bitmap documentBitmap) {
        String rawText = visionText.getText();
        CardRecord record = extractCardData(rawText);
        if (pendingCustomName != null && !pendingCustomName.isEmpty()) {
            record.name = pendingCustomName;
        }
        pendingCustomName = null;
        String baseName = FILE_NAME_FORMAT.format(new Date());
        record.imageFileName = baseName + IMAGE_SUFFIX;
        record.metaFileName = baseName + META_SUFFIX;
        saveCardFiles(record, documentBitmap);
    }

    private CardRecord extractCardData(String rawText) {
        String content = TextUtils.isEmpty(rawText) ? "" : rawText.trim();
        CardRecord record = new CardRecord();
        record.rawText = content;
        record.category = categorizeDocument(content);
        record.name = extractName(content);
        record.idNumber = extractId(content);
        record.expiryDate = extractExpiry(content);
        if (TextUtils.isEmpty(record.name)) record.name = "Unknown Document";
        return record;
    }

    private String categorizeDocument(String text) {
        String upper = TextUtils.isEmpty(text) ? "" : text.toUpperCase(Locale.US);
        if (upper.contains("PASSPORT")) return "Passport";
        if (upper.contains("AADHAAR") || upper.contains("AADHAR")) return "Aadhaar";
        if (upper.contains("DRIVING LICENSE") || upper.contains("DRIVER LICENSE") || upper.contains("LICENSE")) return "License";
        if (upper.contains("PAN")) return "PAN";
        return "ID Document";
    }

    private String extractName(String text) {
        if (TextUtils.isEmpty(text)) return "";
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String normal = line.trim();
            if (normal.isEmpty()) continue;
            String lower = normal.toLowerCase(Locale.US);
            if (lower.contains("name") || lower.contains("surname") || lower.contains("given name") || lower.contains("full name")) {
                return stripLabel(normal);
            }
        }
        for (String line : lines) {
            String normal = line.trim();
            if (normal.isEmpty()) continue;
            if (isDocumentTitle(normal)) continue;
            return stripLabel(normal);
        }
        return "";
    }

    private boolean isDocumentTitle(String line) {
        String upper = line.toUpperCase(Locale.US);
        return upper.contains("IDENTITY") || upper.contains("DRIVING") || upper.contains("LICENSE") || upper.contains("PASSPORT") || upper.contains("AADHAAR") || upper.contains("GOVT") || upper.contains("REPUBLIC") || upper.contains("INDIA");
    }

    private String stripLabel(String value) {
        return value.replaceFirst("(?i)^(name|full name|given name|surname|name of holder|applicant)[:\\-\\s]*", "").trim();
    }

    private String extractId(String text) {
        if (TextUtils.isEmpty(text)) return "";
        String exact = extractField(text, "ID");
        if (!TextUtils.isEmpty(exact)) return exact;
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String lower = line.toLowerCase(Locale.US);
            if (lower.contains("id") || lower.contains("no") || lower.contains("number") || lower.contains("aadhar") || lower.contains("passport") || lower.contains("pan") || lower.contains("license")) {
                String candidate = findIdFromLine(line);
                if (!TextUtils.isEmpty(candidate)) return candidate;
            }
        }
        return findIdFromLine(text);
    }

    private String findIdFromLine(String text) {
        if (TextUtils.isEmpty(text)) return "";
        String upper = text.toUpperCase(Locale.US);
        Pattern[] patterns = new Pattern[]{
                Pattern.compile("\\b\\d{12}\\b"),
                Pattern.compile("\\b[A-Z]{5}\\d{4}[A-Z]\\b"),
                Pattern.compile("\\b[A-Z]{2}\\d{7}\\b"),
                Pattern.compile("\\b[A-Z0-9]{4}[- ]?[A-Z0-9]{4}[- ]?[A-Z0-9]{4}\\b"),
                Pattern.compile("\\b\\d{9,15}\\b")
        };
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(upper);
            if (matcher.find()) {
                return matcher.group().trim();
            }
        }
        return "";
    }

    private String extractField(String text, String field) {
        if (TextUtils.isEmpty(text)) return "";
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String normalized = line.trim();
            if (TextUtils.isEmpty(normalized)) continue;
            String lower = normalized.toLowerCase(Locale.US);
            if (lower.contains(field.toLowerCase(Locale.US))) {
                Pattern pattern = Pattern.compile(field + "\\s*[:\\-]?\\s*(.+)$", Pattern.CASE_INSENSITIVE);
                Matcher matcher = pattern.matcher(normalized);
                if (matcher.find()) {
                    return matcher.group(1).trim();
                }
            }
        }
        return "";
    }

    private String extractExpiry(String text) {
        if (TextUtils.isEmpty(text)) return "";
        Pattern pattern = Pattern.compile("\\b(0[1-9]|1[0-2])[-/](19|20)\\d{2}\\b");
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) return matcher.group().trim();
        pattern = Pattern.compile("\\b(\\d{2})\\s(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)\\s(19|20)\\d{2}\\b", Pattern.CASE_INSENSITIVE);
        matcher = pattern.matcher(text);
        if (matcher.find()) return matcher.group().trim();
        return "";
    }

    private void saveCardFiles(CardRecord record, Bitmap documentBitmap) {
        if (documentBitmap == null) {
            setStatus("No image to save");
            return;
        }
        new Thread(() -> {
            try {
                File folder = new File(getFilesDir(), CARD_FOLDER);
                if (!folder.exists()) folder.mkdirs();

                byte[] imageBytes = bitmapToPng(documentBitmap);
                CryptoManager.EncryptedData imageEncrypted = cryptoManager.encryptBytes(imageBytes);
                byte[] imageCombined = new byte[imageEncrypted.iv.length + imageEncrypted.cipherText.length];
                System.arraycopy(imageEncrypted.iv, 0, imageCombined, 0, imageEncrypted.iv.length);
                System.arraycopy(imageEncrypted.cipherText, 0, imageCombined, imageEncrypted.iv.length, imageEncrypted.cipherText.length);

                File imageFile = new File(folder, record.imageFileName);
                FileOutputStream imageOut = new FileOutputStream(imageFile);
                imageOut.write(imageCombined);
                imageOut.close();

                JSONObject meta = new JSONObject();
                meta.put("name", record.name);
                meta.put("idNumber", record.idNumber);
                meta.put("expiryDate", record.expiryDate);
                meta.put("category", record.category);
                meta.put("rawText", record.rawText);
                meta.put("imageFileName", record.imageFileName);

                String metaEncrypted = cryptoManager.encrypt(meta.toString());
                File metaFile = new File(folder, record.metaFileName);
                FileOutputStream metaOut = new FileOutputStream(metaFile);
                metaOut.write(metaEncrypted.getBytes(StandardCharsets.ISO_8859_1));
                metaOut.close();

                runOnUiThread(() -> {
                    cards.add(0, record);
                    cardsAdapter.notifyDataSetChanged();
                    setStatus("Saved " + record.category + " securely");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    setStatus("Save failed");
                    Toast.makeText(this, "Unable to save scan: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private byte[] bitmapToPng(Bitmap bitmap) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 90, baos);
        return baos.toByteArray();
    }

    private void loadCards(String query) {
        setStatus("Loading saved scans...");
        new Thread(() -> {
            List<CardRecord> loaded = new ArrayList<>();
            File folder = new File(getFilesDir(), CARD_FOLDER);
            if (folder.exists() && folder.isDirectory()) {
                File[] files = folder.listFiles((dir, name) -> name.endsWith(META_SUFFIX));
                if (files != null) {
                    for (File metaFile : files) {
                        try {
                            CardRecord record = loadCardRecord(metaFile);
                            if (record != null && matchesQuery(record, query)) {
                                loaded.add(record);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            Collections.sort(loaded, (a, b) -> b.metaFileName.compareTo(a.metaFileName));
            runOnUiThread(() -> {
                cards.clear();
                cards.addAll(loaded);
                cardsAdapter.notifyDataSetChanged();
                setStatus(cards.size() + " saved scans");
            });
        }).start();
    }

    private boolean matchesQuery(CardRecord record, String query) {
        if (TextUtils.isEmpty(query)) return true;
        String lower = query.toLowerCase(Locale.US);
        return record.name.toLowerCase(Locale.US).contains(lower)
                || record.idNumber.toLowerCase(Locale.US).contains(lower)
                || record.category.toLowerCase(Locale.US).contains(lower)
                || record.rawText.toLowerCase(Locale.US).contains(lower);
    }

    private CardRecord loadCardRecord(File metaFile) throws Exception {
        FileInputStream fis = new FileInputStream(metaFile);
        byte[] bytes = readAllBytes(fis);
        fis.close();
        String decrypted = cryptoManager.decrypt(new String(bytes, StandardCharsets.ISO_8859_1));
        JSONObject json = new JSONObject(decrypted);
        CardRecord record = new CardRecord();
        record.name = json.optString("name", "Unknown");
        record.idNumber = json.optString("idNumber", "");
        record.expiryDate = json.optString("expiryDate", "");
        record.category = json.optString("category", "ID Document");
        record.rawText = json.optString("rawText", "");
        record.imageFileName = json.optString("imageFileName", "");
        record.metaFileName = metaFile.getName();
        return record;
    }

    private void showCardPreview(CardRecord record) {
        setStatus("Opening preview...");
        new Thread(() -> {
            try {
                File folder = new File(getFilesDir(), CARD_FOLDER);
                File imageFile = new File(folder, record.imageFileName);
                if (!imageFile.exists()) throw new Exception("Image file missing");
                byte[] bytes = readAllBytes(new FileInputStream(imageFile));
                byte[] iv = new byte[12];
                System.arraycopy(bytes, 0, iv, 0, 12);
                byte[] cipher = new byte[bytes.length - 12];
                System.arraycopy(bytes, 12, cipher, 0, cipher.length);
                byte[] decrypted = cryptoManager.decryptBytes(cipher, iv);
                Bitmap bitmap = BitmapFactory.decodeByteArray(decrypted, 0, decrypted.length);
                runOnUiThread(() -> showPreviewDialog(record, bitmap));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Preview failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void showPreviewDialog(CardRecord record, Bitmap bitmap) {
        if (bitmap == null) {
            Toast.makeText(this, "Preview image not available", Toast.LENGTH_LONG).show();
            return;
        }
        ImageView imageView = new ImageView(this);
        imageView.setImageBitmap(bitmap);
        imageView.setAdjustViewBounds(true);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.addView(imageView);

        new AlertDialog.Builder(this)
                .setTitle("Preview: " + record.name)
                .setView(container)
                .setPositiveButton("Close", null)
                .show();
    }

    private void shareCardImage(Bitmap bitmap, String name) {
        try {
            File temp = new File(getCacheDir(), "share_card.png");
            FileOutputStream fos = new FileOutputStream(temp);
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos);
            fos.close();
            Uri uri = FileProvider.getUriForFile(this, "com.example.stegovaultmp.fileprovider", temp);
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("image/png");
            shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Secure card scan: " + name);
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(shareIntent, "Share secure card"));
        } catch (Exception e) {
            Toast.makeText(this, "Share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void confirmDeleteCard(CardRecord record) {
        new AlertDialog.Builder(this)
                .setTitle("Delete saved scan?")
                .setMessage(record.name + "\n" + record.idNumber)
                .setPositiveButton("Delete", (dialog, which) -> {
                    deleteCardFiles(record);
                    loadCards(etSearch.getText().toString().trim());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteCardFiles(CardRecord record) {
        File folder = new File(getFilesDir(), CARD_FOLDER);
        File metaFile = new File(folder, record.metaFileName);
        File imageFile = new File(folder, record.imageFileName);
        if (metaFile.exists()) metaFile.delete();
        if (imageFile.exists()) imageFile.delete();
        Toast.makeText(this, "Deleted saved scan", Toast.LENGTH_SHORT).show();
    }

    private byte[] readAllBytes(InputStream inputStream) throws Exception {
        byte[] buffer = new byte[8192];
        int bytesRead;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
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

    private static class CardRecord {
        String name = "Unknown";
        String idNumber = "";
        String expiryDate = "";
        String category = "ID Document";
        String rawText = "";
        String imageFileName = "";
        String metaFileName = "";

        String displayId() {
            return TextUtils.isEmpty(idNumber) ? "no ID" : idNumber;
        }

        @Override
        public String toString() {
            return name;
        }
    }
}
