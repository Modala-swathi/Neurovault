package com.example.stegovaultmp.database;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import java.util.ArrayList;
import java.util.List;

@Entity(tableName = "files")
public class FileItem {
    @PrimaryKey(autoGenerate = true)
    public int id;

    public String fileName;
    public String filePath;        // Path to ENCRYPTED file
    public String iv;              // 🔑 IV for decryption (Base64 encoded)
    public long fileSize;
    public long dateAdded;
    public boolean isDecoy;
    public String fileType;
    @NonNull
    @ColumnInfo(defaultValue = "''")
    public String statusTag = "";

    @ColumnInfo(defaultValue = "0")
    public boolean isSharded = false;

    @Ignore
    public FileItem(String fileName, String filePath, String iv, long fileSize, boolean isDecoy, String fileType) {
        this(fileName, filePath, iv, fileSize, isDecoy, fileType, "");
    }

    public FileItem(String fileName, String filePath, String iv, long fileSize, boolean isDecoy, String fileType, String statusTag) {
        this.fileName = fileName;
        this.filePath = filePath;
        this.iv = iv;
        this.fileSize = fileSize;
        this.isDecoy = isDecoy;
        this.fileType = fileType;
        this.statusTag = statusTag == null ? "" : statusTag;
        this.dateAdded = System.currentTimeMillis();
    }

    // Getters for display
    public String getDisplaySize() {
        if (fileSize < 1024) return fileSize + " B";
        else if (fileSize < 1024 * 1024) return (fileSize / 1024) + " KB";
        else return (fileSize / (1024 * 1024)) + " MB";
    }

    public String getDisplayDate() {
        return android.text.format.DateFormat.format("MMM dd, yyyy", new java.util.Date(dateAdded)).toString();
    }

    public List<String> getStatusTags() {
        List<String> tags = new ArrayList<>();
        if (statusTag == null || statusTag.trim().isEmpty()) {
            return tags;
        }
        String[] parts = statusTag.split(",");
        for (String part : parts) {
            String cleaned = part.trim();
            if (!cleaned.isEmpty()) {
                tags.add(cleaned);
            }
        }
        return tags;
    }

    public boolean hasStatusTag(String tag) {
        if (tag == null || tag.trim().isEmpty()) {
            return false;
        }
        for (String t : getStatusTags()) {
            if (t.equalsIgnoreCase(tag.trim())) {
                return true;
            }
        }
        return false;
    }

    public void addStatusTag(String tag) {
        if (tag == null || tag.trim().isEmpty() || hasStatusTag(tag)) {
            return;
        }
        if (statusTag == null || statusTag.trim().isEmpty()) {
            statusTag = tag.trim();
        } else {
            statusTag = statusTag + "," + tag.trim();
        }
    }

    public void removeStatusTag(String tag) {
        if (tag == null || tag.trim().isEmpty()) {
            return;
        }
        List<String> tags = getStatusTags();
        List<String> updated = new ArrayList<>();
        for (String t : tags) {
            if (!t.equalsIgnoreCase(tag.trim())) {
                updated.add(t);
            }
        }
        statusTag = joinTags(updated);
    }

    private String joinTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) {
                builder.append(",");
            }
            builder.append(tags.get(i));
        }
        return builder.toString();
    }
}