package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.View;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.charts.Chart;
import com.github.mikephil.charting.charts.PieChart;
import com.github.mikephil.charting.components.AxisBase;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.formatter.ValueFormatter;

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

    /** Bảng màu cho các miếng bánh: tương phản trên nền tối, màu cuối dành cho nhóm "Khác". */
    private static final int[] PIE_COLORS = {
            Color.parseColor("#34D399"), Color.parseColor("#60A5FA"), Color.parseColor("#FBBF24"),
            Color.parseColor("#F87171"), Color.parseColor("#A78BFA"), Color.parseColor("#22D3EE"),
            Color.parseColor("#F472B6"), Color.parseColor("#4ADE80"), Color.parseColor("#FB923C"),
            Color.parseColor("#94A3B8")
    };

    /** Hai màu cho cột "kỳ này / kỳ trước" (không dùng màu thu chi vì hai cột là hai khoảng thời gian). */
    private static final int COLOR_CURRENT = Color.parseColor("#60A5FA");
    private static final int COLOR_PREVIOUS = Color.parseColor("#A78BFA");

    /** Số miếng bánh tối đa trước khi gộp phần nhỏ lại thành "Khác". */
    private static final int MAX_PIE_SLICES = 6;

    /** Loại báo cáo đang chọn (chỉ số trong REPORT_TYPES) và tháng đang xem. */
    private int selectedType = 0;
    private int reportYear;
    private int reportMonth;

    private LinearLayout chipRow;
    private TextView tvMonth;
    private SwipeRefreshLayout swipeRefresh;
    private android.widget.FrameLayout chartContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reports);
        setScreenTitle("Báo cáo - thống kê");
        if (!requireSession()) return;

        chipRow = findViewById(R.id.chipReportTypes);
        tvMonth = findViewById(R.id.tvReportMonth);
        swipeRefresh = findViewById(R.id.swipeRefresh);
        chartContainer = findViewById(R.id.chartContainer);

        // Hai hành động phụ nằm ở góc phải thanh tiêu đề để nhường chỗ cho biểu đồ.
        addHeaderAction(R.drawable.ic_export, "Xuất báo cáo (CSV/PDF)", v -> showExportDialog());
        addHeaderAction(R.drawable.ic_report_text, "Xem báo cáo chi tiết", v -> showDetailedTextReport());

        java.util.Calendar now = java.util.Calendar.getInstance();
        reportYear = now.get(java.util.Calendar.YEAR);
        reportMonth = now.get(java.util.Calendar.MONTH) + 1;
        updateMonthLabel();

        findViewById(R.id.btnPrevMonth).setOnClickListener(v -> shiftMonth(-1));
        findViewById(R.id.btnNextMonth).setOnClickListener(v -> shiftMonth(1));

        buildTypeChips();
        swipeRefresh.setColorSchemeColors(getColor(R.color.accent));
        swipeRefresh.setOnRefreshListener(() -> loadReport(selectedType));

        loadReport(selectedType);
    }

    /** Chọn tháng ngang: lùi/tiến một tháng rồi tải lại đúng loại báo cáo đang xem. */
    private void shiftMonth(int delta) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.set(reportYear, reportMonth - 1, 1);
        calendar.add(java.util.Calendar.MONTH, delta);
        reportYear = calendar.get(java.util.Calendar.YEAR);
        reportMonth = calendar.get(java.util.Calendar.MONTH) + 1;
        updateMonthLabel();
        loadReport(selectedType);
    }

    private void updateMonthLabel() {
        tvMonth.setText(String.format(Locale.US, "Tháng %02d/%d", reportMonth, reportYear));
    }

    /** Chip chọn loại báo cáo: cùng kiểu chip đang dùng ở bộ lọc màn hình chính. */
    private void buildTypeChips() {
        chipRow.removeAllViews();
        for (int i = 0; i < REPORT_TYPES.length; i++) {
            final int position = i;
            TextView chip = new TextView(this);
            chip.setText(REPORT_TYPES[i]);
            chip.setTextSize(13f);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.setMarginStart(dp(8));
            chip.setLayoutParams(params);
            chip.setOnClickListener(v -> selectType(position));
            chipRow.addView(chip);
        }
        applyChipState();
    }

    private void selectType(int position) {
        if (position == selectedType) return;
        selectedType = position;
        applyChipState();
        loadReport(position);
    }

    private void applyChipState() {
        for (int i = 0; i < chipRow.getChildCount(); i++) {
            TextView chip = (TextView) chipRow.getChildAt(i);
            boolean on = i == selectedType;
            chip.setBackgroundResource(on ? R.drawable.bg_chip_on : R.drawable.bg_chip_off);
            chip.setTextColor(getColor(on ? R.color.accent : R.color.text_secondary));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Hiển thị bottom sheet chọn cách xuất báo cáo */
    private void showExportDialog() {
        String[] options;
        if (selectedType == 1) {
            options = new String[]{"Xuất CSV danh mục", "Xuất PDF danh mục"};
        } else {
            options = new String[]{"Xuất CSV giao dịch", "Xuất PDF báo cáo"};
        }

        ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[options.length];
        for (int i = 0; i < options.length; i++) {
            final int which = i;
            actions[i] = (sheet, button) -> {
                if (which == 0) {
                    download("csv-transactions");
                } else if (selectedType == 0) {
                    download("pdf-monthly");
                } else {
                    download("csv-categories");
                }
                return true;
            };
        }
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Xuất báo cáo", null, options, actions, "Đóng"));
    }

    /** Hiển thị báo cáo chi tiết dạng văn bản */
    private void showDetailedTextReport() {
        setLoading(true);
        api.getDashboard(bearerToken, query()).enqueue(new retrofit2.Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, retrofit2.Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải báo cáo", response);
                    return;
                }
                Map<String, Object> body = response.body();
                // Dashboard chỉ trả from/to nằm trong month_totals, không có ở cấp ngoài.
                Map<String, Object> totals = asMap(body.get("month_totals"));
                String from = totals.get("from") != null
                        ? String.valueOf(totals.get("from"))
                        : String.valueOf(body.get("month"));
                String to = totals.get("to") != null
                        ? String.valueOf(totals.get("to"))
                        : String.valueOf(body.get("month"));
                StringBuilder text = new StringBuilder();
                text.append("=== BÁO CÁO CHI TIẾT ===\n\n");
                text.append("Kỳ báo cáo: ").append(from).append(" -> ").append(to).append("\n\n");
                text.append("Tổng thu: ").append(UiUtils.money(totals.get("income"))).append("\n");
                text.append("Tổng chi: ").append(UiUtils.money(totals.get("expense"))).append("\n");
                text.append("Chênh lệch: ").append(UiUtils.money(totals.get("net"))).append("\n\n");
                // top_categories của dashboard không có share_percent; top_expenses mới có.
                text.append("Danh mục chi:\n");
                for (Map<String, Object> item : list(body.get("top_expenses"))) {
                    text.append("  - ").append(item.get("name")).append(": ")
                            .append(UiUtils.money(item.get("total_amount"))).append(" (").append(item.get("share_percent")).append("%)\n");
                }
                // Bỏ phần "Dòng tiền theo ngày": dashboard không trả dữ liệu này (dùng báo cáo Dòng tiền).

                // Chuyển đến activity mới hiển thị báo cáo chi tiết
                Intent intent = new Intent(ReportsActivity.this, DetailReportActivity.class);
                intent.putExtra("report_text", text.toString());
                intent.putExtra("report_period", "Tháng hiện tại: " + from + " - " + to);
                startActivity(intent);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    /** Hiển thị thông báo bằng bottom sheet */
    private void showMessageSheet(String title, String message) {
        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetMessage(this, title, message));
    }

    /** Bộ lọc dùng chung cho mọi báo cáo và cho file xuất: đúng tháng đang chọn. */
    private Map<String, String> query() {
        Map<String, String> query = new HashMap<>();
        query.put("month", String.format(Locale.US, "%04d-%02d", reportYear, reportMonth));
        return query;
    }

    private void loadReport(int position) {
        setLoading(true);
        switch (position) {
            case 1:
                api.getReportCategories(bearerToken, query()).enqueue(chartHandler("Báo cáo theo danh mục", this::renderCategoryPieChart));
                break;
            case 2:
                api.getReportMonthly(bearerToken, query()).enqueue(chartHandler("Báo cáo theo tháng", this::renderMonthlyBarChart));
                break;
            case 3:
                api.getReportCompare(bearerToken, query()).enqueue(chartHandler("So sánh với kỳ trước", this::renderCompareBarChart));
                break;
            case 4:
                api.getReportTopExpenses(bearerToken, query()).enqueue(chartHandler("Top khoản chi", this::renderTopPieChart));
                break;
            case 5:
                api.getReportForecast(bearerToken, query()).enqueue(chartHandler("Dự báo cuối tháng", this::renderForecastChart));
                break;
            case 6:
                api.getReportCashflow(bearerToken, query()).enqueue(chartHandler("Dòng tiền theo ngày", this::renderCashflowChart));
                break;
            default:
                api.getDashboard(bearerToken, query()).enqueue(chartHandler("Tổng quan", this::renderDashboardPieChart));
                break;
        }
    }

    /** Tải xong (kể cả khi lỗi) thì tắt vòng xoay của thao tác vuốt xuống. */
    @Override
    protected void setLoading(boolean loading) {
        super.setLoading(loading);
        if (!loading && swipeRefresh != null) {
            swipeRefresh.setRefreshing(false);
        }
    }

    private interface ChartRenderer {
        void render(Map<String, Object> body);
    }

    /** Gọi API và vẽ biểu đồ theo hàm render. */
    private Callback<Map<String, Object>> chartHandler(String title, ChartRenderer renderer) {
        return new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được " + title, response);
                    return;
                }
                chartContainer.removeAllViews();
                renderer.render(response.body());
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

    private static float toFloat(Object val) {
        if (val instanceof Number) return ((Number) val).floatValue();
        if (val != null) {
            try { return Float.parseFloat(String.valueOf(val)); } catch (NumberFormatException ignored) {}
        }
        return 0f;
    }

    /**
     * Biểu đồ bánh (donut) đọc được trên nền tối: sắp xếp giảm dần, gộp danh mục nhỏ thành "Khác",
     * mọi miếng đều có nhãn % (miếng dưới 1% ghi "<1%"), chú giải ghi kèm số tiền nên không phải dò màu.
     * Ở giữa là tổng thu và tổng chi lấy từ API; không có số tổng nào thì lấy tổng của chính các miếng.
     */
    private PieChart buildDonutChart(List<Map<String, Object>> items, String nameKey, String amountKey,
                                     Float totalIncome, Float totalExpense) {
        List<String> names = new ArrayList<>();
        List<Float> amounts = new ArrayList<>();
        for (Map<String, Object> item : items) {
            float value = toFloat(item.get(amountKey));
            if (value > 0) {
                names.add(String.valueOf(item.get(nameKey)));
                amounts.add(value);
            }
        }

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < amounts.size(); i++) order.add(i);
        order.sort((a, b) -> Float.compare(amounts.get(b), amounts.get(a)));

        double total = 0;
        for (float value : amounts) total += value;

        List<PieEntry> entries = new ArrayList<>();
        double others = 0;
        for (int i = 0; i < order.size(); i++) {
            int index = order.get(i);
            float value = amounts.get(index);
            if (i < MAX_PIE_SLICES) {
                entries.add(new PieEntry(share(value, total), names.get(index) + " · " + compactMoney(value)));
            } else {
                others += value;
            }
        }
        if (others > 0) {
            entries.add(new PieEntry(share(others, total), "Khác · " + compactMoney((float) others)));
        }
        // Biểu đồ rỗng chỉ có một miếng xám nên không vẽ nhãn "100%" vô nghĩa.
        boolean hasData = !entries.isEmpty();
        if (!hasData) {
            entries.add(new PieEntry(100f, "Chưa có dữ liệu"));
        }

        PieDataSet dataSet = new PieDataSet(entries, "");
        dataSet.setColors(PIE_COLORS);
        dataSet.setSliceSpace(2f);
        // Nhiều miếng thì chữ % phải nhỏ hơn mới không chồng lên nhau.
        dataSet.setValueTextSize(entries.size() > 4 ? 9f : 11f);
        dataSet.setValueTextColor(getColor(R.color.text_primary));
        dataSet.setValueFormatter(new SlicePercentFormatter());
        dataSet.setDrawValues(hasData);

        PieChart pieChart = new PieChart(this);
        pieChart.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        pieChart.getDescription().setEnabled(false);
        // Giá trị đã quy đổi sẵn sang % nên tắt usePercentValues: nhãn miếng bánh là số nguyên %,
        // còn chú giải giữ số tiền thật của từng danh mục.
        pieChart.setUsePercentValues(false);
        // Cố định biểu đồ: chạm vào không xoay nữa nên các nhãn % đứng yên, dễ đọc.
        pieChart.setRotationEnabled(false);
        pieChart.setDrawHoleEnabled(true);
        pieChart.setHoleColor(Color.TRANSPARENT);
        pieChart.setHoleRadius(50f);
        pieChart.setTransparentCircleRadius(0f);
        // Tên danh mục đã nằm trong chú giải kèm số tiền, không vẽ thêm trong miếng bánh cho khỏi chồng chữ.
        pieChart.setDrawEntryLabels(false);
        // Số ở giữa viết gọn ("4,5 tr") cho vừa lỗ tròn; số tiền đầy đủ đã có ở chú giải và báo cáo chi tiết.
        pieChart.setCenterText(donutCenterText(totalIncome, totalExpense, total));
        pieChart.setCenterTextSize(12f);
        pieChart.setCenterTextColor(getColor(R.color.text_primary));
        pieChart.setExtraOffsets(6f, 6f, 6f, 6f);
        pieChart.setNoDataText("Chưa có dữ liệu");
        pieChart.setNoDataTextColor(getColor(R.color.text_muted));
        applyChartLegend(pieChart);

        pieChart.setData(new PieData(dataSet));
        pieChart.invalidate();
        return pieChart;
    }

    /**
     * Biểu đồ cột nhóm hai chuỗi (Thu/Chi hoặc kỳ này/kỳ trước): trục tung rút gọn theo đơn vị tiền,
     * ẩn nhãn giá trị khi có quá nhiều cột để chữ không chồng lên nhau.
     */
    private BarChart buildGroupedBarChart(List<String> labels, List<Float> firstValues, List<Float> secondValues,
                                         String firstName, String secondName, int firstColor, int secondColor) {
        List<BarEntry> firstEntries = new ArrayList<>();
        List<BarEntry> secondEntries = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            firstEntries.add(new BarEntry(i, firstValues.get(i)));
            secondEntries.add(new BarEntry(i, secondValues.get(i)));
        }

        BarDataSet firstSet = new BarDataSet(firstEntries, firstName);
        firstSet.setColor(firstColor);
        BarDataSet secondSet = new BarDataSet(secondEntries, secondName);
        secondSet.setColor(secondColor);

        boolean showValues = labels.size() <= 6;
        BarDataSet[] sets = {firstSet, secondSet};
        for (BarDataSet set : sets) {
            set.setDrawValues(showValues);
            set.setValueTextSize(9f);
            set.setValueTextColor(getColor(R.color.text_primary));
            set.setValueFormatter(new BarValueFormatter());
        }

        float groupSpace = 0.24f;
        float barSpace = 0.04f;
        float barWidth = 0.34f;
        BarData data = new BarData(firstSet, secondSet);
        data.setBarWidth(barWidth);

        BarChart barChart = new BarChart(this);
        barChart.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        barChart.getDescription().setEnabled(false);
        barChart.setDrawGridBackground(false);
        barChart.setDrawBorders(false);
        barChart.setDrawValueAboveBar(true);
        barChart.setExtraOffsets(6f, 8f, 6f, 6f);
        barChart.setNoDataText("Chưa có dữ liệu");
        barChart.setNoDataTextColor(getColor(R.color.text_muted));
        applyChartLegend(barChart);
        barChart.setData(data);

        XAxis xAxis = barChart.getXAxis();
        xAxis.setValueFormatter(new IndexAxisValueFormatter(labels));
        xAxis.setGranularity(1f);
        xAxis.setCenterAxisLabels(true);
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setTextColor(getColor(R.color.text_secondary));
        xAxis.setTextSize(10f);
        xAxis.setDrawGridLines(false);
        xAxis.setAxisLineColor(getColor(R.color.border_surface));
        xAxis.setYOffset(6f);
        // Nhiều nhóm cột thì xoay nhãn để các mốc thời gian không đè lên nhau.
        xAxis.setLabelRotationAngle(labels.size() > 6 ? -45f : 0f);

        YAxis leftAxis = barChart.getAxisLeft();
        leftAxis.setAxisMinimum(0f);
        leftAxis.setGranularityEnabled(true);
        // Bốn nhãn là đủ và không đè lên nhau khi khung biểu đồ thấp.
        leftAxis.setLabelCount(4, false);
        leftAxis.setSpaceTop(16f);
        leftAxis.setTextColor(getColor(R.color.text_secondary));
        leftAxis.setTextSize(10f);
        leftAxis.setGridColor(getColor(R.color.border_surface));
        leftAxis.setGridLineWidth(0.6f);
        leftAxis.setDrawAxisLine(false);
        leftAxis.setValueFormatter(new MoneyLabelFormatter());
        barChart.getAxisRight().setEnabled(false);

        if (!labels.isEmpty()) {
            // Khung trục hoành phải phủ đúng số nhóm cột, nếu không nhóm cuối bị cắt mất một nửa.
            float groupWidth = data.getGroupWidth(groupSpace, barSpace);
            xAxis.setAxisMinimum(0f);
            xAxis.setAxisMaximum(groupWidth * labels.size());
            barChart.groupBars(0f, groupSpace, barSpace);
        }

        barChart.invalidate();
        return barChart;
    }

    /** Chú giải dùng chung: chữ xám nhạt, chấm tròn, tự xuống dòng khi tên danh mục dài. */
    private void applyChartLegend(Chart<?> chart) {
        Legend legend = chart.getLegend();
        legend.setTextColor(getColor(R.color.text_secondary));
        legend.setTextSize(11f);
        legend.setWordWrapEnabled(true);
        legend.setForm(Legend.LegendForm.CIRCLE);
        legend.setFormSize(9f);
        legend.setFormToTextSpace(5f);
        legend.setXEntrySpace(12f);
        legend.setYEntrySpace(4f);
        legend.setOrientation(Legend.LegendOrientation.HORIZONTAL);
        legend.setHorizontalAlignment(Legend.LegendHorizontalAlignment.CENTER);
        legend.setVerticalAlignment(Legend.LegendVerticalAlignment.BOTTOM);
        legend.setDrawInside(false);
        legend.setMaxSizePercent(0.9f);
    }

    /**
     * Chữ ở giữa lỗ tròn: mỗi dòng một tổng số tiền (thu, chi). Không có số tổng nào thì lấy tổng
     * của chính các miếng bánh làm một dòng "Tổng cộng".
     */
    private String donutCenterText(Float totalIncome, Float totalExpense, double sliceTotal) {
        StringBuilder text = new StringBuilder();
        if (totalIncome != null && totalIncome > 0f) {
            text.append("Thu ").append(compactMoney(totalIncome));
        }
        if (totalExpense != null && totalExpense > 0f) {
            if (text.length() > 0) text.append("\n");
            text.append("Chi ").append(compactMoney(totalExpense));
        }
        if (text.length() == 0) {
            return "Tổng cộng\n" + compactMoney((float) sliceTotal);
        }
        return text.toString();
    }

    /** Tỉ lệ phần trăm của một giá trị trong tổng; tổng bằng 0 thì trả 0 để khỏi chia cho 0. */
    private static float share(double value, double total) {
        return total <= 0 ? 0f : (float) (value * 100d / total);
    }

    /** Rút gọn số tiền cho nhãn biểu đồ: 1.500.000 -> "1,5 tr", 250.000 -> "250 k". */
    private static String compactMoney(float value) {
        double abs = Math.abs(value);
        String sign = value < 0 ? "-" : "";
        if (abs >= 1_000_000_000d) return sign + shortNumber(abs / 1_000_000_000d) + " tỷ";
        if (abs >= 1_000_000d) return sign + shortNumber(abs / 1_000_000d) + " tr";
        if (abs >= 1_000d) return sign + Math.round(abs / 1_000d) + " k";
        return sign + Math.round(abs);
    }

    /** 12 -> "12", 1.5 -> "1,5" (dấu phẩy thập phân kiểu Việt Nam). */
    private static String shortNumber(double value) {
        if (value == Math.rint(value)) return String.valueOf((long) value);
        return String.format(Locale.US, "%.1f", value).replace('.', ',');
    }

    /** Nhãn trục tung và nhãn giá trị trên cột: số tiền rút gọn. */
    private static class MoneyLabelFormatter extends ValueFormatter {
        @Override
        public String getFormattedValue(float value) {
            return compactMoney(value);
        }

        @Override
        public String getAxisLabel(float value, AxisBase axis) {
            return compactMoney(value);
        }
    }

    /** Nhãn giá trị trên cột: cột rỗng thì không ghi "0" cho khỏi rối biểu đồ. */
    private static class BarValueFormatter extends ValueFormatter {
        @Override
        public String getFormattedValue(float value) {
            return value == 0f ? "" : compactMoney(value);
        }
    }

    /**
     * Nhãn trong miếng bánh: miếng nào cũng có phần trăm, không bỏ trống miếng nhỏ nữa.
     * Miếng dưới 1% ghi "<1%" để không hiện thành "0%".
     */
    private static class SlicePercentFormatter extends ValueFormatter {
        @Override
        public String getPieLabel(float value, PieEntry pieEntry) {
            if (value <= 0f) return "";
            if (value < 1f) return "<1%";
            return String.format(Locale.US, "%.0f%%", value);
        }
    }

    private void renderDashboardPieChart(Map<String, Object> body) {
        Map<String, Object> totals = asMap(body.get("month_totals"));
        chartContainer.addView(buildDonutChart(list(body.get("top_categories")), "name", "total_amount",
                toFloat(totals.get("income")), toFloat(totals.get("expense"))));
    }

    private void renderCategoryPieChart(Map<String, Object> body) {
        chartContainer.addView(buildDonutChart(list(body.get("items")), "name", "total_amount",
                toFloat(body.get("total_income")), toFloat(body.get("total_expense"))));
    }

    private void renderMonthlyBarChart(Map<String, Object> body) {
        List<String> labels = new ArrayList<>();
        List<Float> income = new ArrayList<>();
        List<Float> expense = new ArrayList<>();
        for (Map<String, Object> item : list(body.get("months"))) {
            labels.add(String.valueOf(item.get("month")));
            income.add(toFloat(item.get("income")));
            expense.add(toFloat(item.get("expense")));
        }
        chartContainer.addView(buildGroupedBarChart(labels, income, expense, "Thu", "Chi",
                getColor(R.color.income), getColor(R.color.expense)));
    }

    private void renderCompareBarChart(Map<String, Object> body) {
        Map<String, Object> current = asMap(body.get("current_period"));
        Map<String, Object> previous = asMap(body.get("previous_period"));

        List<Float> currentValues = new ArrayList<>();
        currentValues.add(toFloat(current.get("income")));
        currentValues.add(toFloat(current.get("expense")));

        List<Float> previousValues = new ArrayList<>();
        previousValues.add(toFloat(previous.get("income")));
        previousValues.add(toFloat(previous.get("expense")));

        List<String> labels = new ArrayList<>();
        labels.add("Thu");
        labels.add("Chi");

        chartContainer.addView(buildGroupedBarChart(labels, currentValues, previousValues,
                "Kỳ này", "Kỳ trước", COLOR_CURRENT, COLOR_PREVIOUS));
    }

    private void renderTopPieChart(Map<String, Object> body) {
        // Báo cáo này chỉ có vài danh mục chi lớn nhất nên tổng ở giữa là tổng của chính các miếng.
        chartContainer.addView(buildDonutChart(list(body.get("top_categories")), "name", "total_amount",
                null, null));
    }

    private void renderForecastChart(Map<String, Object> body) {
        TextView tv = new TextView(this);
        tv.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        tv.setTextColor(getColor(R.color.text_secondary));
        tv.setTextSize(14f);
        tv.setLineSpacing(6f, 1f);
        tv.setPadding(16, 16, 16, 16);
        tv.setText(renderForecastText(body));
        chartContainer.addView(tv);
    }

    /** Dòng tiền theo ngày: cột nhóm Thu/Chi, bỏ những ngày không phát sinh để biểu đồ khỏi bị loãng. */
    private void renderCashflowChart(Map<String, Object> body) {
        List<String> labels = new ArrayList<>();
        List<Float> income = new ArrayList<>();
        List<Float> expense = new ArrayList<>();
        for (Map<String, Object> item : list(body.get("days"))) {
            float incomeValue = toFloat(item.get("income"));
            float expenseValue = toFloat(item.get("expense"));
            if (incomeValue == 0f && expenseValue == 0f) continue;
            labels.add(shortDate(String.valueOf(item.get("date"))));
            income.add(incomeValue);
            expense.add(expenseValue);
        }

        if (labels.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setTextColor(getColor(R.color.text_muted));
            tv.setTextSize(14f);
            tv.setText("Không có phát sinh trong kỳ");
            chartContainer.addView(tv);
            return;
        }

        chartContainer.addView(buildGroupedBarChart(labels, income, expense, "Thu", "Chi",
                getColor(R.color.income), getColor(R.color.expense)));
    }

    /** "2026-12-04" -> "04/12" cho nhãn trục hoành. */
    private static String shortDate(String isoDate) {
        String[] parts = String.valueOf(isoDate).split("-");
        return parts.length == 3 ? parts[2] + "/" + parts[1] : isoDate;
    }

    private String renderForecastText(Map<String, Object> body) {
        StringBuilder text = new StringBuilder();
        text.append("Dự báo tháng ").append(body.get("month")).append("\n");
        text.append("Đã chi: ").append(UiUtils.money(body.get("spent_so_far")))
                .append(" (").append(body.get("days_elapsed")).append("/").append(body.get("days_in_month")).append(" ngày)\n");
        text.append("Trung bình/ngày: ").append(UiUtils.money(body.get("daily_average"))).append("\n");
        text.append("Dự báo cả tháng: ").append(UiUtils.money(body.get("projected_expense"))).append("\n");
        return text.toString();
    }

    private String renderCashflowText(Map<String, Object> body) {
        StringBuilder text = new StringBuilder("Dòng tiền " + body.get("from") + " -> " + body.get("to") + "\n\n");
        for (Map<String, Object> item : list(body.get("days"))) {
            text.append(item.get("date")).append(": +").append(UiUtils.money(item.get("income")))
                    .append(" / -").append(UiUtils.money(item.get("expense"))).append("\n");
        }
        return text.toString();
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
