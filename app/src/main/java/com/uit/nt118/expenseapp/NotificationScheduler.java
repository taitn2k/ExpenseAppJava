package com.uit.nt118.expenseapp;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

/**
 * Bật/tắt việc kiểm tra thông báo chạy nền (nhắc giao dịch định kỳ, cảnh báo ngân sách).
 *
 * schedule() gọi sau khi đăng nhập và mỗi lần mở màn hình chính; gọi nhiều lần cũng chỉ có một tác vụ
 * nhờ enqueueUniquePeriodicWork + KEEP. cancel() gọi khi kết thúc phiên - SessionManager.clear() đã
 * gọi sẵn nên mọi đường đăng xuất/hết hạn phiên đều tắt được việc chạy nền.
 *
 * WorkManager cho phép chu kỳ ngắn nhất là 15 phút; đây là mức sát nhất với nhu cầu nhắc trong ngày.
 * Muốn tắt hoàn toàn: đừng gọi schedule() nữa, hoặc thêm nút gọi cancel() trong màn hình cài đặt.
 */
public final class NotificationScheduler {

    private static final String WORK_NAME = "so-thu-chi-notification-check";
    private static final long INTERVAL_MINUTES = 15;

    private NotificationScheduler() {
    }

    /** Bật kiểm tra định kỳ khi có mạng; gọi lại nhiều lần không tạo thêm tác vụ. */
    public static void schedule(Context context) {
        if (context == null) return;

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                NotificationWorker.class, INTERVAL_MINUTES, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    /** Tắt kiểm tra định kỳ (đăng xuất, phiên hết hạn). */
    public static void cancel(Context context) {
        if (context == null) return;
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(WORK_NAME);
    }
}
