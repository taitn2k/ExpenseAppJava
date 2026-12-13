package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Các tính năng ít dùng được nhóm theo kế hoạch, khoản nợ và quản lý ứng dụng. */
public class MoreActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_more);
        if (!requireSession()) return;
        setScreenTitle("Thêm tính năng");
        // Màn hình này chỉ là danh sách tính năng nên "tải lại" chính là đẩy dữ liệu offline đang chờ.
        addHeaderAction(R.drawable.ic_refresh, "Đồng bộ lại", v -> syncManager.sync((pushed, failed, cached, online) ->
                toast(online ? "Đã đồng bộ · " + pushed + " mục đã gửi" : "Không có mạng · dữ liệu sẽ đồng bộ khi trực tuyến")));

        LinearLayout planning = findViewById(R.id.groupPlanning);
        addRow(planning, R.drawable.ic_more_calendar, "Lịch tài chính", FinancialCalendarActivity.class);
        addRow(planning, R.drawable.ic_more_budget, "Ngân sách", BudgetsActivity.class);
        addRow(planning, R.drawable.ic_more_recurring, "Giao dịch định kỳ", RecurringActivity.class);
        addRow(planning, R.drawable.ic_more_goal, "Mục tiêu tiết kiệm", GoalsActivity.class);

        LinearLayout debtAnalysis = findViewById(R.id.groupDebtAnalysis);
        addRow(debtAnalysis, R.drawable.ic_more_debt, "Nợ & cho vay", DebtsActivity.class);
        addRow(debtAnalysis, R.drawable.ic_more_networth, "Tài sản ròng", NetWorthActivity.class);
        addRow(debtAnalysis, R.drawable.ic_more_insight, "Gợi ý thông minh", InsightsActivity.class);

        LinearLayout accountData = findViewById(R.id.groupAccountData);
        addRowView(accountData, R.drawable.ic_more_sync, "Đồng bộ offline").setOnClickListener(v ->
                syncManager.sync((pushed, failed, cached, online) ->
                        toast(online ? "Đồng bộ xong · " + pushed + " mục đã gửi" : "Không có mạng · dữ liệu sẽ đồng bộ khi trực tuyến")));
        addRow(accountData, R.drawable.ic_more_feedback, "Phản hồi & báo lỗi", FeedbackActivity.class);
        addRow(accountData, R.drawable.ic_more_settings, "Cài đặt", SettingsActivity.class);
    }

    /** Thêm một dòng tính năng mở màn hình đích. */
    private void addRow(LinearLayout container, int iconRes, String label, Class<?> target) {
        addRowView(container, iconRes, label)
                .setOnClickListener(v -> startActivity(new Intent(this, target)));
    }

    /** Dựng một dòng tính năng: icon trong nền tròn, tên tính năng, mũi tên mờ. */
    private View addRowView(LinearLayout container, int iconRes, String label) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_more_row, container, false);
        ((ImageView) row.findViewById(R.id.ivRowIcon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.tvRowLabel)).setText(label);
        container.addView(row);
        return row;
    }
}
