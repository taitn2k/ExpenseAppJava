package com.uit.nt118.expenseapp;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Nợ - cho vay có lãi suất, kỳ trả và lịch trả nợ từng kỳ. */
public class DebtsActivity extends BaseActivity {

    private final List<Map<String, Object>> debts = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    /** Chế độ xem đang chọn: false = khoản đang hoạt động, true = khoản đã tất toán. */
    private boolean showHistory;
    private TextView segmentActive;
    private TextView segmentHistory;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_screen);
        if (!requireSession()) return;

        ((TextView) findViewById(R.id.tvScreenTitle)).setText("Nợ - cho vay (lãi suất & kỳ trả)");
        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.lvItems)).setAdapter(adapter);

        attachDebtTabs();

        addAction("Thêm khoản nợ / cho vay", v -> showCreateDialog());
        addAction("Tính toán tất toán nợ", v -> showSettlementDialog());
        addAction("Xem lịch trả nợ", v -> pickDebt("Chọn khoản nợ để xem lịch trả", this::showSchedule));
        addAction("Ghi nhận trả nợ", v -> pickDebt("Chọn khoản nợ đang hoạt động để trả", this::showPayDialog, true));

        load();
    }

    /** Tính tổng tiền tất toán nợ và tiền trả mỗi kỳ cho tất cả khoản đang mở. */
    private void showSettlementDialog() {
        if (debts.isEmpty()) {
            toast("Chưa có khoản nợ nào");
            return;
        }

        double borrowedPayoff = 0;
        double borrowedPeriodic = 0;
        double lentPayoff = 0;
        double lentPeriodic = 0;
        int borrowedCount = 0;
        int lentCount = 0;

        StringBuilder detail = new StringBuilder();

        for (Map<String, Object> debt : debts) {
            if ("CLOSED".equals(String.valueOf(debt.get("status")))) continue;

            boolean lent = "LENT".equals(String.valueOf(debt.get("direction")));
            double remaining = UiUtils.parseAmount(debt.get("remaining_amount"));
            double nextPay = UiUtils.parseAmount(debt.get("next_payment"));

            if (lent) {
                lentCount++;
                lentPayoff += remaining;
                lentPeriodic += nextPay;
                detail.append("[CHO VAY] ").append(debt.get("counterparty")).append(": còn ").append(UiUtils.money(remaining)).append(" | kỳ tới ").append(UiUtils.money(nextPay)).append("\n");
            } else {
                borrowedCount++;
                borrowedPayoff += remaining;
                borrowedPeriodic += nextPay;
                detail.append("[ĐI VAY] ").append(debt.get("counterparty")).append(": còn ").append(UiUtils.money(remaining)).append(" | kỳ tới ").append(UiUtils.money(nextPay)).append("\n");
            }
        }

        StringBuilder text = new StringBuilder();
        text.append("=== TỔNG HỢP NỢ ĐANG MỞ ===\n\n");

        if (borrowedCount > 0) {
            text.append("📤 ĐI VAY (").append(borrowedCount).append(" khoản):\n").append("  Tổng phải tất toán: ").append(UiUtils.money(borrowedPayoff)).append("\n").append("  Tổng trả mỗi kỳ:  ").append(UiUtils.money(borrowedPeriodic)).append("\n\n");
        } else {
            text.append("📤 ĐI VAY: Không có khoản nào\n\n");
        }

        if (lentCount > 0) {
            text.append("📥 CHO VAY (").append(lentCount).append(" khoản):\n").append("  Tổng phải thu hết: ").append(UiUtils.money(lentPayoff)).append("\n").append("  Tổng thu mỗi kỳ:   ").append(UiUtils.money(lentPeriodic)).append("\n\n");
        } else {
            text.append("📥 CHO VAY: Không có khoản nào\n\n");
        }

        text.append("--- Chi tiết ---\n").append(detail);

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetMessage(this, "Tất toán nợ - tổng hợp", text.toString()));
    }

    private interface DebtAction {
        void run(Map<String, Object> debt);
    }

    private void load() {
        setLoading(true);
        loadDebtPage(1, new ArrayList<>());
    }

    private void loadDebtPage(int page, List<Map<String, Object>> loaded) {
        Map<String, String> query = new HashMap<>();
        query.put("page", String.valueOf(page));
        query.put("limit", "100");
        api.getDebts(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    setLoading(false);
                    showApiError("Không tải được khoản nợ", response);
                    return;
                }
                Map<String, Object> body = response.body();
                Object debtPage = body.get("debts");
                if (debtPage instanceof List) {
                    for (Object item : (List<?>) debtPage) {
                        if (item instanceof Map) loaded.add((Map<String, Object>) item);
                    }
                }
                int totalPages = UiUtils.parseInt(body.get("total_pages"), page);
                if (page < totalPages) {
                    loadDebtPage(page + 1, loaded);
                    return;
                }

                setLoading(false);
                debts.clear();
                debts.addAll(loaded);
                renderDebtSections();

                Map<String, Object> totals = body.get("totals") instanceof Map
                        ? (Map<String, Object>) body.get("totals") : new HashMap<>();
                setSummary("Chênh lệch cho vay - đi vay: " + UiUtils.money(totals.get("net")));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    /** Hai chế độ xem nằm ngay trên danh sách: khoản đang hoạt động và khoản đã tất toán. */
    private void attachDebtTabs() {
        LinearLayout host = findViewById(R.id.segmentHost);
        if (host == null) return;

        View tabs = getLayoutInflater().inflate(R.layout.view_debt_segments, host, false);
        host.addView(tabs);
        host.setVisibility(View.VISIBLE);

        segmentActive = tabs.findViewById(R.id.tvSegmentActive);
        segmentHistory = tabs.findViewById(R.id.tvSegmentHistory);
        segmentActive.setOnClickListener(v -> selectDebtView(false));
        segmentHistory.setOnClickListener(v -> selectDebtView(true));
    }

    /** Đổi nhóm đang xem: chỉ vẽ lại từ dữ liệu đã tải, không gọi lại server. */
    private void selectDebtView(boolean history) {
        if (showHistory == history) return;
        showHistory = history;
        renderDebtSections();
    }

    private void styleSegment(TextView segment, boolean selected) {
        segment.setBackgroundResource(selected ? R.drawable.bg_segment_selected : 0);
        segment.setTextColor(ContextCompat.getColor(this, selected ? R.color.text_on_accent : R.color.text_secondary));
        segment.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** Chỉ vẽ nhóm đang chọn; số lượng của cả hai nhóm hiện trên bộ chuyển. */
    private void renderDebtSections() {
        int activeCount = 0;
        int historyCount = 0;
        rows.clear();
        for (Map<String, Object> debt : debts) {
            boolean closed = "CLOSED".equals(String.valueOf(debt.get("status")));
            if (closed) historyCount++; else activeCount++;
            if (closed == showHistory) rows.add(formatDebt(debt));
        }
        if (rows.isEmpty()) {
            rows.add(showHistory
                    ? "Chưa có khoản nào được tất toán. Trả hết một khoản thì nó chuyển sang đây."
                    : "Chưa có khoản vay hoặc cho vay đang mở.");
        }
        paintSegments(activeCount, historyCount);
        adapter.notifyDataSetChanged();
    }

    private void paintSegments(int activeCount, int historyCount) {
        if (segmentActive == null) return;
        segmentActive.setText("Đang hoạt động · " + activeCount);
        segmentHistory.setText("Đã tất toán · " + historyCount);
        styleSegment(segmentActive, !showHistory);
        styleSegment(segmentHistory, showHistory);
    }

    private String formatDebt(Map<String, Object> debt) {
        boolean lent = "LENT".equals(String.valueOf(debt.get("direction")));
        String status = String.valueOf(debt.get("status"));
        return (lent ? "[CHO VAY] " : "[ĐI VAY] ") + debt.get("counterparty")
                + (Boolean.TRUE.equals(debt.get("overdue")) ? " [QUÁ HẠN]" : "")
                + "\n   Gốc " + UiUtils.money(debt.get("principal"))
                + " | lãi " + debt.get("interest_rate") + "%/năm (" + debt.get("interest_type") + ")"
                + "\n   Đã trả " + UiUtils.money(debt.get("paid_amount"))
                + " | còn " + UiUtils.money(debt.get("remaining_amount"))
                + " (" + debt.get("progress_percent") + "%)"
                + (debt.get("note") == null ? "" : "\n   " + debt.get("note"))
                + "\n   Kỳ " + debt.get("paid_installments") + "/" + debt.get("installment_count")
                + (debt.get("next_due_date") == null ? "" : " | kỳ tới " + debt.get("next_due_date")
                    + " - " + UiUtils.money(debt.get("next_payment")))
                + " | " + status;
    }

    private void pickDebt(String title, DebtAction action) {
        pickDebt(title, action, false);
    }

    private void pickDebt(String title, DebtAction action, boolean activeOnly) {
        List<Map<String, Object>> candidates = new ArrayList<>();
        for (Map<String, Object> debt : debts) {
            if (!activeOnly || "OPEN".equals(String.valueOf(debt.get("status")))) candidates.add(debt);
        }
        if (candidates.isEmpty()) {
            toast(activeOnly ? "Không có khoản đang hoạt động để trả" : "Chưa có khoản nợ nào");
            return;
        }
        List<String> labels = new ArrayList<>();
        for (Map<String, Object> debt : candidates) {
            labels.add(debt.get("counterparty") + " - " + UiUtils.money(debt.get("remaining_amount")));
        }
        ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            final Map<String, Object> picked = candidates.get(i);
            actions[i] = (sheet, button) -> {
                action.run(picked);
                return true;
            };
        }
        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetRows(this, title, null, labels.toArray(new String[0]), actions));
    }

    private void showCreateDialog() {
        LinearLayout container = UiUtils.dialogContainer(DebtsActivity.this);

        final EditText etCounterparty = new EditText(DebtsActivity.this);
        etCounterparty.setHint("Tên người vay / cho vay");
        UiUtils.styleCompactDialogEditText(DebtsActivity.this, etCounterparty);
        container.addView(etCounterparty);

        final Spinner spDirection = new Spinner(DebtsActivity.this);
        spDirection.setAdapter(new ArrayAdapter<>(DebtsActivity.this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"BORROWED - Tôi đi vay", "LENT - Tôi cho vay"}));
        UiUtils.styleCompactDialogSpinner(DebtsActivity.this, spDirection);
        container.addView(spDirection);

        final EditText etPrincipal = new EditText(DebtsActivity.this);
        etPrincipal.setHint("Số tiền gốc");
        etPrincipal.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        UiUtils.styleCompactDialogEditText(DebtsActivity.this, etPrincipal);
        container.addView(etPrincipal);

        final EditText etRate = new EditText(DebtsActivity.this);
        etRate.setHint("Lãi suất %/năm (bỏ trống = 0)");
        etRate.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        UiUtils.styleCompactDialogEditText(DebtsActivity.this, etRate);
        container.addView(etRate);

        final Spinner spInterestType = new Spinner(DebtsActivity.this);
        spInterestType.setAdapter(new ArrayAdapter<>(DebtsActivity.this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"SIMPLE - Lãi trên dư nợ giảm dần", "COMPOUND - Trả góp đều"}));
        UiUtils.styleCompactDialogSpinner(DebtsActivity.this, spInterestType);
        container.addView(spInterestType);

        final EditText etTerm = new EditText(DebtsActivity.this);
        etTerm.setHint("Kỳ hạn (tháng, 0 = trả một lần)");
        etTerm.setInputType(InputType.TYPE_CLASS_NUMBER);
        UiUtils.styleCompactDialogEditText(DebtsActivity.this, etTerm);
        container.addView(etTerm);

        final EditText etStart = new EditText(DebtsActivity.this);
        etStart.setHint("Ngày bắt đầu (yyyy-MM-dd)");
        etStart.setText(UiUtils.today());
        UiUtils.attachDatePicker(DebtsActivity.this, etStart);
        UiUtils.styleCompactDialogEditText(DebtsActivity.this, etStart);
        container.addView(etStart);

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Thêm khoản nợ / cho vay", container, "Lưu", (sheet, button) -> {
                    double principal = UiUtils.parseAmount(etPrincipal.getText().toString());
                    if (principal <= 0) {
                        toast("Số tiền gốc phải lớn hơn 0");
                        return false;
                    }

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("counterparty", etCounterparty.getText().toString().trim());
                    payload.put("direction", String.valueOf(spDirection.getSelectedItem()).split(" ")[0]);
                    payload.put("principal", principal);
                    payload.put("interest_rate", UiUtils.parseAmount(etRate.getText().toString()));
                    payload.put("interest_type", String.valueOf(spInterestType.getSelectedItem()).split(" ")[0]);
                    payload.put("term_months", UiUtils.parseInt(etTerm.getText().toString(), 0));
                    payload.put("start_date", etStart.getText().toString().trim());

                    api.createDebt(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (response.isSuccessful()) {
                                toast("Đã lưu khoản nợ");
                                load();
                            } else {
                                showApiError("Không lưu được", response);
                            }
                        }

                        @Override
                        public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                            showNetworkError("Lỗi mạng", t);
                        }
                    });
                    return true;
                }));
    }

    private void showSchedule(Map<String, Object> debt) {
        int debtId = UiUtils.parseInt(debt.get("debt_id"), 0);
        api.getDebtSchedule(bearerToken, debtId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được lịch trả nợ", response);
                    return;
                }
                Map<String, Object> body = response.body();
                List<Map<String, Object>> installments = new ArrayList<>();
                UiUtils.collectList(body, "installments", installments);

                StringBuilder text = new StringBuilder();
                for (Map<String, Object> item : installments) {
                    text.append("Kỳ ").append(item.get("period"))
                            .append(" | ").append(item.get("due_date"))
                            .append(" | trả ").append(UiUtils.money(item.get("payment")))
                            .append(" (lãi ").append(UiUtils.money(item.get("interest")))
                            .append(", gốc ").append(UiUtils.money(item.get("principal")))
                            .append(") | ").append(item.get("status"))
                            .append("\n");
                }
                if (installments.isEmpty()) {
                    text.append("Khoản nợ không có kỳ hạn, trả một lần vào ngày đến hạn.");
                }

                ModernBottomSheetHelper.showBottomSheet(DebtsActivity.this,
                        ModernBottomSheetHelper.sheetMessage(DebtsActivity.this, "Lịch trả nợ - " + debt.get("counterparty"), text.toString()));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private void showPayDialog(Map<String, Object> debt) {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> wallets) {
                LinearLayout container = UiUtils.dialogContainer(DebtsActivity.this);

                final EditText etAmount = new EditText(DebtsActivity.this);
                etAmount.setHint("Số tiền trả (còn " + UiUtils.money(debt.get("remaining_amount")) + ")");
                etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(DebtsActivity.this, etAmount);
                container.addView(etAmount);

                final EditText etDate = new EditText(DebtsActivity.this);
                etDate.setHint("Ngày trả (yyyy-MM-dd)");
                etDate.setText(UiUtils.today());
                UiUtils.attachDatePicker(DebtsActivity.this, etDate);
                UiUtils.styleDialogEditText(DebtsActivity.this, etDate);
                container.addView(etDate);

                final List<String> walletLabels = new ArrayList<>();
                walletLabels.add("Không trừ vào ví");
                for (Map<String, Object> wallet : wallets) {
                    walletLabels.add(wallet.get("name") + " - " + UiUtils.money(wallet.get("balance")));
                }
                final Spinner spWallet = new Spinner(DebtsActivity.this);
                spWallet.setAdapter(new ArrayAdapter<>(DebtsActivity.this, android.R.layout.simple_spinner_dropdown_item, walletLabels));
                UiUtils.styleDialogSpinner(DebtsActivity.this, spWallet);
                container.addView(spWallet);

                ModernBottomSheetHelper.showBottomSheet(DebtsActivity.this,
                        ModernBottomSheetHelper.sheetForm(DebtsActivity.this, "Ghi nhận trả nợ - " + debt.get("counterparty"), container, "Lưu", (sheet, button) -> {
                            double amount = UiUtils.parseAmount(etAmount.getText().toString());
                            if (amount <= 0) {
                                toast("Số tiền trả phải lớn hơn 0");
                                return false;
                            }

                            Map<String, Object> payload = new HashMap<>();
                            payload.put("amount", amount);
                            payload.put("paid_at", etDate.getText().toString().trim());
                            int walletIndex = spWallet.getSelectedItemPosition();
                            if (walletIndex > 0) {
                                payload.put("wallet_id", UiUtils.parseInt(wallets.get(walletIndex - 1).get("wallet_id"), 0));
                            }

                            api.payDebt(bearerToken, UiUtils.parseInt(debt.get("debt_id"), 0), payload)
                                    .enqueue(new Callback<Map<String, Object>>() {
                                        @Override
                                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                            if (handleUnauthorized(response)) return;
                                            if (response.isSuccessful() && response.body() != null) {
                                                Map<String, Object> split = response.body().get("split") instanceof Map
                                                        ? (Map<String, Object>) response.body().get("split") : new HashMap<>();
                                                Map<String, Object> updatedDebt = response.body().get("debt") instanceof Map
                                                        ? (Map<String, Object>) response.body().get("debt") : new HashMap<>();
                                                String settled = "CLOSED".equals(String.valueOf(updatedDebt.get("status")))
                                                        ? " · Đã tất toán, chuyển vào lịch sử" : "";
                                                toast("Đã ghi nhận: lãi " + UiUtils.money(split.get("interest_part"))
                                                        + ", gốc " + UiUtils.money(split.get("principal_part")) + settled);
                                                load();
                                            } else {
                                                showApiError("Không ghi nhận được", response);
                                            }
                                        }

                                        @Override
                                        public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                                            showNetworkError("Lỗi mạng", t);
                                        }
                                    });
                            return true;
                        }));
            }

            @Override
            public void onError(String message) {
                toast("Không tải được ví: " + message);
            }
        });
    }

    // dialogContainer moved to UiUtils

    /** Mô phỏng trả nợ: trả thêm mỗi tháng thì xong sớm bao lâu, tiết kiệm bao nhiêu lãi. */
    private void showPayoffDialog() {
        LinearLayout container = UiUtils.dialogContainer(DebtsActivity.this);

        final EditText etExtra = new EditText(DebtsActivity.this);
        etExtra.setHint("Trả thêm mỗi tháng (bỏ trống = 0)");
        etExtra.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        UiUtils.styleDialogEditText(DebtsActivity.this, etExtra);
        container.addView(etExtra);

        final Spinner spStrategy = new Spinner(DebtsActivity.this);
        spStrategy.setAdapter(new ArrayAdapter<>(DebtsActivity.this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"AVALANCHE - Trả khoản lãi cao trước", "SNOWBALL - Trả khoản nhỏ trước"}));
        UiUtils.styleDialogSpinner(DebtsActivity.this, spStrategy);
        container.addView(spStrategy);

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Mô phỏng trả nợ (chỉ tính khoản đi vay)", container, "Tính", (sheet, button) -> {
                    Map<String, String> query = new HashMap<>();
                    query.put("extra", String.valueOf(UiUtils.parseAmount(etExtra.getText().toString())));
                    query.put("strategy", String.valueOf(spStrategy.getSelectedItem()).split(" ")[0]);
                    loadPayoffPlan(query);
                    return true;
                }));
    }

    private void loadPayoffPlan(Map<String, String> query) {
        setLoading(true);
        api.getDebtPayoffPlan(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tính được kế hoạch", response);
                    return;
                }
                showPayoffResult(response.body());
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    /** Kết quả mô phỏng: kế hoạch, mức tiết kiệm so với không trả thêm và so sánh hai chiến lược. */
    private void showPayoffResult(Map<String, Object> body) {
        Map<String, Object> plan = UiUtils.asMap(body.get("plan"));
        Map<String, Object> baseline = UiUtils.asMap(body.get("baseline"));
        Map<String, Object> comparison = UiUtils.asMap(body.get("comparison"));
        Map<String, Object> avalanche = UiUtils.asMap(comparison.get("avalanche"));
        Map<String, Object> snowball = UiUtils.asMap(comparison.get("snowball"));

        StringBuilder text = new StringBuilder();

        if (UiUtils.parseInt(body.get("debt_count"), 0) == 0) {
            text.append("Chưa có khoản ĐI VAY nào đang mở.")
                    .append("\nHãy thêm khoản nợ với chiều \"BORROWED - Tôi đi vay\".");
        } else if (!Boolean.TRUE.equals(plan.get("feasible"))) {
            text.append(String.valueOf(plan.get("reason")));
        } else {
            text.append("Chiến lược: ").append(body.get("strategy")).append("\n")
                    .append("Mức trả tối thiểu: ").append(UiUtils.money(body.get("monthly_minimum"))).append("\n")
                    .append("Trả thêm mỗi tháng: ").append(UiUtils.money(body.get("extra_monthly"))).append("\n")
                    .append("Tổng trả mỗi tháng: ").append(UiUtils.money(plan.get("monthly_budget"))).append("\n\n")
                    .append("Trả hết trong: ").append(plan.get("months")).append(" tháng\n")
                    .append("Tổng lãi: ").append(UiUtils.money(plan.get("total_interest"))).append("\n")
                    .append("Tổng phải trả: ").append(UiUtils.money(plan.get("total_paid"))).append("\n");

            if (Boolean.TRUE.equals(baseline.get("feasible"))) {
                text.append("\nNếu KHÔNG trả thêm: ").append(baseline.get("months")).append(" tháng, lãi ")
                        .append(UiUtils.money(baseline.get("total_interest"))).append("\n")
                        .append("=> Xong sớm hơn ").append(body.get("saved_months")).append(" tháng, tiết kiệm ")
                        .append(UiUtils.money(body.get("saved_interest"))).append("\n");
            }

            List<Map<String, Object>> order = new ArrayList<>();
            UiUtils.collectList(plan, "payoff_order", order);
            if (!order.isEmpty()) {
                text.append("\nThứ tự tất toán:\n");
                for (Map<String, Object> item : order) {
                    text.append("  Tháng ").append(item.get("month")).append(": ")
                            .append(item.get("name")).append("\n");
                }
            }

            if (Boolean.TRUE.equals(avalanche.get("feasible")) && Boolean.TRUE.equals(snowball.get("feasible"))) {
                text.append("\nSo sánh hai chiến lược:\n")
                        .append("  AVALANCHE: ").append(avalanche.get("months")).append(" tháng, lãi ")
                        .append(UiUtils.money(avalanche.get("total_interest"))).append("\n")
                        .append("  SNOWBALL: ").append(snowball.get("months")).append(" tháng, lãi ")
                        .append(UiUtils.money(snowball.get("total_interest"))).append("\n")
                        .append("  Nên chọn: ").append(comparison.get("better_strategy"))
                        .append(" (lệch ").append(UiUtils.money(comparison.get("interest_difference"))).append(")\n");
            }
        }

        ModernBottomSheetHelper.showBottomSheet(DebtsActivity.this,
                ModernBottomSheetHelper.sheetMessage(DebtsActivity.this, "Kế hoạch trả nợ", text.toString()));
    }
}
