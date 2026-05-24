package com.example.stegovaultmp.database;

import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

@Entity(tableName = "secret_contacts")
public class SecretContact {

    @PrimaryKey(autoGenerate = true)
    public int id;

    public String encryptedPayload; // Base64 encoded JSON containing name, phone, email, notes
    public String iv; // Base64 encoded IV used to encrypt the payload
    public long dateAdded;

    @Ignore
    public String displayName;

    @Ignore
    public String displayMeta;

    public SecretContact(String encryptedPayload, String iv) {
        this.encryptedPayload = encryptedPayload;
        this.iv = iv;
        this.dateAdded = System.currentTimeMillis();
    }
}
