package com.uit.nt118.expenseapp;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.widget.ArrayAdapter;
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

/** Giao dịch định kỳ; server tự sinh bằng cron mỗi ngày, ở đây có thể chạy sinh ngay. */
public class RecurringActivity extends BaseActivity {

    private final List<Map<String, Object>> items = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_screen);
        if (!requireSession()) return;

        ((TextView) findViewById(R.id.tvScreenTitle)).setText("Giao dịch định kỳ (cron tự sinh)");
        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.lvItems)).setAdapter(adapter);

        addAction("Thêm giao dịch định kỳ", v -> showCreateDialog());
        addAction("Sinh ngay các giao dịch tới hạn", v -> runNow());
        addAction("Bật/tắt giao dịch đang chọn", v -> {
            if (!items.isEmpty()) toggle(0);
        });

        ((ListView) findViewById(R.id.lvItems)).setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < items.size()) {
                showRuns(items.get(position));
            }
        });

        load();
    }

    private void load() {
        setLoading(true);
        api.getRecurring(bearerToken, new HashMap<>()).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được danh sách định kỳ", response);
                    return;
                }
                UiUtils.collectList(response.body(), "recurring", items);
                rows.clear();
                for (Map<String, Object> item : items) {
                    rows.add((Boolean.TRUE.equals(item.get("is_active")) ? "[ĐANG CHẠY] " : "[TẠM DỮNG] ")
                            + item.get("category_name")
                            + "\n   " + UiUtils.money(item.get("amount"))
                            + " | " + item.get("type")
                            + " | mỗi " + item.get("interval_count") + " " + item.get("frequency")
                            + "\n   Kỳ tới: " + item.get("next_run_date")
                            + (item.get("end_date") == null ? "" : " | kết thúc " + item.get("end_date")));
                }
                adapter.notifyDataSetChanged();
                setSummary("Tổng: " + items.size() + " lịch định kỳ");
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private void showCreateDialog() {
        LookupLoader.loadCategories(api, bearerToken, null, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> categories) {
                if (categories.isEmpty()) {
                    toast("Chưa có danh mục");
                    return;
                }
                final List<String> labels = new ArrayList<>();
                for (Map<String, Object> category : categories) {
                    labels.add(category.get("name") + " (" + category.get("type") + ")");
                }

                LinearLayout container = UiUtils.dialogContainer(RecurringActivity.this);
                final Spinner spCategory = new Spinner(RecurringActivity.this);
                spCategory.setAdapter(new ArrayAdapter<>(RecurringActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                UiUtils.styleDialogSpinner(RecurringActivity.this, spCategory);
                container.addView(spCategory);

                final EditText etAmount = new EditText(RecurringActivity.this);
                etAmount.setHint("Số tiền mỗi kỳ");
                etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(RecurringActivity.this, etAmount);
                container.addView(etAmount);

                final Spinner spFrequency = new Spinner(RecurringActivity.this);
                spFrequency.setAdapter(new ArrayAdapter<>(RecurringActivity.this, android.R.layout.simple_spinner_dropdown_item,
                        new String[]{"MONTHLY", "WEEKLY", "DAILY", "YEARLY"}));
                UiUtils.styleDialogSpinner(RecurringActivity.this, spFrequency);
                container.addView(spFrequency);

                final EditText etInterval = new EditText(RecurringActivity.this);
                etInterval.setHint("Lặp lại mỗi ... kỳ (mặc định 1)");
                etInterval.setInputType(InputType.TYPE_CLASS_NUMBER);
                UiUtils.styleDialogEditText(RecurringActivity.this, etInterval);
                container.addView(etInterval);

                final EditText etStart = new EditText(RecurringActivity.this);
                etStart.setHint("Ngày bắt đầu (yyyy-MM-dd)");
                etStart.setText(UiUtils.today());
                UiUtils.attachDatePicker(RecurringActivity.this, etStart);
                UiUtils.styleDialogEditText(RecurringActivity.this, etStart);
                container.addView(etStart);

                final EditText etNote = new EditText(RecurringActivity.this);
                etNote.setHint("Ghi chú (VD: Tiền trọ)");
                UiUtils.styleDialogEditText(RecurringActivity.this, etNote);
                container.addView(etNote);

                new AlertDialog.Builder(RecurringActivity.this)
                        .setTitle("Thêm giao dịch định kỳ")
                        .setView(container)
                        .setPositiveButton("Lưu", (dialog, which) -> {
                            int index = spCategory.getSelectedItemPosition();
                            Map<String, Object> category = categories.get(index);
                            double amount = UiUtils.parseAmount(etAmount.getText().toString());
                            if (amount <= 0) {
                                toast("Số tiền phải lớn hơn 0");
                                return;
                            }

                            Map<String, Object> payload = new HashMap<>();
                            payload.put("category_id", UiUtils.parseInt(category.get("category_id"), 0));
                            payload.put("type", String.valueOf(category.get("type")));
                            payload.put("amount", amount);
                            payload.put("frequency", String.valueOf(spFrequency.getSelectedItem()));
                            payload.put("interval_count", etInterval.getText().toString().trim().isEmpty()
                                    ? 1 : UiUtils.parseInt(etInterval.getText().toString(), 1));
                            payload.put("start_date", etStart.getText().toString().trim());
                            payload.put("note", etNote.getText().toString().trim());

                            api.createRecurring(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                                @Override
                                public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                    if (handleUnauthorized(response)) return;
                                    if (response.isSuccessful()) {
                                        toast("Đã tạo giao dịch định kỳ");
                                        load();
                                    } else {
                                        showApiError("Không tạo được", response);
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

    private void runNow() {
        setLoading(true);
        Map<String, Object> body = new HashMap<>();
        body.put("as_of", UiUtils.today());
        api.runRecurring(bearerToken, body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    toast("Đã xử lý " + response.body().get("processed") + " lịch, sinh "
                            + response.body().get("generated") + " giao dịch");
                    load();
                } else {
                    showApiError("Không chạy được", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private void toggle(int position) {
        Map<String, Object> item = items.get(position);
        int recurringId = UiUtils.parseInt(item.get("recurring_id"), 0);
        boolean active = Boolean.TRUE.equals(item.get("is_active"));

        Map<String, Object> payload = new HashMap<>();
        payload.put("is_active", !active);
        api.updateRecurring(bearerToken, recurringId, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    toast(active ? "Đã tạm dừng lịch định kỳ" : "Đã bật lại lịch định kỳ");
                    load();
                } else {
                    showApiError("Không cập nhật được", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private void showRuns(Map<String, Object> item) {
        int recurringId = UiUtils.parseInt(item.get("recurring_id"), 0);
        api.getRecurringRuns(bearerToken, recurringId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được lịch sử", response);
                    return;
                }
                List<Map<String, Object>> runs = new ArrayList<>();
                UiUtils.collectList(response.body(), "runs", runs);

                StringBuilder text = new StringBuilder();
                if (runs.isEmpty()) {
                    text.append("Chưa có lần sinh nào.");
                }
                for (Map<String, Object> run : runs) {
                    text.append("- ").append(run.get("run_date"))
                            .append(" | ").append(run.get("status"))
                            .append(run.get("amount") == null ? "" : " | " + UiUtils.money(run.get("amount")))
                            .append("\n");
                }

                new AlertDialog.Builder(RecurringActivity.this)
                        .setTitle("Lịch sử sinh giao dịch định kỳ")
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

    // dialogContainer moved to UiUtils
}
