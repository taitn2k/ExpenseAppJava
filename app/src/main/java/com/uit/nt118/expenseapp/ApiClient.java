package com.uit.nt118.expenseapp;

import android.content.Context;
import android.util.Log;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.ResponseBody;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ApiClient {
    // Máy ảo Android gọi localhost của máy tính dùng 10.0.2.2
    // Khi deploy Backend lên Cloud/VPS thì đổi thành "https://ten-server-cua-ban/"
    public static final String BASE_URL = "https://expense-app-backend-eak0.onrender.com/";
    private static final String TAG = "ApiClient";
    private static final Gson GSON = new Gson();
    private static final Object REFRESH_LOCK = new Object();

    private static Retrofit retrofit = null;
    private static Retrofit refreshRetrofit = null;
    private static SessionManager session = null;

    /** Gọi một lần trong Application (ExpenseApp) để tầng mạng biết phiên đăng nhập. */
    public static void init(Context context) {
        session = new SessionManager(context);
    }

    /**
     * Tự gắn token vào mọi request và tự làm mới token một lần khi server trả 401
     * (access token ngắn hạn + refresh token dài hạn).
     */
    private static Interceptor authInterceptor() {
        return chain -> {
            Request original = chain.request();
            Request request = original;
            if (session != null && session.hasSession()) {
                request = original.newBuilder().header("Authorization", session.bearer()).build();
            }

            okhttp3.Response response = chain.proceed(request);
            if (response.code() != 401 || session == null || !session.hasSession()) {
                return response;
            }

            synchronized (REFRESH_LOCK) {
                String tokenInUse = session.getToken();
                String headerUsed = request.header("Authorization");
                if (headerUsed != null && !headerUsed.equals("Bearer " + tokenInUse)) {
                    // Một request khác vừa làm mới token: dùng lại token mới
                    response.close();
                    return chain.proceed(original.newBuilder()
                            .header("Authorization", "Bearer " + tokenInUse)
                            .build());
                }

                String newToken = refreshAccessToken();
                if (newToken == null) {
                    return response;
                }
                response.close();
                return chain.proceed(original.newBuilder()
                        .header("Authorization", "Bearer " + newToken)
                        .build());
            }
        };
    }

    /** Gọi /api/auth/refresh đồng bộ (chạy trong OkHttp thread). Trả token mới hoặc null. */
    private static String refreshAccessToken() {
        String refreshToken = session.getRefreshToken();
        if (refreshToken == null || refreshToken.isEmpty()) return null;

        try {
            java.util.Map<String, Object> body = new java.util.HashMap<>();
            body.put("refresh_token", refreshToken);
            Response<Map<String, Object>> response = refreshApi().refreshToken(body).execute();
            if (!response.isSuccessful() || response.body() == null) {
                Log.w(TAG, "Làm mới token thất bại: HTTP " + response.code());
                return null;
            }
            Object token = response.body().get("token");
            Object newRefresh = response.body().get("refresh_token");
            if (token == null) return null;
            session.updateTokens(token.toString(), newRefresh == null ? null : newRefresh.toString());
            return token.toString();
        } catch (IOException e) {
            Log.w(TAG, "Không gọi được API làm mới token: " + e.getMessage());
            return null;
        }
    }

    public static Retrofit getClient() {
        if (retrofit == null) {
            OkHttpClient client = new OkHttpClient.Builder()
                    .addInterceptor(authInterceptor())
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .build();

            retrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return retrofit;
    }

    /** Retrofit riêng cho việc làm mới token (không gắn interceptor để tránh đệ quy). */
    private static ApiService refreshApi() {
        if (refreshRetrofit == null) {
            refreshRetrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return refreshRetrofit.create(ApiService.class);
    }

    /**
     * Đọc thông báo lỗi từ JSON của server, ví dụ: {"message":"Email đã tồn tại"}.
     * Nếu body lỗi không phải JSON có trường message thì trả về "Lỗi HTTP <code>".
     */
    public static String errorMessage(Response<?> response) {
        if (response == null) {
            return "Lỗi không xác định";
        }
        String fallback = "Lỗi HTTP " + response.code();
        if (response.errorBody() == null) {
            return fallback;
        }
        try {
            String raw = response.errorBody().string();
            if (raw != null && !raw.trim().isEmpty()) {
                Object parsed = GSON.fromJson(raw, Object.class);
                if (parsed instanceof Map) {
                    Object message = ((Map<?, ?>) parsed).get("message");
                    if (message != null && !message.toString().trim().isEmpty()) {
                        return message.toString();
                    }
                }
            }
        } catch (Exception ignored) {
            // Body lỗi không phải JSON hợp lệ
        }
        return fallback;
    }

    /** Lưu file tải về (CSV/PDF/JSON sao lưu) vào thư mục riêng của app, trả đường dẫn. */
    public static String saveBody(Context context, ResponseBody body, String filename) throws IOException {
        File dir = new File(context.getExternalFilesDir(null), "exports");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Không tạo được thư mục lưu file");
        }
        File target = new File(dir, filename);

        try (InputStream input = body.byteStream(); FileOutputStream output = new FileOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
        }
        return target.getAbsolutePath();
    }
}
