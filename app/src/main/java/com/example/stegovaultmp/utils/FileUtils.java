package com.example.stegovaultmp.utils;

import android.content.Context;
import android.net.Uri;
import androidx.core.content.FileProvider;

import java.io.File;

public class FileUtils {

    /**
     * Converts a File into a content Uri using FileProvider
     * Required for secure sharing
     */
    public static Uri getUriForFile(Context context, File file) {
        return FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                file
        );
    }

    /**
     * Deletes a file safely (used for temp ZIP cleanup)
     */
    public static void deleteIfExists(File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
