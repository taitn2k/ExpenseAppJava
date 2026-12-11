package com.uit.nt118.expenseapp;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Ngân sách theo danh mục và theo kỳ, kèm cảnh báo >= ngưỡng / vượt và rollover. */
public class BudgetsActivity extends BaseActivity {

    private final List<Map<String, Object>> budgets = new ArrayList<>();
    private final List<Map<String, Object>> alerts = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_screen);
        if (!requireSession()) return;

        ((TextView) findViewById(R.id.tvScreenTitle)).setText("Ngân sách theo danh mục");
        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.lvItems)).setAdapter(adapter);

        addAction("Thêm ngân sách", v -> showCreateDialog());
        addAction("Ngân sách chuyển tiếp (envelope)", v -> showEnvelopes());
        addAction("Xem danh sách cảnh báo", v -> showAlertsDialog());
        addAction("Xoá ngân sách đang chọn", v -> {
            if (!budgets.isEmpty()) confirmDelete(0);
        });

        ((ListView) findViewById(R.id.lvItems)).setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < budgets.size()) {
                confirmDelete(position);
            }
        });

        loadBudgets();
    }

    private void loadBudgets() {
        setLoading(true);
        api.getBudgets(bearerToken, new HashMap<>()).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được ngân sách", response);
                    return;
                }

                Map<String, Object> body = response.body();
                UiUtils.collectList(body, "budgets", budgets);
                UiUtils.collectList(body, "alerts", alerts);

                rows.clear();
                for (Map<String, Object> budget : budgets) {
                    String level = String.valueOf(budget.get("level"));
                    String marker = "OK".equals(level) ? "[OK]" : ("WARNING".equals(level) ? "[SẮP VƯỢT]" : "[ĐÃ VƯỢT]");
                    String line = marker + " " + budget.get("category_name") + " - " + budget.get("period")
                            + "\n   Đã chi " + UiUtils.money(budget.get("spent")) + " / " + UiUtils.money(budget.get("limit"))
                            + " (" + budget.get("percent_used") + "%)"
                            + "\n   Còn lại " + UiUtils.money(budget.get("remaining"))
                            + " | kỳ " + budget.get("period_start") + " -> " + budget.get("period_end")
                            + (Boolean.TRUE.equals(budget.get("rollover"))
                                ? " | rollover: +" + UiUtils.money(budget.get("rollover_in")) : "");
                    rows.add(line);
                }
                adapter.notifyDataSetChanged();

                if (budgets.isEmpty()) {
                    setSummary("Chưa có ngân sách nào. Bấm \"Thêm ngân sách\" để tạo.");
                } else {
                    setSummary("Số ngân sách đang cảnh báo: " + alerts.size());
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private void showAlertsDialog() {
        api.getBudgetAlerts(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được cảnh báo", response);
                    return;
                }
                List<Map<String, Object>> items = new ArrayList<>();
                UiUtils.collectList(response.body(), "alerts", items);

                StringBuilder text = new StringBuilder();
                if (items.isEmpty()) {
                    text.append("Chưa có ngân sách nào chạm ngưỡng cảnh báo.");
                }
                for (Map<String, Object> alert : items) {
                    text.append("- ").append(alert.get("message"))
                            .append(" (").append(alert.get("percent_used")).append("%)\n");
                }

                new AlertDialog.Builder(BudgetsActivity.this)
                        .setTitle("Cảnh báo ngân sách")
                        .setMessage(text.toString())
                        .setPositiveButton("Đóng", null)
                        .show();
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private void showCreateDialog() {
        LookupLoader.loadCategories(api, bearerToken, "EXPENSE", new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> items) {
                if (items.isEmpty()) {
                    toast("Chưa có danh mục chi tiêu");
                    return;
                }
                final List<String> labels = new ArrayList<>();
                for (Map<String, Object> category : items) {
                    labels.add(String.valueOf(category.get("name")));
                }

                LinearLayout container = UiUtils.dialogContainer(BudgetsActivity.this);
                final Spinner spCategory = new Spinner(BudgetsActivity.this);
                spCategory.setAdapter(new ArrayAdapter<>(BudgetsActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                UiUtils.styleDialogSpinner(BudgetsActivity.this, spCategory);
                container.addView(spCategory);

                final EditText etAmount = new EditText(BudgetsActivity.this);
                etAmount.setHint("Hạn mức (VD: 2000000)");
                etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(BudgetsActivity.this, etAmount);
                container.addView(etAmount);

                final Spinner spPeriod = new Spinner(BudgetsActivity.this);
                spPeriod.setAdapter(new ArrayAdapter<>(BudgetsActivity.this, android.R.layout.simple_spinner_dropdown_item,
                        new String[]{"MONTHLY", "WEEKLY", "QUARTERLY", "YEARLY"}));
                UiUtils.styleDialogSpinner(BudgetsActivity.this, spPeriod);
                container.addView(spPeriod);

                final EditText etThreshold = new EditText(BudgetsActivity.this);
                etThreshold.setHint("Ngưỡng cảnh báo % (mặc định 80)");
                etThreshold.setInputType(InputType.TYPE_CLASS_NUMBER);
                UiUtils.styleDialogEditText(BudgetsActivity.this, etThreshold);
                container.addView(etThreshold);

                final CheckBox cbRollover = new CheckBox(BudgetsActivity.this);
                cbRollover.setText("Cộng phần chưa dùng sang kỳ sau (rollover)");
                container.addView(cbRollover);

                new AlertDialog.Builder(BudgetsActivity.this)
                        .setTitle("Thêm ngân sách")
                        .setView(container)
                        .setPositiveButton("Lưu", (dialog, which) -> {
                            double amount = UiUtils.parseAmount(etAmount.getText().toString());
                            if (amount <= 0) {
                                toast("Hạn mức phải lớn hơn 0");
                                return;
                            }

                            Map<String, Object> payload = new HashMap<>();
                            payload.put("category_id", UiUtils.parseInt(items.get(spCategory.getSelectedItemPosition()).get("category_id"), 0));
                            payload.put("amount", amount);
                            payload.put("period", String.valueOf(spPeriod.getSelectedItem()));
                            payload.put("alert_threshold", etThreshold.getText().toString().trim().isEmpty()
                                    ? 80 : UiUtils.parseInt(etThreshold.getText().toString(), 80));
                            payload.put("rollover", cbRollover.isChecked());
                            payload.put("start_date", UiUtils.today());

                            api.createBudget(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                                @Override
                                public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                    if (handleUnauthorized(response)) return;
                                    if (response.isSuccessful()) {
                                        toast("Đã tạo ngân sách");
                                        loadBudgets();
                                    } else {
                                        showApiError("Không tạo được ngân sách", response);
                                    }
                                }

                                @Override
                                public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                                    showNetworkError("Lỗi mạng", t);
                                }
                            });
                        })
                        .setNegativeButton("Hủy", null)
                        .show();
            }

            @Override
            public void onError(String message) {
                toast("Không tải được danh mục: " + message);
            }
        });
    }

    private void confirmDelete(int position) {
        Map<String, Object> budget = budgets.get(position);
        int budgetId = UiUtils.parseInt(budget.get("budget_id"), 0);
        new AlertDialog.Builder(this)
                .setTitle("Xoá ngân sách")
                .setMessage("Xoá ngân sách cho \"" + budget.get("category_name") + "\"?")
                .setPositiveButton("Xoá", (dialog, which) -> api.deleteBudget(bearerToken, budgetId)
                        .enqueue(new Callback<Map<String, Object>>() {
                            @Override
                            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                if (handleUnauthorized(response)) return;
                                if (response.isSuccessful()) {
                                    toast("Đã xoá ngân sách");
                                    loadBudgets();
                                } else {
                                    showApiError("Không xoá được", response);
                                }
                            }

                            @Override
                            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                                showNetworkError("Lỗi mạng", t);
                            }
                        }))
                .setNegativeButton("Hủy", null)
                .show();
    }

    // dialogContainer moved to UiUtils

    /** Ngân sách chuyển tiếp: phần chưa dùng của nhiều kỳ trước cộng dồn vào kỳ đang xem. */
    private void showEnvelopes() {
        setLoading(true);
        Map<String, String> query = new HashMap<>();
        query.put("month", UiUtils.month());

        api.getBudgetEnvelopes(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được ngân sách chuyển tiếp", response);
                    return;
                }

                Map<String, Object> body = response.body();
                List<Map<String, Object>> envelopes = new ArrayList<>();
                UiUtils.collectList(body, "envelopes", envelopes);
                Map<String, Object> totals = UiUtils.asMap(body.get("totals"));

                StringBuilder text = new StringBuilder();
                text.append("Tháng ").append(body.get("month"))
                        .append(" | cộng dồn ").append(body.get("periods")).append(" kỳ trước\n\n");

                if (envelopes.isEmpty()) {
                    text.append("Chưa có ngân sách nào bật rollover.\n")
                            .append("Hãy tạo ngân sách và tick \"Cộng phần chưa dùng sang kỳ sau\".");
                }

                for (Map<String, Object> envelope : envelopes) {
                    text.append("- ").append(envelope.get("category_name"))
                            .append(" (").append(envelope.get("period")).append(")\n")
                            .append("   Gốc ").append(UiUtils.money(envelope.get("amount")))
                            .append(" + mang sang ").append(UiUtils.money(envelope.get("carry_in")))
                            .append(" = hạn mức ").append(UiUtils.money(envelope.get("limit"))).append("\n")
                            .append("   Đã chi ").append(UiUtils.money(envelope.get("spent")))
                            .append(" | còn ").append(UiUtils.money(envelope.get("remaining")))
                            .append(" (").append(envelope.get("percent_used")).append("%)\n");
                }

                if (!envelopes.isEmpty()) {
                    text.append("\nTổng hạn mức: ").append(UiUtils.money(totals.get("limit")))
                            .append(" | đã chi ").append(UiUtils.money(totals.get("spent")))
                            .append(" | còn ").append(UiUtils.money(totals.get("remaining")));
                }

                new AlertDialog.Builder(BudgetsActivity.this)
                        .setTitle("Ngân sách chuyển tiếp")
                        .setMessage(text.toString())
                        .setPositiveButton("Đóng", null)
                        .show();
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi mạng", t);
            }
        });
    }
}
