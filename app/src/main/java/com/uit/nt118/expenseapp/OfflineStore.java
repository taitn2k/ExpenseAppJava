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
import java.util.Iterator;
import java.util.UUID;

/**
 * Bộ nhớ offline của app: hàng đợi thao tác chưa gửi được lên server
 * và bản sao dữ liệu đã tải về để vẫn xem được khi mất mạng.
 */
public class OfflineStore extends SQLiteOpenHelper {

    private static final String DB_NAME = "expense_offline.db";
    // v2: bảng đệm có thêm cột tách sẵn (ngày, loại, số tiền, danh mục, ghi chú) để truy vấn offline
    private static final int DB_VERSION = 2;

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
        createCacheTables(db);
        db.execSQL("CREATE TABLE cache_meta (key TEXT PRIMARY KEY, value TEXT)");
    }

    /**
     * Nâng cấp CSDL: chỉ dựng lại bảng ĐỆM (là bản sao dữ liệu server, tải lại được) và giữ nguyên
     * pending_ops - hàng đợi thao tác người dùng đã làm khi mất mạng là thứ duy nhất không tải lại được.
     */
    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("DROP TABLE IF EXISTS cache_transactions");
            createCacheTables(db);
        }
    }

    /**
     * Bảng đệm giao dịch kèm cột tách sẵn để lọc/tìm kiếm trực tiếp bằng SQL khi mất mạng
     * (thay vì phân tích JSON của toàn bộ bản ghi rồi lọc trong bộ nhớ).
     */
    private static void createCacheTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE cache_transactions ("
                + "client_ref TEXT PRIMARY KEY,"
                + "payload TEXT NOT NULL,"
                + "updated_at INTEGER NOT NULL,"
                + "tx_date TEXT,"
                + "type TEXT,"
                + "amount REAL,"
                + "category_name TEXT,"
                + "note TEXT)");
        db.execSQL("CREATE INDEX idx_cache_tx_date ON cache_transactions(tx_date)");
        db.execSQL("CREATE INDEX idx_cache_tx_type ON cache_transactions(type)");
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
                values.put("tx_date", text(tx.get("transaction_date")));
                values.put("type", text(tx.get("type")));
                values.put("amount", UiUtils.parseAmount(tx.get("amount")));
                values.put("category_name", text(tx.get("category_name")));
                values.put("note", text(tx.get("note")));
                db.insertWithOnConflict("cache_transactions", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Truy vấn giao dịch trong bộ nhớ đệm ngay trên SQLite: bộ lọc loại và ô tìm kiếm của màn hình
     * chính vẫn cho kết quả đúng khi mất mạng, thay vì luôn hiện toàn bộ bản ghi đã đệm.
     *
     * @param type   ALL/INCOME/EXPENSE; null hoặc ALL là không lọc theo loại.
     * @param search từ khoá tìm trong ghi chú và tên danh mục.
     * @param limit  số bản ghi tối đa; <= 0 dùng mặc định 200.
     */
    public List<Map<String, Object>> queryCachedTransactions(String type, String search, int limit) {
        StringBuilder where = new StringBuilder();
        List<String> args = new ArrayList<>();
        if (type != null && !type.isEmpty() && !"ALL".equals(type)) {
            where.append(" AND type = ?");
            args.add(type);
        }
        String keyword = search == null ? "" : search.trim();
        if (!keyword.isEmpty()) {
            where.append(" AND (note LIKE ? OR category_name LIKE ?)");
            args.add("%" + keyword + "%");
            args.add("%" + keyword + "%");
        }
        args.add(String.valueOf(limit <= 0 ? 200 : limit));

        List<Map<String, Object>> result = new ArrayList<>();
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT payload FROM cache_transactions WHERE 1 = 1" + where
                        + " ORDER BY tx_date DESC, updated_at DESC LIMIT ?",
                args.toArray(new String[0]));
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

    /** Giá trị chuỗi của một trường trong JSON server trả về, null-safe. */
    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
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

    /** Xoá bộ nhớ đệm và thao tác chờ đồng bộ có tham chiếu tới ví đã bị xoá. */
    public void clearWalletHistory(int walletId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            List<String> cachedRefs = new ArrayList<>();
            Cursor cached = db.query("cache_transactions", new String[]{"client_ref", "payload"}, null, null, null, null, null);
            try {
                while (cached.moveToNext()) {
                    try {
                        if (referencesWallet(new JSONObject(cached.getString(1)), walletId)) cachedRefs.add(cached.getString(0));
                    } catch (JSONException ignored) { }
                }
            } finally {
                cached.close();
            }
            for (String ref : cachedRefs) db.delete("cache_transactions", "client_ref = ?", new String[]{ref});

            List<Long> pendingIds = new ArrayList<>();
            Cursor pending = db.query("pending_ops", new String[]{"id", "payload"}, null, null, null, null, null);
            try {
                while (pending.moveToNext()) {
                    try {
                        if (referencesWallet(new JSONObject(pending.getString(1)), walletId)) pendingIds.add(pending.getLong(0));
                    } catch (JSONException ignored) { }
                }
            } finally {
                pending.close();
            }
            for (Long id : pendingIds) db.delete("pending_ops", "id = ?", new String[]{String.valueOf(id)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static boolean referencesWallet(JSONObject object, int walletId) throws JSONException {
        Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = object.opt(key);
            if (("wallet_id".equals(key) || "from_wallet_id".equals(key) || "to_wallet_id".equals(key))
                    && matchesWallet(value, walletId)) return true;
            if (value instanceof JSONObject && referencesWallet((JSONObject) value, walletId)) return true;
            if (value instanceof JSONArray) {
                JSONArray items = (JSONArray) value;
                for (int i = 0; i < items.length(); i++) {
                    Object item = items.opt(i);
                    if (item instanceof JSONObject && referencesWallet((JSONObject) item, walletId)) return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesWallet(Object value, int walletId) {
        if (value instanceof Number) return ((Number) value).intValue() == walletId;
        if (value instanceof String) {
            try { return Integer.parseInt((String) value) == walletId; } catch (NumberFormatException ignored) { }
        }
        return false;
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
