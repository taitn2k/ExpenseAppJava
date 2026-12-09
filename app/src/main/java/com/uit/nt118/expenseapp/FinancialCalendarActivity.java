package com.uit.nt118.expenseapp;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.CalendarView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Lịch giao dịch, kỳ định kỳ sắp tới và ngày đến hạn khoản nợ. */
public class FinancialCalendarActivity extends BaseActivity {
    private static class FinancialEvent {
        String date, title, detail;
        FinancialEvent(String date, String title, String detail) {
            this.date = date;
            this.title = title;
            this.detail = detail;
        }
    }

    private final List<FinancialEvent> events = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView summary;
    private ProgressBar progress;
    private Calendar selected = Calendar.getInstance();
    private int loadedYear = -1, loadedMonth = -1;
    private int pendingSources;
    private int loadGeneration;
    private String selectedDate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_financial_calendar);
        if (!requireSession()) return;
        setScreenTitle("Lịch tài chính");

        summary = findViewById(R.id.tvCalendarSummary);
        progress = findViewById(R.id.calendarProgress);
        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.calendarEvents)).setAdapter(adapter);

        CalendarView calendar = findViewById(R.id.calendarView);
        calendar.setOnDateChangeListener((view, year, month, day) -> {
            selected.set(year, month, day);
            selectedDate = date(selected);
            renderSelectedDay();
            if (loadedYear != year || loadedMonth != month) loadMonth(year, month);
        });
        selectedDate = date(selected);
        loadMonth(selected.get(Calendar.YEAR), selected.get(Calendar.MONTH));
    }

    private String date(Calendar value) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(value.getTime());
    }

    private void loadMonth(int year, int month) {
        int generation = ++loadGeneration;
        loadedYear = year;
        loadedMonth = month;
        events.clear();
        rows.clear();
        adapter.notifyDataSetChanged();
        progress.setVisibility(android.view.View.VISIBLE);
        Calendar first = Calendar.getInstance();
        first.set(year, month, 1);
        String from = date(first);
        first.set(Calendar.DAY_OF_MONTH, first.getActualMaximum(Calendar.DAY_OF_MONTH));
        String to = date(first);

        pendingSources = 3;
        loadTransactionPage(from, to, 1, generation);

        Map<String, String> recurringQuery = new HashMap<>();
        recurringQuery.put("limit", "100");
        api.getRecurring(bearerToken, recurringQuery).enqueue(new Callback<Map<String, Object>>() {
            @Override public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (generation != loadGeneration) return;
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    List<Map<String, Object>> items = new ArrayList<>();
                    UiUtils.collectList(response.body(), "recurring", items);
                    for (Map<String, Object> item : items) {
                        String when = day(item.get("next_run_date"));
                        for (int occurrence = 0; !when.isEmpty() && when.compareTo(to) <= 0 && occurrence < 500; occurrence++) {
                            if (when.compareTo(from) >= 0) {
                                String type = "INCOME".equalsIgnoreCase(String.valueOf(item.get("type"))) ? "Thu định kỳ" : "Chi định kỳ";
                                String currency = String.valueOf(item.get("currency") == null ? "VND" : item.get("currency"));
                                events.add(new FinancialEvent(when, type + ": " + UiUtils.formatMoney(item.get("amount"), currency),
                                        String.valueOf(item.get("note") == null ? item.get("category_name") : item.get("note"))));
                            }
                            when = nextRecurringDate(when, String.valueOf(item.get("frequency")), UiUtils.parseInt(item.get("interval_count"), 1));
                        }
                    }
                }
                sourceDone(generation);
            }
            @Override public void onFailure(Call<Map<String, Object>> call, Throwable t) { if (generation == loadGeneration) sourceDone(generation); }
        });

        Map<String, String> debtQuery = new HashMap<>();
        debtQuery.put("status", "OPEN");
        debtQuery.put("limit", "100");
        api.getDebts(bearerToken, debtQuery).enqueue(new Callback<Map<String, Object>>() {
            @Override public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (generation != loadGeneration) return;
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    List<Map<String, Object>> items = new ArrayList<>();
                    UiUtils.collectList(response.body(), "debts", items);
                    for (Map<String, Object> item : items) {
                        Object due = item.get("next_due_date") == null ? item.get("due_date") : item.get("next_due_date");
                        String when = day(due);
                        if (due != null && when.compareTo(from) >= 0 && when.compareTo(to) <= 0) {
                            String direction = "LENT".equalsIgnoreCase(String.valueOf(item.get("direction"))) ? "Thu hồi nợ" : "Trả nợ";
                            events.add(new FinancialEvent(when, direction + ": " + UiUtils.formatMoney(item.get("remaining_amount"), String.valueOf(item.get("currency"))),
                                    String.valueOf(item.get("counterparty"))));
                        }
                    }
                }
                sourceDone(generation);
            }
            @Override public void onFailure(Call<Map<String, Object>> call, Throwable t) { if (generation == loadGeneration) sourceDone(generation); }
        });
    }

    private void loadTransactionPage(String from, String to, int page, int generation) {
        Map<String, String> filters = new HashMap<>();
        filters.put("from", from);
        filters.put("to", to);
        filters.put("page", String.valueOf(page));
        filters.put("limit", "100");
        api.getTransactions(bearerToken, filters).enqueue(new Callback<Map<String, Object>>() {
            @Override public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (generation != loadGeneration) return;
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    List<Map<String, Object>> items = new ArrayList<>();
                    UiUtils.collectList(response.body(), "transactions", items);
                    for (Map<String, Object> item : items) {
                        String when = day(item.get("transaction_date"));
                        String type = "INCOME".equalsIgnoreCase(String.valueOf(item.get("type"))) ? "Thu" : "Chi";
                        String currency = String.valueOf(item.get("currency") == null ? "VND" : item.get("currency"));
                        String amount = UiUtils.formatMoney(item.get("amount"), currency);
                        events.add(new FinancialEvent(when, type + ": " + amount,
                                String.valueOf(item.get("note") == null ? item.get("category_name") : item.get("note"))));
                    }
                    int totalPages = UiUtils.parseInt(response.body().get("total_pages"), page);
                    if (page < totalPages) {
                        loadTransactionPage(from, to, page + 1, generation);
                        return;
                    }
                }
                sourceDone(generation);
            }
            @Override public void onFailure(Call<Map<String, Object>> call, Throwable t) { if (generation == loadGeneration) sourceDone(generation); }
        });
    }

    private String nextRecurringDate(String value, String frequency, int interval) {
        try {
            java.text.SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setLenient(false);
            Calendar next = Calendar.getInstance();
            next.setTime(format.parse(value));
            int step = Math.max(1, interval);
            String normalized = frequency.toUpperCase(Locale.US);
            if ("DAILY".equals(normalized)) next.add(Calendar.DAY_OF_MONTH, step);
            else if ("WEEKLY".equals(normalized)) next.add(Calendar.DAY_OF_MONTH, 7 * step);
            else if ("MONTHLY".equals(normalized) || "YEARLY".equals(normalized)) {
                int originalDay = next.get(Calendar.DAY_OF_MONTH);
                next.set(Calendar.DAY_OF_MONTH, 1);
                next.add(Calendar.MONTH, "YEARLY".equals(normalized) ? 12 * step : step);
                next.set(Calendar.DAY_OF_MONTH, Math.min(originalDay, next.getActualMaximum(Calendar.DAY_OF_MONTH)));
            }
            else return "";
            return format.format(next.getTime());
        } catch (Exception e) {
            return "";
        }
    }

    private String day(Object value) {
        if (value == null) return "";
        String text = String.valueOf(value);
        return text.length() >= 10 ? text.substring(0, 10) : text;
    }

    private void sourceDone(int generation) {
        if (generation != loadGeneration) return;
        pendingSources--;
        if (pendingSources <= 0) {
            progress.setVisibility(android.view.View.GONE);
            renderSelectedDay();
        }
    }

    private void renderSelectedDay() {
        rows.clear();
        int count = 0;
        Collections.sort(events, Comparator.comparing(event -> event.date));
        for (FinancialEvent event : events) {
            if (event.date.equals(selectedDate)) {
                rows.add(event.title + "\n   " + event.detail);
                count++;
            }
        }
        if (count == 0) rows.add("Không có sự kiện tài chính trong ngày này.");
        adapter.notifyDataSetChanged();
        summary.setText("Sự kiện ngày " + selectedDate + ": " + count + " • lịch sử giao dịch, khoản định kỳ và nợ đến hạn");
    }
}
