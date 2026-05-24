package com.example.stegovaultmp.utils;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * AuditLogger
 *
 * Central logging system for:
 * - Swarm events
 * - Security events
 * - Failover events
 * - General app audit trail
 */
public class AuditLogger {

    private static final String FILE_NAME = "audit_log.txt";

    private static final long MAX_SIZE = 2 * 1024 * 1024; // 2MB cap

    private AuditLogger() {
    }

    // =========================================================
    // ORIGINAL METHOD (KEEP FOR BACKWARD COMPATIBILITY)
    // =========================================================
    public static void log(Context context, String message) {

        writeLog(context, "GENERAL", message);
    }

    // =========================================================
    // NEW SWARM COMPATIBLE METHOD
    // =========================================================
    public static void logEvent(
            Context context,
            String category,
            String message
    ) {

        String formatted =
                "[" + category + "] " + message;

        writeLog(context, category, formatted);
    }

    // =========================================================
    // CORE WRITER
    // =========================================================
    private static synchronized void writeLog(
            Context context,
            String category,
            String message
    ) {

        try {

            if (context == null) return;

            File logFile =
                    new File(
                            context.getFilesDir(),
                            FILE_NAME
                    );

            rotateIfNeeded(logFile);

            String time =
                    new SimpleDateFormat(
                            "yyyy-MM-dd HH:mm:ss",
                            Locale.getDefault()
                    ).format(new Date());

            try (FileWriter writer =
                         new FileWriter(logFile, true);
                 PrintWriter out =
                         new PrintWriter(writer)
            ) {

                out.append(time)
                        .append(" ")
                        .append(message == null ? "" : message)
                        .append("\n");
            }

        } catch (Exception ignored) {
        }
    }

    // =========================================================
    // LOG ROTATION (PREVENT FILE OVERFLOW)
    // =========================================================
    private static void rotateIfNeeded(File file) {

        try {

            if (file.exists() && file.length() > MAX_SIZE) {

                File backup =
                        new File(
                                file.getParent(),
                                "audit_log_backup.txt"
                        );

                // move old log
                if (backup.exists()) {
                    backup.delete();
                }

                file.renameTo(backup);

                file.delete();
                file.createNewFile();
            }

        } catch (Exception ignored) {
        }
    }

    // =========================================================
    // SWARM SPECIFIC SHORTCUT METHODS (OPTIONAL BUT USEFUL)
    // =========================================================

    public static void swarm(Context context, String message) {
        logEvent(context, "SWARM", message);
    }

    public static void failover(Context context, String message) {
        logEvent(context, "FAILOVER", message);
    }

    public static void security(Context context, String message) {
        logEvent(context, "SECURITY", message);
    }

    public static void migration(Context context, String message) {
        logEvent(context, "MIGRATION", message);
    }

    public static void heartbeat(Context context, String message) {
        logEvent(context, "HEARTBEAT", message);
    }
}