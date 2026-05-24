package com.example.stegovaultmp.database;

import android.database.Cursor;
import androidx.room.Database;
import androidx.room.migration.Migration;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;
import android.content.Context;

@Database(entities = {FileItem.class, SecretContact.class}, version = 4, exportSchema = false)
public abstract class VaultDatabase extends RoomDatabase {
    
    private static VaultDatabase INSTANCE;

    private static final Migration MIGRATION_1_3 = new Migration(1, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            ensureColumn(database, "files", "iv", "TEXT");
            ensureColumn(database, "files", "fileType", "TEXT");
            ensureColumn(database, "files", "dateAdded", "INTEGER NOT NULL DEFAULT 0");
            ensureColumn(database, "files", "statusTag", "TEXT NOT NULL DEFAULT ''");
            ensureSecretContactsTable(database);
        }
    };

    private static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            ensureColumn(database, "files", "statusTag", "TEXT NOT NULL DEFAULT ''");
            ensureSecretContactsTable(database);
        }
    };

    private static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            ensureColumn(database, "files", "isSharded", "INTEGER NOT NULL DEFAULT 0");
        }
    };
    
    public abstract FileDao fileDao();
    public abstract SecretContactDao secretContactDao();
    
    public static synchronized VaultDatabase getDatabase(Context context) {
        if (INSTANCE == null) {
            INSTANCE = Room.databaseBuilder(
                context.getApplicationContext(),
                VaultDatabase.class,
                "vault_database"
            ).allowMainThreadQueries() // For simplicity - use background threads in production
             .addMigrations(MIGRATION_1_3, MIGRATION_2_3, MIGRATION_3_4)
             .fallbackToDestructiveMigration()
             .build();
        }
        return INSTANCE;
    }

    private static void ensureSecretContactsTable(SupportSQLiteDatabase database) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS secret_contacts ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                + "encryptedPayload TEXT, "
                + "iv TEXT, "
                + "dateAdded INTEGER NOT NULL"
                + ")"
        );
    }

    private static void ensureColumn(SupportSQLiteDatabase database, String table, String column, String definition) {
        if (!hasColumn(database, table, column)) {
            database.execSQL("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    private static boolean hasColumn(SupportSQLiteDatabase database, String table, String column) {
        Cursor cursor = null;
        try {
            cursor = database.query("PRAGMA table_info(" + table + ")");
            int nameIndex = cursor.getColumnIndex("name");
            while (cursor.moveToNext()) {
                if (nameIndex >= 0 && column.equalsIgnoreCase(cursor.getString(nameIndex))) {
                    return true;
                }
            }
            return false;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }
}