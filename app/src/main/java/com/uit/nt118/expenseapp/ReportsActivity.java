package com.uit.nt118.expenseapp;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Bộ báo cáo: tổng quan, theo danh mục, theo tháng, so sánh kỳ trước, top chi, dự báo + xuất CSV/PDF. */
public class ReportsActivity extends BaseActivity {

    private static final String[] REPORT_TYPES = {
            "Tổng quan (dashboard)",
            "Theo danh mục",
            "Theo tháng",
            "So sánh kỳ trước",
            "Top khoản chi",
            "Dự báo cuối tháng",
            "Dòng tiền theo ngày"
    };

    private Spinner spType;
    private EditText etMonth;
    private TextView tvBody;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reports);
        setScreenTitle("Báo cáo - thống kê");
        if (!requireSession()) return;

        spType = findViewById(R.id.spReportType);
        etMonth = findViewById(R.id.etReportMonth);
        tvBody = findViewById(R.id.tvReportBody);

        spType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, REPORT_TYPES));
        spType.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) {
                loadReport(position);
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });

        addAction("Tải lại báo cáo", v -> loadReport(spType.getSelectedItemPosition()));
        addAction("Xuất CSV giao dịch (đã lọc)", v -> download("csv-transactions"));
        addAction("Xuất CSV báo cáo danh mục", v -> download("csv-categories"));
        addAction("Xuất PDF báo cáo tháng", v -> download("pdf-monthly"));

        loadReport(0);
    }

    private Map<String, String> query() {
        Map<String, String> query = new HashMap<>();
        String month = etMonth.getText().toString().trim();
        if (!month.isEmpty()) {
            query.put("month", month);
        }
        return query;
    }

    private void loadReport(int position) {
        setLoading(true);
        switch (position) {
            case 1:
                api.getReportCategories(bearerToken, query()).enqueue(handler("Báo cáo theo danh mục", body -> renderCategories(body)));
                break;
            case 2:
                api.getReportMonthly(bearerToken, query()).enqueue(handler("Báo cáo theo tháng", body -> renderMonthly(body)));
                break;
            case 3:
                api.getReportCompare(bearerToken, query()).enqueue(handler("So sánh với kỳ trước", body -> renderCompare(body)));
                break;
            case 4:
                api.getReportTopExpenses(bearerToken, query()).enqueue(handler("Top khoản chi", body -> renderTop(body)));
                break;
            case 5:
                api.getReportForecast(bearerToken, query()).enqueue(handler("Dự báo cuối tháng", body -> renderForecast(body)));
                break;
            case 6:
                api.getReportCashflow(bearerToken, query()).enqueue(handler("Dòng tiền theo ngày", body -> renderCashflow(body)));
                break;
            default:
                api.getDashboard(bearerToken, query()).enqueue(handler("Tổng quan", body -> renderDashboard(body)));
                break;
        }
    }

    private interface Renderer {
        String render(Map<String, Object> body);
    }

    /** Gọi API và đổ kết quả vào TextView theo hàm render. */
    private Callback<Map<String, Object>> handler(String title, Renderer renderer) {
        return new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được " + title, response);
                    return;
                }
                tvBody.setText(title + "\n\n" + renderer.render(response.body()));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        };
    }

    private String renderDashboard(Map<String, Object> body) {
        StringBuilder text = new StringBuilder();
        text.append("Hôm nay: ").append(body.get("today")).append(" | tháng ").append(body.get("month")).append("\n");
        text.append("Tổng tài sản: ").append(UiUtils.money(body.get("total_balance")))
                .append(" (").append(body.get("wallet_count")).append(" ví)\n");
        text.append("Tỉ lệ tiết kiệm tháng: ").append(body.get("savings_rate")).append("%\n\n");

        Map<String, Object> totals = asMap(body.get("month_totals"));
        text.append("Thu: ").append(UiUtils.money(totals.get("income")))
                .append(" | Chi: ").append(UiUtils.money(totals.get("expense")))
                .append(" | Chênh lệch: ").append(UiUtils.money(totals.get("net"))).append("\n\n");

        Map<String, Object> projection = asMap(body.get("projection"));
        text.append("Dự báo chi cả tháng: ").append(UiUtils.money(projection.get("projected_expense")))
                .append(" (chi trung bình ").append(UiUtils.money(projection.get("daily_average"))).append("/ngày)\n\n");

        List<Map<String, Object>> alerts = list(body.get("budget_alerts"));
        text.append("Cảnh báo ngân sách: ").append(alerts.size()).append("\n");
        for (Map<String, Object> alert : alerts) {
            text.append("  - ").append(alert.get("message")).append("\n");
        }

        Map<String, Object> debts = asMap(body.get("debt_totals"));
        text.append("\nNợ: cho vay còn ").append(UiUtils.money(asMap(debts.get("lent")).get("remaining")))
                .append(" | đi vay còn ").append(UiUtils.money(asMap(debts.get("borrowed")).get("remaining"))).append("\n");

        Map<String, Object> goals = asMap(body.get("goals_summary"));
        text.append("Mục tiêu: đã tiết kiệm ").append(UiUtils.money(goals.get("saved_total")))
                .append(" / ").append(UiUtils.money(goals.get("target_total"))).append("\n\n");

        text.append("Top danh mục chi:\n");
        for (Map<String, Object> item : list(body.get("top_categories"))) {
            text.append("  - ").append(item.get("name")).append(": ").append(UiUtils.money(item.get("total_amount"))).append("\n");
        }
        return text.toString();
    }

    private String renderCategories(Map<String, Object> body) {
        StringBuilder text = new StringBuilder("Kỳ " + body.get("from") + " -> " + body.get("to") + "\n");
        text.append("Tổng thu: ").append(UiUtils.money(body.get("total_income")))
                .append(" | Tổng chi: ").append(UiUtils.money(body.get("total_expense"))).append("\n\n");
        for (Map<String, Object> item : list(body.get("items"))) {
            text.append(item.get("name")).append(" (").append(item.get("type")).append("): ")
                    .append(UiUtils.money(item.get("total_amount")))
                    .append(" | ").append(item.get("transaction_count")).append(" giao dịch")
                    .append(" | TB ").append(UiUtils.money(item.get("average_amount"))).append("\n");
        }
        return text.toString();
    }

    private String renderMonthly(Map<String, Object> body) {
        StringBuilder text = new StringBuilder("Từ " + body.get("from") + " đến " + body.get("to") + "\n\n");
        for (Map<String, Object> item : list(body.get("months"))) {
            text.append(item.get("month")).append(": thu ").append(UiUtils.money(item.get("income")))
                    .append(", chi ").append(UiUtils.money(item.get("expense")))
                    .append(", chênh ").append(UiUtils.money(item.get("net")))
                    .append(" (").append(item.get("transaction_count")).append(" giao dịch)\n");
        }
        text.append("\nTrung bình thu: ").append(UiUtils.money(body.get("average_income")))
                .append(" | trung bình chi: ").append(UiUtils.money(body.get("average_expense"))).append("\n");
        Map<String, Object> best = asMap(body.get("best_month"));
        Map<String, Object> worst = asMap(body.get("worst_month"));
        if (!best.isEmpty()) text.append("Tháng tốt nhất: ").append(best.get("month")).append(" (").append(UiUtils.money(best.get("net"))).append(")\n");
        if (!worst.isEmpty()) text.append("Tháng kém nhất: ").append(worst.get("month")).append(" (").append(UiUtils.money(worst.get("net"))).append(")\n");
        return text.toString();
    }

    private String renderCompare(Map<String, Object> body) {
        Map<String, Object> current = asMap(body.get("current_period"));
        Map<String, Object> previous = asMap(body.get("previous_period"));
        Map<String, Object> change = asMap(body.get("change"));

        StringBuilder text = new StringBuilder();
        text.append("Kỳ này (").append(current.get("from")).append(" -> ").append(current.get("to")).append(")\n");
        text.append("  Thu ").append(compareMoney(current.get("income")))
                .append(" | Chi ").append(compareMoney(current.get("expense")))
                .append(" | Chênh ").append(compareMoney(current.get("net"))).append("\n\n");
        text.append("Kỳ trước (").append(previous.get("from")).append(" -> ").append(previous.get("to")).append(")\n");
        text.append("  Thu ").append(compareMoney(previous.get("income")))
                .append(" | Chi ").append(compareMoney(previous.get("expense"))).append("\n\n");
        text.append("Thay đổi: chi ").append(comparePercent(change.get("expense_percent"))).append(" (")
                .append(compareMoney(change.get("expense_diff"))).append("), thu ")
                .append(comparePercent(change.get("income_percent"))).append(" (")
                .append(compareMoney(change.get("income_diff"))).append(")\n\n");
        text.append("Danh mục biến động mạnh:\n");
        for (Map<String, Object> item : list(body.get("category_changes"))) {
            text.append("  - ").append(item.get("name")).append(": ")
                    .append(compareMoney(item.get("current_amount")))
                    .append(" so với ").append(compareMoney(item.get("previous_amount")))
                    .append(" (").append(comparePercent(item.get("change_percent"))).append(")\n");
        }
        return text.toString();
    }

    private String compareMoney(Object value) {
        double amount = 0;
        if (value instanceof Number) amount = ((Number) value).doubleValue();
        else if (value != null) {
            try { amount = Double.parseDouble(String.valueOf(value)); } catch (NumberFormatException ignored) { }
        }
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return format.format(amount) + " VND";
    }

    private String comparePercent(Object value) {
        return value == null ? "Mới (kỳ trước bằng 0)" : value + "%";
    }

    private String renderTop(Map<String, Object> body) {
        StringBuilder text = new StringBuilder();
        text.append("Top danh mục chi nhiều nhất:\n");
        for (Map<String, Object> item : list(body.get("top_categories"))) {
            text.append("  ").append(item.get("rank")).append(". ").append(item.get("name")).append(": ")
                    .append(UiUtils.money(item.get("total_amount")))
                    .append(" (").append(item.get("share_percent")).append("%)\n");
        }
        text.append("\nGiao dịch chi lớn nhất:\n");
        for (Map<String, Object> item : list(body.get("top_transactions"))) {
            text.append("  - ").append(item.get("transaction_date")).append(" | ")
                    .append(UiUtils.money(item.get("amount"))).append(" | ").append(item.get("category_name"))
                    .append(item.get("note") == null ? "" : " | " + item.get("note")).append("\n");
        }
        return text.toString();
    }

    private String renderForecast(Map<String, Object> body) {
        StringBuilder text = new StringBuilder();
        text.append("Tháng ").append(body.get("month")).append("\n");
        text.append("Đã chi: ").append(UiUtils.money(body.get("spent_so_far")))
                .append(" trong ").append(body.get("days_elapsed")).append("/").append(body.get("days_in_month")).append(" ngày\n");
        text.append("Trung bình/ngày: ").append(UiUtils.money(body.get("daily_average"))).append("\n");
        text.append("Dự báo cả tháng: ").append(UiUtils.money(body.get("projected_expense")))
                .append(" (còn ").append(body.get("days_left")).append(" ngày)\n\n");
        text.append("Dự báo theo danh mục:\n");
        for (Map<String, Object> item : list(body.get("by_category"))) {
            text.append("  - ").append(item.get("name")).append(": đã chi ").append(UiUtils.money(item.get("spent_so_far")))
                    .append(" -> dự báo ").append(UiUtils.money(item.get("projected_amount"))).append("\n");
        }
        List<Map<String, Object>> atRisk = list(body.get("budgets_at_risk"));
        if (!atRisk.isEmpty()) {
            text.append("\nNgân sách có nguy cơ vượt:\n");
            for (Map<String, Object> item : atRisk) {
                text.append("  - ").append(item.get("category_name")).append(": hạn mức ")
                        .append(UiUtils.money(item.get("limit"))).append(", dự báo ")
                        .append(UiUtils.money(item.get("projected_expense"))).append("\n");
            }
        }
        return text.toString();
    }

    private String renderCashflow(Map<String, Object> body) {
        StringBuilder text = new StringBuilder("Từ " + body.get("from") + " đến " + body.get("to") + "\n\n");
        for (Map<String, Object> item : list(body.get("days"))) {
            text.append(item.get("date")).append(": +").append(UiUtils.money(item.get("income")))
                    .append(" / -").append(UiUtils.money(item.get("expense")))
                    .append(" = ").append(UiUtils.money(item.get("net"))).append("\n");
        }
        return text.toString();
    }

    /** Tải file xuất (CSV/PDF) về thư mục riêng của app. */
    private void download(String kind) {
        setLoading(true);
        Call<ResponseBody> call;
        String filename;
        switch (kind) {
            case "csv-categories":
                call = api.exportCategoriesCsv(bearerToken, query());
                filename = "bao-cao-danh-muc.csv";
                break;
            case "pdf-monthly":
                call = api.exportMonthlyPdf(bearerToken, query());
                filename = "bao-cao-thang.pdf";
                break;
            default:
                call = api.exportTransactionsCsv(bearerToken, query());
                filename = "giao-dich.csv";
                break;
        }

        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không xuất được file", response);
                    return;
                }
                try {
                    String path = ApiClient.saveBody(ReportsActivity.this, response.body(), filename);
                    toast("Đã lưu file: " + path);
                } catch (Exception e) {
                    toast("Không ghi được file: " + e.getMessage());
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                if (item instanceof Map) {
                    result.add((Map<String, Object>) item);
                }
            }
        }
        return result;
    }
}
