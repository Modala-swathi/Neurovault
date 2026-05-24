package com.example.stegovaultmp.database;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface SecretContactDao {

    @Query("SELECT * FROM secret_contacts ORDER BY dateAdded DESC")
    List<SecretContact> getAllContacts();

    @Insert
    void insertContact(SecretContact contact);

    @Delete
    void deleteContact(SecretContact contact);

    @Query("SELECT COUNT(*) FROM secret_contacts")
    int getContactCount();
}
