package com.uit.nt118.expenseapp;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Thông báo cục bộ của app: nhắc giao dịch định kỳ đã tới hạn và cảnh báo ngân sách chạm ngưỡng.
 * Dữ liệu lấy từ backend mỗi lần mở màn hình chính nên không cần dịch vụ đẩy (FCM).
 */
public final class NotificationHelper {

    private static final String CHANNEL_ID = "so_thu_chi_alerts";

    // Mã thông báo ổn định theo bản ghi: cùng một ngân sách/khoản định kỳ chỉ hiện một thông báo
    private static final int BUDGET_NOTIFICATION_BASE = 20000;
    private static final int RECURRING_NOTIFICATION_BASE = 30000;

    private NotificationHelper() {
    }

    /** Kênh thông báo: Android 8 trở lên bắt buộc phải có kênh trước khi hiện thông báo. */
    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) return;

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Cảnh báo tài chính",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Nhắc giao dịch định kỳ tới hạn và cảnh báo vượt ngân sách");
        manager.createNotificationChannel(channel);
    }

    /** Android 13 trở lên: phải được người dùng cho phép mới hiện được thông báo. */
    public static boolean canNotify(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true;
        return ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Kiểm tra ngân sách chạm ngưỡng và giao dịch định kỳ tới hạn rồi hiện thông báo.
     * Gọi khi mở màn hình chính; khi mất mạng thì bỏ qua lượt kiểm tra này.
     */
    public static void checkAndNotify(Context context, ApiService api, String bearerToken) {
        if (context == null || api == null || bearerToken == null || !canNotify(context)) return;
        ensureChannel(context);
        checkBudgetAlerts(context, api, bearerToken);
        checkRecurringDue(context, api, bearerToken);
    }

    /**
     * Bản chạy tuần tự của checkAndNotify, dùng cho WorkManager: worker chỉ được coi là xong khi đã
     * kiểm tra thật xong nên không thể dùng callback. Trả về số thông báo đã hiện; ném IOException khi
     * chưa gọi được máy chủ để worker biết mà thử lại sau.
     */
    public static int checkNow(Context context, ApiService api, String bearerToken) throws IOException {
        if (context == null || api == null || bearerToken == null || !canNotify(context)) return 0;
        ensureChannel(context);

        int posted = 0;
        Response<Map<String, Object>> budgets = api.getBudgetAlerts(bearerToken).execute();
        if (!budgets.isSuccessful()) {
            throw new IOException("GET /api/budgets/alerts -> HTTP " + budgets.code());
        }
        if (budgets.body() != null) {
            posted += showBudgetAlerts(context, budgets.body());
        }

        Map<String, String> query = new HashMap<>();
        query.put("limit", "100");
        Response<Map<String, Object>> recurring = api.getRecurring(bearerToken, query).execute();
        if (!recurring.isSuccessful()) {
            throw new IOException("GET /api/recurring -> HTTP " + recurring.code());
        }
        if (recurring.body() != null) {
            posted += showRecurringDue(context, recurring.body());
        }
        return posted;
    }

    /** Ngân sách đã chạm ngưỡng cảnh báo hoặc vượt hạn mức. */
    private static void checkBudgetAlerts(final Context context, ApiService api, String bearerToken) {
        api.getBudgetAlerts(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                showBudgetAlerts(context, response.body());
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                // Không có mạng: bỏ qua lượt kiểm tra này
            }
        });
    }

    /** Hiện thông báo cho từng ngân sách chạm ngưỡng trong body của /api/budgets/alerts. */
    private static int showBudgetAlerts(Context context, Map<String, Object> body) {
        List<Map<String, Object>> alerts = new ArrayList<>();
        UiUtils.collectList(body, "alerts", alerts);

        int posted = 0;
        for (Map<String, Object> alert : alerts) {
            int budgetId = UiUtils.parseInt(alert.get("budget_id"), 0);
            if (budgetId <= 0) continue;
            boolean exceeded = "EXCEEDED".equals(String.valueOf(alert.get("level")));
            String message = alert.get("message") == null
                    ? "Ngân sách " + alert.get("category_name") + " đã dùng " + alert.get("percent_used") + "%"
                    : String.valueOf(alert.get("message"));

            postNotification(context, BUDGET_NOTIFICATION_BASE + budgetId,
                    exceeded ? "Đã vượt ngân sách" : "Sắp vượt ngân sách", message);
            posted++;
        }
        return posted;
    }

    /** Giao dịch định kỳ có ngày chạy kế tiếp đã tới hoặc đã qua. */
    private static void checkRecurringDue(final Context context, ApiService api, String bearerToken) {
        Map<String, String> query = new HashMap<>();
        query.put("limit", "100");

        api.getRecurring(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                showRecurringDue(context, response.body());
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                // Không có mạng: bỏ qua lượt kiểm tra này
            }
        });
    }

    /** Hiện thông báo cho từng giao dịch định kỳ đã tới hạn trong body của /api/recurring. */
    private static int showRecurringDue(Context context, Map<String, Object> body) {
        List<Map<String, Object>> items = new ArrayList<>();
        UiUtils.collectList(body, "recurring", items);

        int posted = 0;
        String today = UiUtils.today();
        for (Map<String, Object> item : items) {
            int recurringId = UiUtils.parseInt(item.get("recurring_id"), 0);
            String nextRun = item.get("next_run_date") == null
                    ? null
                    : String.valueOf(item.get("next_run_date"));
            if (recurringId <= 0 || nextRun == null || nextRun.length() < 10) continue;
            nextRun = nextRun.substring(0, 10);
            String tomorrow = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    .format(new java.util.Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L));
            if (nextRun.compareTo(tomorrow) > 0) continue;

            String note = item.get("note") == null ? "" : String.valueOf(item.get("note"));
            String text = item.get("category_name") + " " + UiUtils.money(item.get("amount"))
                    + " tới hạn ngày " + nextRun
                    + (note.isEmpty() ? "" : " (" + note + ")");

            postNotification(context, RECURRING_NOTIFICATION_BASE + recurringId,
                    nextRun.equals(today) ? "Khoản thanh toán đến hạn hôm nay" : "Nhắc khoản thanh toán ngày mai", text);
            posted++;
        }
        return posted;
    }

    /** Hiện một thông báo; bấm vào mở màn hình chính. */
    @SuppressLint("MissingPermission")
    private static void postNotification(Context context, int id, String title, String text) {
        if (!canNotify(context)) return;

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notify_alert)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        NotificationManagerCompat.from(context).notify(id, builder.build());
    }
}
