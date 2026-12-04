package com.uit.nt118.expenseapp;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.io.IOException;

/**
 * Kiểm tra nền: nhắc giao dịch định kỳ tới hạn và cảnh báo ngân sách ngay cả khi app đã đóng.
 * Ràng buộc "chỉ chạy khi có mạng" đặt ở NotificationScheduler, nên worker không phải tự kiểm tra
 * kết nối; chưa đăng nhập hoặc chưa được cấp quyền thông báo thì bỏ qua lượt này mà không báo lỗi.
 */
public class NotificationWorker extends Worker {

    private static final String TAG = "NotificationWorker";

    public NotificationWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        SessionManager session = new SessionManager(context);
        if (!session.hasSession() || !NotificationHelper.canNotify(context)) {
            return Result.success();
        }

        try {
            ApiService api = ApiClient.getClient().create(ApiService.class);
            int posted = NotificationHelper.checkNow(context, api, session.bearer());
            Log.i(TAG, "Kiểm tra nền xong: đã hiện " + posted + " thông báo");
            return Result.success();
        } catch (IOException e) {
            // Máy chủ đang ngủ hoặc mạng chập chờn: để WorkManager thử lại theo backoff
            Log.w(TAG, "Kiểm tra nền không gọi được máy chủ: " + e.getMessage());
            return Result.retry();
        }
    }
}
