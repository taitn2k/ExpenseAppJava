package com.uit.nt118.expenseapp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Nạp danh sách tra cứu (ví, danh mục) cho các hộp thoại chọn. */
public final class LookupLoader {

    public interface ItemsCallback {
        void onLoaded(List<Map<String, Object>> items);

        void onError(String message);
    }

    private LookupLoader() {
    }

    public static void loadWallets(ApiService api, String bearerToken, ItemsCallback callback) {
        java.util.Map<String, String> query = new java.util.HashMap<>();
        query.put("include_archived", "false");
        api.getWallets(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    callback.onError(ApiClient.errorMessage(response));
                    return;
                }
                List<Map<String, Object>> wallets = new ArrayList<>();
                UiUtils.collectList(response.body(), "wallets", wallets);
                callback.onLoaded(wallets);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                callback.onError(t.getMessage());
            }
        });
    }

    /** @param type INCOME | EXPENSE | null (lấy tất cả) */
    public static void loadCategories(ApiService api, String bearerToken, String type, ItemsCallback callback) {
        api.getCategories(bearerToken).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    callback.onError(ApiClient.errorMessage(response));
                    return;
                }
                List<Map<String, Object>> filtered = new ArrayList<>();
                for (Map<String, Object> item : response.body()) {
                    Object itemType = item.get("type");
                    if (type == null || (itemType != null && type.equalsIgnoreCase(itemType.toString()))) {
                        filtered.add(item);
                    }
                }
                callback.onLoaded(filtered);
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                callback.onError(t.getMessage());
            }
        });
    }
}
