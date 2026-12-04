package com.uit.nt118.expenseapp;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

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
    private static Retrofit plainRetrofit = null;
    private static SessionManager session = null;
    private static Context appContext = null;
    private static volatile boolean appInForeground = false;

    // Gợi ý "máy chủ đang khởi động" chỉ hiện một lần cho mỗi lần máy chủ phải tỉnh dậy
    private static final AtomicBoolean WAKING_NOTIFIED = new AtomicBoolean(false);
    private static final long SLOW_START_HINT_MS = 3000;

    /** Gọi một lần trong Application (ExpenseApp) để tầng mạng biết phiên đăng nhập. */
    public static void init(Context context) {
        session = new SessionManager(context);
        appContext = context.getApplicationContext();
    }

    /**
     * ExpenseApp gọi khi app vào/ra tiền cảnh. Đặt ở đây để tầng mạng không phải tham chiếu ngược
     * lại ExpenseApp - tránh vòng lặp phụ thuộc giữa hai lớp.
     */
    public static void setAppInForeground(boolean inForeground) {
        appInForeground = inForeground;
    }

    /** gọi /health ở luồng nền nên không chặn giao diện.
     * Nhờ vậy tới lúc người dùng bấm đăng nhập thì máy chủ đã tỉnh, không còn cảm giác app bị treo.
     */
    public static void warmUp() {
        // Nếu lượt gọi này kéo dài quá 3 giây thì máy chủ đang ngủ: báo trước cho người dùng biết phải chờ
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable hint = ApiClient::notifySlowStart;
        handler.postDelayed(hint, SLOW_START_HINT_MS);

        new Thread(() -> {
            try {
                Response<Map<String, Object>> response = plainRetrofit().create(ApiService.class)
                        .health()
                        .execute();
                Log.i(TAG, "Đánh thức máy chủ: HTTP " + response.code());
                WAKING_NOTIFIED.set(false);
            } catch (IOException e) {
                Log.w(TAG, "Đánh thức máy chủ thất bại: " + e.getMessage());
            } finally {
                handler.removeCallbacks(hint);
            }
        }, "api-warm-up").start();
    }

    /**
     * Báo cho người dùng biết máy chủ Render đang được đánh thức sau khi ngủ. Chỉ báo khi app đang mở
     * và mỗi lần máy chủ tỉnh dậy chỉ báo một lần.
     */
    private static void notifySlowStart() {
        if (appContext == null || !appInForeground) return;
        if (!WAKING_NOTIFIED.compareAndSet(false, true)) return;
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(appContext,
                "Máy chủ đang khởi động, vui lòng chờ giây lát…", Toast.LENGTH_LONG).show());
    }

    /**
     * Timeout dùng chung cho mọi client. Gói Free của Render tắt service sau ~15 phút không có
     * request nên lượt gọi đầu sau khi ngủ (cold start) có thể chờ gần một phút: nối 30 giây, đọc 60
     * giây. Trước đây chỉ đọc 30 giây nên lượt đầu tiên dễ báo lỗi mạng oan.
     */
    private static OkHttpClient.Builder withTimeouts(OkHttpClient.Builder builder) {
        return builder.connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS);
    }

    /**
     * Thử lại một lần cho request GET khi lần gọi đầu thất bại vì timeout / không nối được —
     * đúng trường hợp máy chủ đang được đánh thức sau khi ngủ. Chỉ áp dụng cho GET (không có body,
     * gọi lại vô hại); POST/PUT/DELETE giữ nguyên một lần gọi để không sinh dữ liệu trùng.
     */
    private static Interceptor coldStartRetry() {
        return chain -> {
            Request request = chain.request();
            try {
                okhttp3.Response response = chain.proceed(request);
                WAKING_NOTIFIED.set(false);
                return response;
            } catch (IOException first) {
                if (!"GET".equals(request.method()) || !isColdStartFailure(first)) {
                    throw first;
                }
                notifySlowStart();
                Log.w(TAG, "Cold start: gọi lại " + request.url().encodedPath() + " sau lỗi " + first.getMessage());
                return chain.proceed(request);
            }
        };
    }

    private static boolean isColdStartFailure(IOException error) {
        return error instanceof SocketTimeoutException || error instanceof ConnectException;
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
            OkHttpClient client = withTimeouts(new OkHttpClient.Builder()
                    .addInterceptor(coldStartRetry())
                    .addInterceptor(authInterceptor()))
                    .build();

            retrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return retrofit;
    }

    /**
     * Retrofit không gắn interceptor: dùng cho việc làm mới token (tránh đệ quy) và cho lượt đánh
     * thức máy chủ. Vẫn dùng chung timeout dài nên không hỏng khi máy chủ đang khởi động lại.
     */
    private static Retrofit plainRetrofit() {
        if (plainRetrofit == null) {
            plainRetrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(withTimeouts(new OkHttpClient.Builder()).build())
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return plainRetrofit;
    }

    private static ApiService refreshApi() {
        return plainRetrofit().create(ApiService.class);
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
