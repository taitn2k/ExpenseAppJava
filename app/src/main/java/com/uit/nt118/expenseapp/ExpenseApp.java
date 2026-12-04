package com.uit.nt118.expenseapp;

import android.app.Application;

/** Khởi tạo tầng mạng với Application context để interceptor đọc được phiên đăng nhập. */
public class ExpenseApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ApiClient.init(this);
    }
}
