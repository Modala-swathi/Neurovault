package com.example.stegovaultmp.database;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface FileDao {
    @Query("SELECT * FROM files WHERE isDecoy = 0 ORDER BY dateAdded DESC")
    List<FileItem> getRealFiles();

    @Query("SELECT * FROM files WHERE isDecoy = 0 AND fileType = 'audio/voice' ORDER BY dateAdded DESC")
    List<FileItem> getVoiceMemoFiles();

    @Query("SELECT * FROM files WHERE isDecoy = 1 ORDER BY dateAdded DESC")
    List<FileItem> getDecoyFiles();

    @Query("SELECT * FROM files WHERE id = :fileId")
    FileItem getFileById(int fileId);

    @Insert
    void insertFile(FileItem file);

    @Update
    void updateFile(FileItem file);

    @Delete
    void deleteFile(FileItem file);

    @Query("DELETE FROM files WHERE isDecoy = 1")
    void clearDecoyFiles();

    @Query("SELECT COUNT(*) FROM files WHERE isDecoy = 0")
    int getRealFileCount();

    @Query("SELECT COUNT(*) FROM files WHERE isDecoy = 1")
    int getDecoyFileCount();

    @Query("UPDATE files SET isSharded = 1, iv = NULL WHERE id = :fileId")
    void markAsSharded(int fileId);
}