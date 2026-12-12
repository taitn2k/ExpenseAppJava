package com.uit.nt118.expenseapp;

import android.os.Bundle;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Gợi ý tài chính theo luật: tỉ lệ tiết kiệm, chi tiêu so với tháng trước, danh mục chi nhiều
 * hoặc đang tăng liên tục, cảnh báo ngân sách và dự báo cuối tháng.
 */
public class InsightsActivity extends BaseActivity {

    private final List<Map<String, Object>> insights = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_screen);
        setScreenTitle("Gợi ý thông minh");
        if (!requireSession()) return;

        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.lvItems)).setAdapter(adapter);

        addAction("Tải lại gợi ý", v -> load(UiUtils.month()));
        addAction("Xem theo tháng khác", v -> showMonthDialog());

        load(UiUtils.month());
    }

    private void showMonthDialog() {
        final EditText etMonth = new EditText(this);
        etMonth.setHint("Tháng (yyyy-MM)");
        etMonth.setInputType(InputType.TYPE_CLASS_TEXT);
        etMonth.setText(UiUtils.month());

        UiUtils.styleDialogEditText(this, etMonth);
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetForm(this,
                "Xem gợi ý theo tháng", etMonth, "Xem", (sheet, button) -> {
                    load(etMonth.getText().toString().trim());
                    return true;
                }));
    }

    private void load(String month) {
        setLoading(true);
        Map<String, String> query = new HashMap<>();
        if (month != null && !month.trim().isEmpty()) {
            query.put("month", month.trim());
        }

        api.getInsights(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @SuppressWarnings("unchecked")
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được gợi ý", response);
                    return;
                }

                Map<String, Object> body = response.body();
                UiUtils.collectList(body, "insights", insights);

                rows.clear();
                for (Map<String, Object> insight : insights) {
                    StringBuilder line = new StringBuilder();
                    line.append(marker(String.valueOf(insight.get("level"))))
                            .append(" ").append(insight.get("title"))
                            .append("\n   ").append(insight.get("message"));
                    if (insight.get("amount") != null) {
                        line.append("\n   Số tiền liên quan: ").append(UiUtils.money(insight.get("amount")));
                    }
                    rows.add(line.toString());
                }
                List<Map<String, Object>> changes = new ArrayList<>();
                UiUtils.collectList(body, "category_changes", changes);
                if (!changes.isEmpty()) {
                    rows.add("CHI TĂNG THEO DANH MỤC SO VỚI THÁNG TRƯỚC");
                    for (Map<String, Object> change : changes) {
                        String percent = change.get("increase_percent") == null
                                ? " (tháng trước chưa phát sinh)"
                                : " (tăng " + change.get("increase_percent") + "%)";
                        rows.add("↑ " + change.get("name") + ": +" + UiUtils.money(change.get("increase_amount"))
                                + percent + "\n   Tháng này " + UiUtils.money(change.get("current_amount"))
                                + " | tháng trước " + UiUtils.money(change.get("previous_amount")));
                    }
                }
                adapter.notifyDataSetChanged();

                Map<String, Object> totals = body.get("totals") instanceof Map
                        ? (Map<String, Object>) body.get("totals") : new HashMap<>();
                String summary = "Tháng " + body.get("month")
                        + " | thu " + UiUtils.money(totals.get("income"))
                        + " - chi " + UiUtils.money(totals.get("expense"))
                        + " | tiết kiệm " + totals.get("savings_rate") + "%"
                        + "\nCảnh báo đỏ: " + body.get("alert_count")
                        + " | cảnh báo vàng: " + body.get("warning_count")
                        + " | tiềm năng tiết kiệm/năm: " + UiUtils.money(body.get("annual_savings_potential"));
                setSummary(summary);

                if (insights.isEmpty() && changes.isEmpty()) {
                    toast("Tháng này chưa có dữ liệu để gợi ý");
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private String marker(String level) {
        if ("ALERT".equals(level)) return "[GẤP]";
        if ("WARN".equals(level)) return "[CHÚ Ý]";
        if ("GOOD".equals(level)) return "[TỐT]";
        return "[THÔNG TIN]";
    }
}
