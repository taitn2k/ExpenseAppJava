package com.uit.nt118.expenseapp;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Khởi tạo tầng mạng với Application context để interceptor đọc được phiên đăng nhập. */
public class ExpenseApp extends Application {

    // Số màn hình đang hiển thị: dùng để chỉ hiện gợi ý "máy chủ đang khởi động" khi người dùng đang nhìn app
    private static int startedActivities = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        ApiClient.init(this);
        // Theo dõi Wi-Fi/4G ngay khi hệ thống đổi trạng thái, không chờ người dùng chạm vào app
        ConnectivityMonitor.init(this);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityStarted(Activity activity) {
                startedActivities++;
                ApiClient.setAppInForeground(true);
            }

            @Override
            public void onActivityStopped(Activity activity) {
                startedActivities = Math.max(0, startedActivities - 1);
                ApiClient.setAppInForeground(startedActivities > 0);
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityResumed(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
        // Đánh thức máy chủ Render ở luồng nền để lượt gọi đầu của người dùng không phải chờ cold start
        ApiClient.warmUp();
    }
}
