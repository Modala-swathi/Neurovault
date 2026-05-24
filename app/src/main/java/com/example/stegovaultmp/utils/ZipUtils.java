package com.example.stegovaultmp.utils;

import android.content.Context;
import android.util.Base64;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ZipUtils {

    // 🔥 UPDATED: sessionId added
    public static File createShareBundle(
            Context context,
            File stegoFile,
            String originalName,
            byte[] iv,
            byte[] aesKey,
            String tag   // 🔥 ADDED PARAM
    ) throws IOException {

        File zipOut = new File(context.getCacheDir(),
                "share_bundle_" + tag + "_" + System.currentTimeMillis() + ".zip");

        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipOut))) {
            String entryName = stegoFile.getName();
            ZipEntry fileEntry = new ZipEntry(entryName);
            zos.putNextEntry(fileEntry);
            try (FileInputStream fis = new FileInputStream(stegoFile)) {
                byte[] buffer = new byte[4096];
                int len;
                while ((len = fis.read(buffer)) != -1) {
                    zos.write(buffer, 0, len);
                }
            }
            zos.closeEntry();

            JSONObject meta = new JSONObject();

            try {
                String safeName = originalName == null ? "unknown_file" : originalName;
                meta.put("name", safeName);
                meta.put("originalName", safeName);
                meta.put("iv", Base64.encodeToString(iv == null ? new byte[0] : iv, Base64.NO_WRAP));
                meta.put("key", Base64.encodeToString(aesKey == null ? new byte[0] : aesKey, Base64.NO_WRAP));
            } catch (Exception ignored) {
                // Keep the bundle creation resilient; receiver validates required fields.
            }

            ZipEntry metaEntry = new ZipEntry("metadata.json");
            zos.putNextEntry(metaEntry);
            try {
                zos.write(meta.toString(2).getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                zos.write(meta.toString().getBytes(StandardCharsets.UTF_8));
            }
            zos.closeEntry();
        }

        return zipOut;
    }

    /**
     * Legacy zip method (unchanged)
     */
    public static File zipFile(Context context, File inputFile) throws IOException {

        File zipFile = new File(
                context.getCacheDir(),
                inputFile.getName() + ".zip"
        );

        try (
                FileInputStream fis = new FileInputStream(inputFile);
                FileOutputStream fos = new FileOutputStream(zipFile);
                ZipOutputStream zos = new ZipOutputStream(fos)
        ) {

            ZipEntry zipEntry = new ZipEntry(inputFile.getName());
            zos.putNextEntry(zipEntry);

            byte[] buffer = new byte[1024];
            int length;

            while ((length = fis.read(buffer)) > 0) {
                zos.write(buffer, 0, length);
            }

            zos.closeEntry();
        }

        return zipFile;
    }
}