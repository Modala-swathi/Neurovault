package com.example.stegovaultmp.security;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import com.example.stegovaultmp.model.SwarmNode;
import com.example.stegovaultmp.utils.AuditLogger;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * SecureMigrationManager
 *
 * Handles:
 * - Secure encrypted file transfer
 * - AES-GCM encryption
 * - Integrity verification
 * - Swarm replication
 */
public class SecureMigrationManager {

    private static final String TAG =
            "SecureMigrationManager";

    // Singleton
    private static SecureMigrationManager instance;

    private final Context context;

    // Migration port
    private static final int MIGRATION_PORT = 56565;

    // AES settings
    private static final int AES_KEY_SIZE = 256;
    private static final int GCM_TAG_LENGTH = 128;

    /**
     * Constructor
     */
    private SecureMigrationManager(Context context) {

        this.context =
                context.getApplicationContext();
    }

    /**
     * Singleton access
     */
    public static synchronized SecureMigrationManager
    getInstance(Context context) {

        if (instance == null) {

            instance =
                    new SecureMigrationManager(context);
        }

        return instance;
    }

    // =========================================================
    // MAIN TRANSFER METHOD
    // =========================================================

    /**
     * Securely transfers encrypted file
     */
    public void transferEncryptedFile(
            File file,
            SwarmNode targetNode
    ) {

        new Thread(() -> {

            Socket socket = null;

            try {

                Log.d(TAG,
                        "Starting secure migration: "
                                + file.getName());

                AuditLogger.logEvent(
                        context,
                        "MIGRATION",
                        "Starting migration: "
                                + file.getName()
                );

                // STEP 1
                // Read file
                byte[] fileBytes =
                        readFile(file);

                if (fileBytes == null) {

                    Log.e(TAG,
                            "Failed reading file");

                    return;
                }

                // STEP 2
                // Generate integrity hash
                String originalHash =
                        generateSHA256(fileBytes);

                // STEP 3
                // Generate AES session key
                SecretKey aesKey =
                        generateAESKey();

                // STEP 4
                // Encrypt file
                EncryptedPayload payload =
                        encryptData(
                                fileBytes,
                                aesKey
                        );

                // STEP 5
                // Create JSON metadata
                JSONObject metadata =
                        new JSONObject();

                metadata.put(
                        "fileName",
                        file.getName()
                );

                metadata.put(
                        "fileSize",
                        file.length()
                );

                metadata.put(
                        "hash",
                        originalHash
                );

                metadata.put(
                        "timestamp",
                        System.currentTimeMillis()
                );

                // STEP 6
                // Open socket
                socket = new Socket();

                socket.connect(
                        new InetSocketAddress(
                                targetNode.getIpAddress(),
                                MIGRATION_PORT
                        ),
                        10000
                );

                DataOutputStream dos =
                        new DataOutputStream(
                                socket.getOutputStream()
                        );

                // STEP 7
                // Send metadata
                dos.writeUTF(
                        metadata.toString()
                );

                // STEP 8
                // Send IV
                dos.writeInt(
                        payload.iv.length
                );

                dos.write(payload.iv);

                // STEP 9
                // Send encrypted data
                dos.writeInt(
                        payload.encryptedData.length
                );

                dos.write(
                        payload.encryptedData
                );

                // STEP 10
                // Send AES key (demo only)
                byte[] keyBytes =
                        aesKey.getEncoded();

                dos.writeInt(
                        keyBytes.length
                );

                dos.write(keyBytes);

                dos.flush();

                Log.d(TAG,
                        "Secure migration completed");

                AuditLogger.logEvent(
                        context,
                        "MIGRATION",
                        "Migration success: "
                                + file.getName()
                );

            } catch (Exception e) {

                Log.e(TAG,
                        "Migration failed",
                        e);

                AuditLogger.logEvent(
                        context,
                        "MIGRATION",
                        "Migration failed: "
                                + e.getMessage()
                );

            } finally {

                try {

                    if (socket != null) {
                        socket.close();
                    }

                } catch (Exception ignored) {
                }
            }

        }).start();
    }

    // =========================================================
    // FILE READER
    // =========================================================

    /**
     * Reads file into byte array
     */
    private byte[] readFile(File file) {

        try {

            FileInputStream fis =
                    new FileInputStream(file);

            ByteArrayOutputStream bos =
                    new ByteArrayOutputStream();

            byte[] buffer =
                    new byte[4096];

            int read;

            while ((read = fis.read(buffer)) != -1) {

                bos.write(buffer, 0, read);
            }

            fis.close();

            return bos.toByteArray();

        } catch (Exception e) {

            Log.e(TAG,
                    "File read error",
                    e);

            return null;
        }
    }

    // =========================================================
    // AES KEY GENERATION
    // =========================================================

    /**
     * Generates AES-256 key
     */
    private SecretKey generateAESKey()
            throws Exception {

        KeyGenerator generator =
                KeyGenerator.getInstance("AES");

        generator.init(AES_KEY_SIZE);

        return generator.generateKey();
    }

    // =========================================================
    // AES-GCM ENCRYPTION
    // =========================================================

    /**
     * Encrypts data using AES-GCM
     */
    private EncryptedPayload encryptData(
            byte[] data,
            SecretKey key
    ) throws Exception {

        Cipher cipher =
                Cipher.getInstance(
                        "AES/GCM/NoPadding"
                );

        byte[] iv = new byte[12];

        SecureRandom secureRandom =
                new SecureRandom();

        secureRandom.nextBytes(iv);

        GCMParameterSpec spec =
                new GCMParameterSpec(
                        GCM_TAG_LENGTH,
                        iv
                );

        cipher.init(
                Cipher.ENCRYPT_MODE,
                key,
                spec
        );

        byte[] encrypted =
                cipher.doFinal(data);

        return new EncryptedPayload(
                encrypted,
                iv
        );
    }

    // =========================================================
    // SHA-256 INTEGRITY
    // =========================================================

    /**
     * Generates SHA-256 hash
     */
    public String generateSHA256(
            byte[] data
    ) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance(
                            "SHA-256"
                    );

            byte[] hash =
                    digest.digest(data);

            return Base64.encodeToString(
                    hash,
                    Base64.NO_WRAP
            );

        } catch (Exception e) {

            Log.e(TAG,
                    "SHA-256 failed",
                    e);

            return "";
        }
    }

    // =========================================================
    // HASH VERIFICATION
    // =========================================================

    /**
     * Verifies integrity
     */
    public boolean verifyIntegrity(
            byte[] originalData,
            byte[] receivedData
    ) {

        try {

            String originalHash =
                    generateSHA256(originalData);

            String receivedHash =
                    generateSHA256(receivedData);

            boolean valid =
                    originalHash.equals(
                            receivedHash
                    );

            Log.d(TAG,
                    "Integrity check: "
                            + valid);

            AuditLogger.logEvent(
                    context,
                    "MIGRATION",
                    "Integrity verification: "
                            + valid
            );

            return valid;

        } catch (Exception e) {

            Log.e(TAG,
                    "Integrity verification failed",
                    e);

            return false;
        }
    }

    // =========================================================
    // PAYLOAD CLASS
    // =========================================================

    /**
     * Internal encrypted payload model
     */
    private static class EncryptedPayload {

        byte[] encryptedData;

        byte[] iv;

        EncryptedPayload(
                byte[] encryptedData,
                byte[] iv
        ) {

            this.encryptedData =
                    encryptedData;

            this.iv = iv;
        }
    }
}