package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

/** Các tính năng ít dùng được nhóm theo kế hoạch, khoản nợ và quản lý ứng dụng. */
public class MoreActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_more);
        if (!requireSession()) return;
        setScreenTitle("Thêm tính năng");

        open(R.id.btnMoreCalendar, FinancialCalendarActivity.class);
        open(R.id.btnMoreBudgets, BudgetsActivity.class);
        open(R.id.btnMoreRecurring, RecurringActivity.class);
        open(R.id.btnMoreGoals, GoalsActivity.class);
        open(R.id.btnMoreDebts, DebtsActivity.class);
        open(R.id.btnMoreNetWorth, NetWorthActivity.class);
        open(R.id.btnMoreInsights, InsightsActivity.class);
        open(R.id.btnMoreSettings, SettingsActivity.class);
        findViewById(R.id.btnMoreSync).setOnClickListener(v -> syncManager.sync((pushed, failed, cached, online) ->
                toast(online ? "Đồng bộ xong · " + pushed + " mục đã gửi" : "Không có mạng · dữ liệu sẽ đồng bộ khi trực tuyến")));
    }

    private void open(int id, Class<?> target) {
        View button = findViewById(id);
        button.setOnClickListener(v -> startActivity(new Intent(this, target)));
    }
}
