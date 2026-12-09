package com.uit.nt118.expenseapp;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Tổng hợp tài sản ròng: số dư ví + khoản cho vay còn phải thu - khoản vay còn phải trả. */
public class NetWorthActivity extends BaseActivity {
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private int pending;
    private double walletTotalVnd;
    private double lentTotalVnd;
    private double borrowedTotalVnd;
    private Map<String, Double> rates = new HashMap<>();
    private String baseCurrency = "VND";
    private boolean failed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_screen);
        if (!requireSession()) return;
        setScreenTitle("Tài sản ròng");
        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.lvItems)).setAdapter(adapter);
        addAction("Làm mới", v -> load());
        load();
    }

    private void load() {
        pending = 0;
        failed = false;
        walletTotalVnd = lentTotalVnd = borrowedTotalVnd = 0;
        setLoading(true);
        api.getCurrencies(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    Map<String, Object> body = response.body();
                    if (body.get("base_currency") != null) baseCurrency = String.valueOf(body.get("base_currency"));
                    List<Map<String, Object>> currencies = new ArrayList<>();
                    UiUtils.collectList(body, "currencies", currencies);
                    for (Map<String, Object> currency : currencies) {
                        rates.put(String.valueOf(currency.get("code")), UiUtils.parseAmount(currency.get("rate_to_vnd")));
                    }
                    rates.putIfAbsent("VND", 1.0);
                } else failed = true;
                loadBalancesAndDebts();
            }
            @Override public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                failed = true;
                loadBalancesAndDebts();
            }
        });
    }

    private void loadBalancesAndDebts() {
        pending = 2;
        api.getWallets(bearerToken, new HashMap<>()).enqueue(new Callback<Map<String, Object>>() {
            @Override public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    walletTotalVnd = UiUtils.parseAmount(response.body().get("total_balance"));
                } else failed = true;
                done();
            }
            @Override public void onFailure(Call<Map<String, Object>> call, Throwable t) { failed = true; done(); }
        });

        Map<String, String> query = new HashMap<>();
        query.put("status", "OPEN");
        query.put("limit", "100");
        api.getDebts(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @Override public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    List<Map<String, Object>> debts = new ArrayList<>();
                    UiUtils.collectList(response.body(), "debts", debts);
                    for (Map<String, Object> debt : debts) {
                        String currency = String.valueOf(debt.get("currency") == null ? baseCurrency : debt.get("currency"));
                        Double rate = rates.get(currency);
                        if (rate == null || rate <= 0) {
                            failed = true;
                            continue;
                        }
                        double amount = UiUtils.parseAmount(debt.get("remaining_amount")) * rate;
                        if ("LENT".equalsIgnoreCase(String.valueOf(debt.get("direction")))) lentTotalVnd += amount;
                        else borrowedTotalVnd += amount;
                    }
                } else failed = true;
                done();
            }
            @Override public void onFailure(Call<Map<String, Object>> call, Throwable t) { failed = true; done(); }
        });
    }

    private void done() {
        pending--;
        if (pending != 0) return;
        setLoading(false);
        double net = walletTotalVnd + lentTotalVnd - borrowedTotalVnd;
        rows.clear();
        rows.add("SỐ DƯ VÍ\n   " + UiUtils.formatMoney(walletTotalVnd, "VND"));
        rows.add("CHO VAY CÒN PHẢI THU\n   +" + UiUtils.formatMoney(lentTotalVnd, "VND"));
        rows.add("KHOẢN VAY CÒN PHẢI TRẢ\n   -" + UiUtils.formatMoney(borrowedTotalVnd, "VND"));
        rows.add("TÀI SẢN RÒNG\n   " + UiUtils.formatMoney(net, "VND"));
        adapter.notifyDataSetChanged();
        setSummary(failed
                ? "Đang quy đổi về VND theo tỷ giá trong ứng dụng. Một số dữ liệu hoặc tỷ giá chưa tải được; tổng có thể chưa đầy đủ."
                : "Số dư ví + khoản cho vay còn phải thu − khoản vay còn phải trả. Quy đổi về VND theo tỷ giá hiện tại.");
    }
}
