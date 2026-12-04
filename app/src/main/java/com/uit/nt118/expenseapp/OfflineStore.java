package com.uit.nt118.expenseapp;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bộ nhớ offline của app: hàng đợi thao tác chưa gửi được lên server
 * và bản sao dữ liệu đã tải về để vẫn xem được khi mất mạng.
 */
public class OfflineStore extends SQLiteOpenHelper {

    private static final String DB_NAME = "expense_offline.db";
    private static final int DB_VERSION = 1;

    public OfflineStore(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE pending_ops ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "op TEXT NOT NULL,"
                + "client_ref TEXT,"
                + "payload TEXT NOT NULL,"
                + "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE cache_transactions ("
                + "client_ref TEXT PRIMARY KEY,"
                + "payload TEXT NOT NULL,"
                + "updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE cache_meta (key TEXT PRIMARY KEY, value TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS pending_ops");
        db.execSQL("DROP TABLE IF EXISTS cache_transactions");
        db.execSQL("DROP TABLE IF EXISTS cache_meta");
        onCreate(db);
    }

    /** Tạo khoá chống trùng cho một thao tác gửi lên server. */
    public static String newClientRef() {
        return "android-" + UUID.randomUUID().toString();
    }

    /** Xếp một thao tác chưa gửi được vào hàng đợi. */
    public void queueOperation(String op, String clientRef, Map<String, Object> payload) {
        ContentValues values = new ContentValues();
        values.put("op", op);
        values.put("client_ref", clientRef);
        values.put("payload", new JSONObject(payload == null ? new HashMap<String, Object>() : payload).toString());
        values.put("created_at", System.currentTimeMillis());
        getWritableDatabase().insert("pending_ops", null, values);
    }

    public List<Map<String, Object>> pendingOperations() {
        List<Map<String, Object>> ops = new ArrayList<>();
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT id, op, client_ref, payload FROM pending_ops ORDER BY id", null);
        try {
            while (cursor.moveToNext()) {
                Map<String, Object> op = new HashMap<>();
                op.put("id", cursor.getLong(0));
                op.put("op", cursor.getString(1));
                op.put("client_ref", cursor.getString(2));
                try {
                    op.put("payload", new JSONObject(cursor.getString(3)));
                } catch (JSONException e) {
                    op.put("payload", new JSONObject());
                }
                ops.add(op);
            }
        } finally {
            cursor.close();
        }
        return ops;
    }

    public int pendingCount() {
        Cursor cursor = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM pending_ops", null);
        try {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }

    /** Xoá các thao tác đã gửi thành công (theo id trong hàng đợi). */
    public void removePending(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        StringBuilder placeholders = new StringBuilder();
        String[] args = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            placeholders.append(i == 0 ? "?" : ",?");
            args[i] = String.valueOf(ids.get(i));
        }
        getWritableDatabase().delete("pending_ops", "id IN (" + placeholders + ")", args);
    }

    /** Lưu danh sách giao dịch tải từ server để hiển thị khi offline. */
    public void cacheTransactions(List<Map<String, Object>> transactions) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("cache_transactions", null, null);
            for (Map<String, Object> tx : transactions) {
                ContentValues values = new ContentValues();
                values.put("client_ref", "tx-" + UiUtils.parseInt(tx.get("transaction_id"), 0));
                values.put("payload", new JSONObject(tx).toString());
                values.put("updated_at", System.currentTimeMillis());
                db.insertWithOnConflict("cache_transactions", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public List<Map<String, Object>> cachedTransactions() {
        List<Map<String, Object>> result = new ArrayList<>();
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT payload FROM cache_transactions ORDER BY updated_at DESC", null);
        try {
            while (cursor.moveToNext()) {
                try {
                    result.add(jsonToMap(new JSONObject(cursor.getString(0))));
                } catch (JSONException ignored) {
                    // Bản ghi hỏng thì bỏ qua
                }
            }
        } finally {
            cursor.close();
        }
        return result;
    }

    public int cachedCount() {
        Cursor cursor = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM cache_transactions", null);
        try {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }

    public void putMeta(String key, String value) {
        ContentValues values = new ContentValues();
        values.put("key", key);
        values.put("value", value);
        getWritableDatabase().insertWithOnConflict("cache_meta", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public String getMeta(String key) {
        Cursor cursor = getReadableDatabase().rawQuery("SELECT value FROM cache_meta WHERE key = ?", new String[]{key});
        try {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        } finally {
            cursor.close();
        }
    }

    /** Xoá toàn bộ bộ nhớ đệm (dùng khi đăng xuất). */
    public void clearAll() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("pending_ops", null, null);
        db.delete("cache_transactions", null, null);
        db.delete("cache_meta", null, null);
    }

    private static Map<String, Object> jsonToMap(JSONObject json) {
        Map<String, Object> map = new HashMap<>();
        JSONArray names = json.names();
        if (names == null) return map;
        for (int i = 0; i < names.length(); i++) {
            String key = names.optString(i);
            Object value = json.opt(key);
            if (value == JSONObject.NULL) value = null;
            map.put(key, value);
        }
        return map;
    }
}
