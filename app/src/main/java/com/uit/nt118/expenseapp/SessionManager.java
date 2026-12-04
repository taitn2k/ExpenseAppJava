package com.uit.nt118.expenseapp;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Quản lý phiên đăng nhập: access token, refresh token và thông tin người dùng.
 * Tách riêng để ApiClient (tầng mạng) và các màn hình không phải tự đọc SharedPreferences.
 */
public class SessionManager {

    public static final String PREFS = "auth_prefs";
    private static final String KEY_TOKEN = "jwt_token";
    private static final String KEY_REFRESH = "refresh_token";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_FULL_NAME = "full_name";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_CURRENCY = "default_currency";

    private final Context appContext;
    private final SharedPreferences prefs;

    public SessionManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getToken() {
        return prefs.getString(KEY_TOKEN, null);
    }

    public String getRefreshToken() {
        return prefs.getString(KEY_REFRESH, null);
    }

    public String bearer() {
        String token = getToken();
        return (token == null || token.isEmpty()) ? null : "Bearer " + token;
    }

    public boolean hasSession() {
        String token = getToken();
        return token != null && !token.isEmpty();
    }

    public String getFullName() {
        return prefs.getString(KEY_FULL_NAME, "Người dùng");
    }

    public String getEmail() {
        return prefs.getString(KEY_EMAIL, "");
    }

    public int getUserId() {
        return prefs.getInt(KEY_USER_ID, 0);
    }

    public String getCurrency() {
        return prefs.getString(KEY_CURRENCY, "VND");
    }

    /** Lưu phiên sau khi đăng nhập hoặc làm mới token. */
    public void saveSession(String token, String refreshToken, int userId, String fullName, String email, String currency) {
        SharedPreferences.Editor editor = prefs.edit();
        if (token != null) editor.putString(KEY_TOKEN, token);
        if (refreshToken != null) editor.putString(KEY_REFRESH, refreshToken);
        if (userId > 0) editor.putInt(KEY_USER_ID, userId);
        if (fullName != null) editor.putString(KEY_FULL_NAME, fullName);
        if (email != null) editor.putString(KEY_EMAIL, email);
        if (currency != null) editor.putString(KEY_CURRENCY, currency);
        editor.apply();
    }

    /** Ghi đè token mới sau khi refresh (giữ nguyên refresh token cũ nếu server không trả mới). */
    public void updateTokens(String token, String refreshToken) {
        SharedPreferences.Editor editor = prefs.edit();
        if (token != null) editor.putString(KEY_TOKEN, token);
        if (refreshToken != null) editor.putString(KEY_REFRESH, refreshToken);
        editor.apply();
    }

    /**
     * Đăng xuất hoặc phiên hết hạn: xoá phiên và tắt luôn kiểm tra chạy nền của phiên cũ.
     * Đặt ở đây để mọi đường thoát tài khoản đều tắt được, không phải nhớ gọi ở từng màn hình.
     */
    public void clear() {
        prefs.edit().clear().apply();
        NotificationScheduler.cancel(appContext);
    }
}
