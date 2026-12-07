package com.uit.nt118.expenseapp;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Đồng bộ offline-first:
 *  - push: gửi các thao tác đã làm khi mất mạng lên server (idempotent theo client_ref),
 *  - pull: tải các thay đổi mới từ server và lưu vào bộ nhớ đệm.
 */
public class SyncManager {

    public interface SyncCallback {
        void onDone(int pushed, int failed, int cachedTransactions, boolean online);
    }

    private static final String TAG = "SyncManager";
    private static final String META_LAST_SYNC = "last_sync_date";

    private final Context context;
    private final OfflineStore store;
    private final ApiService api;
    private final SessionManager session;

    public SyncManager(Context context) {
        this.context = context.getApplicationContext();
        this.store = new OfflineStore(this.context);
        this.api = ApiClient.getClient().create(ApiService.class);
        this.session = new SessionManager(this.context);
    }

    public OfflineStore store() {
        return store;
    }

    /** Đồng bộ hai chiều; an toàn khi không có mạng (chỉ báo lại trạng thái). */
    public void sync(SyncCallback callback) {
        if (!session.hasSession() || !UiUtils.isOnline(context)) {
            notifyCallback(callback, 0, 0, false);
            return;
        }

        List<Map<String, Object>> pending = store.pendingOperations();
        if (pending.isEmpty()) {
            pullChanges(callback, 0, 0);
            return;
        }

        JSONArray operations = new JSONArray();
        final List<Long> queuedIds = new ArrayList<>();
        for (Map<String, Object> op : pending) {
            try {
                JSONObject item = new JSONObject();
                item.put("op", String.valueOf(op.get("op")));
                item.put("client_ref", op.get("client_ref") == null ? JSONObject.NULL : op.get("client_ref"));
                item.put("payload", op.get("payload"));
                operations.put(item);
                queuedIds.add(((Number) op.get("id")).longValue());
            } catch (Exception e) {
                Log.w(TAG, "Bỏ qua thao tác hỏng: " + e.getMessage());
            }
        }

        // Gửi nguyên mảng JSON: Map lồng nhau để Retrofit/Gson chuyển thành JSON đúng kiểu
        Map<String, Object> payload = new HashMap<>();
        payload.put("device_id", android.os.Build.MODEL);
        payload.put("operations", toList(operations));
        payload.put("since", store.getMeta(META_LAST_SYNC));

        api.syncPush(session.bearer(), payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    notifyCallback(callback, 0, queuedIds.size(), false);
                    return;
                }
                int applied = UiUtils.parseInt(response.body().get("applied"), 0);
                int skipped = UiUtils.parseInt(response.body().get("skipped"), 0);
                int pendingApprovals = UiUtils.parseInt(response.body().get("pending_approvals"), 0);
                int failed = UiUtils.parseInt(response.body().get("failed"), 0);

                // Bỏ khỏi hàng đợi những thao tác server đã nhận (applied) hoặc đã có (skipped)
                if (failed == 0) {
                    store.removePending(queuedIds);
                }
                applyServerState(response.body());
                notifyCallback(callback, applied + skipped + pendingApprovals, failed, true);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                Log.w(TAG, "Đẩy thao tác offline thất bại: " + t.getMessage());
                notifyCallback(callback, 0, queuedIds.size(), false);
            }
        });
    }

    private void pullChanges(SyncCallback callback, int pushed, int failed) {
        api.syncPull(session.bearer(), store.getMeta(META_LAST_SYNC)).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    notifyCallback(callback, pushed, failed, false);
                    return;
                }
                applyServerState(response.body());
                notifyCallback(callback, pushed, failed, true);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                notifyCallback(callback, pushed, failed, false);
            }
        });
    }

    /** Lưu giao dịch server trả về vào bộ nhớ đệm và cập nhật mốc đồng bộ. */
    private void applyServerState(Map<String, Object> body) {
        Object serverTime = body.get("server_time");
        if (serverTime != null) {
            store.putMeta(META_LAST_SYNC, serverTime.toString().substring(0, 10));
        }
        List<Map<String, Object>> transactions = transactionsFromResponse(body);
        if (!transactions.isEmpty()) {
            store.cacheTransactions(transactions);
        }
    }

    /**
     * Bóc danh sách giao dịch cần lưu đệm khỏi phản hồi đồng bộ. Hàm thuần Java (không đụng
     * Android) nên test được trên máy tính — xem SyncManagerTest.
     * Hai dạng server thật sự trả về:
     *  - syncPush: { server_state: { changed: { transactions: [...] } } }
     *  - syncPull: { changed: { transactions: [...] } }
     * Ngoài ra chấp nhận dạng "changed" là mảng các nhóm thay đổi: lấy nhóm đầu tiên.
     */
    static List<Map<String, Object>> transactionsFromResponse(Map<String, Object> body) {
        List<Map<String, Object>> transactions = new ArrayList<>();
        if (body == null) {
            return transactions;
        }
        Object stateObj = body.get("server_state");
        Map<String, Object> state = stateObj instanceof Map ? castMap(stateObj) : body;

        List<Map<String, Object>> changed = new ArrayList<>();
        UiUtils.collectList(state, "changed", changed);
        if (!changed.isEmpty()) {
            // collectList chỉ nhận phần tử là Map nên changed.get(0) chắc chắn là Map
            UiUtils.collectList(changed.get(0), "transactions", transactions);
        }
        // syncPush trả server_state.changed.transactions; syncPull trả changed.transactions trực tiếp
        if (transactions.isEmpty()) {
            Map<String, Object> changedMap = state.get("changed") instanceof Map ? castMap(state.get("changed")) : state;
            UiUtils.collectList(changedMap, "transactions", transactions);
        }
        return transactions;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static List<Object> toList(JSONArray array) {
        List<Object> list = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            Object item = array.opt(i);
            if (item instanceof JSONObject) {
                JSONObject json = (JSONObject) item;
                Map<String, Object> map = new HashMap<>();
                JSONArray names = json.names();
                if (names != null) {
                    for (int j = 0; j < names.length(); j++) {
                        String key = names.optString(j);
                        Object raw = json.opt(key);
                        if (raw instanceof JSONObject) {
                            Map<String, Object> nested = new HashMap<>();
                            JSONObject nestedJson = (JSONObject) raw;
                            JSONArray nestedNames = nestedJson.names();
                            if (nestedNames != null) {
                                for (int k = 0; k < nestedNames.length(); k++) {
                                    nested.put(nestedNames.optString(k), nestedJson.opt(nestedNames.optString(k)));
                                }
                            }
                            map.put(key, nested);
                        } else {
                            map.put(key, raw == JSONObject.NULL ? null : raw);
                        }
                    }
                }
                list.add(map);
            }
        }
        return list;
    }

    private void notifyCallback(SyncCallback callback, int pushed, int failed, boolean online) {
        if (callback != null) {
            callback.onDone(pushed, failed, store.cachedCount(), online);
        }
    }
}
