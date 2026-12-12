package com.uit.nt118.expenseapp;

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

/** Mục tiêu tiết kiệm gắn ví: tiến độ, số ngày còn lại, nạp tiền bằng chuyển khoản ví. */
public class GoalsActivity extends BaseActivity {

    private final List<Map<String, Object>> goals = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_screen);
        if (!requireSession()) return;

        ((TextView) findViewById(R.id.tvScreenTitle)).setText("Mục tiêu tiết kiệm");
        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.lvItems)).setAdapter(adapter);

        addAction("Thêm mục tiêu", v -> showCreateDialog());
        addAction("Nạp tiền vào mục tiêu", v -> pickGoal());

        load();
    }

    private void load() {
        setLoading(true);
        api.getGoals(bearerToken, new HashMap<>()).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được mục tiêu", response);
                    return;
                }
                Map<String, Object> body = response.body();
                UiUtils.collectList(body, "goals", goals);

                rows.clear();
                for (Map<String, Object> goal : goals) {
                    rows.add((Boolean.TRUE.equals(goal.get("is_reached")) ? "[ĐÃ ĐẠT] " : "[ĐANG TIẾT KIỆM] ")
                            + goal.get("name")
                            + "\n   " + UiUtils.money(goal.get("saved_amount")) + " / " + UiUtils.money(goal.get("target_amount"))
                            + " (" + goal.get("progress_percent") + "%)"
                            + "\n   Ví: " + (goal.get("wallet_name") == null ? "chưa gắn ví" : goal.get("wallet_name"))
                            + (goal.get("target_date") == null ? "" : " | hạn " + goal.get("target_date")
                                + " (còn " + goal.get("days_left") + " ngày, cần " + UiUtils.money(goal.get("daily_needed")) + "/ngày)"));
                }
                adapter.notifyDataSetChanged();

                Map<String, Object> summary = body.get("summary") instanceof Map
                        ? (Map<String, Object>) body.get("summary") : new HashMap<>();
                setSummary("Đã tiết kiệm " + UiUtils.money(summary.get("saved_total"))
                        + " / mục tiêu " + UiUtils.money(summary.get("target_total")));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private void showCreateDialog() {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> wallets) {
                LinearLayout container = UiUtils.dialogContainer(GoalsActivity.this);

                final EditText etName = new EditText(GoalsActivity.this);
                etName.setHint("Tên mục tiêu (VD: Mua laptop)");
                UiUtils.styleDialogEditText(GoalsActivity.this, etName);
                container.addView(etName);

                final EditText etTarget = new EditText(GoalsActivity.this);
                etTarget.setHint("Số tiền cần tiết kiệm");
                etTarget.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(GoalsActivity.this, etTarget);
                container.addView(etTarget);

                final List<String> walletLabels = new ArrayList<>();
                walletLabels.add("Không gắn ví");
                for (Map<String, Object> wallet : wallets) {
                    walletLabels.add(wallet.get("name") + " - " + UiUtils.money(wallet.get("balance")));
                }
                final Spinner spWallet = new Spinner(GoalsActivity.this);
                spWallet.setAdapter(new ArrayAdapter<>(GoalsActivity.this, android.R.layout.simple_spinner_dropdown_item, walletLabels));
                UiUtils.styleDialogSpinner(GoalsActivity.this, spWallet);
                container.addView(spWallet);

                final EditText etDate = new EditText(GoalsActivity.this);
                etDate.setHint("Ngày mục tiêu (yyyy-MM-dd, có thể bỏ trống)");
                UiUtils.attachDatePicker(GoalsActivity.this, etDate);
                UiUtils.styleDialogEditText(GoalsActivity.this, etDate);
                container.addView(etDate);

                ModernBottomSheetHelper.showBottomSheet(GoalsActivity.this,
                        ModernBottomSheetHelper.sheetForm(GoalsActivity.this, "Thêm mục tiêu tiết kiệm", container, "Lưu", (sheet, button) -> {
                            String name = etName.getText().toString().trim();
                            double target = UiUtils.parseAmount(etTarget.getText().toString());
                            if (name.isEmpty() || target <= 0) {
                                toast("Nhập tên và số tiền mục tiêu");
                                return false;
                            }

                            Map<String, Object> payload = new HashMap<>();
                            payload.put("name", name);
                            payload.put("target_amount", target);
                            int walletIndex = spWallet.getSelectedItemPosition();
                            if (walletIndex > 0) {
                                payload.put("wallet_id", UiUtils.parseInt(wallets.get(walletIndex - 1).get("wallet_id"), 0));
                            }
                            String date = etDate.getText().toString().trim();
                            if (!date.isEmpty()) {
                                payload.put("target_date", date);
                            }

                            api.createGoal(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                                @Override
                                public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                    if (handleUnauthorized(response)) return;
                                    if (response.isSuccessful()) {
                                        toast("Đã tạo mục tiêu");
                                        load();
                                    } else {
                                        showApiError("Không tạo được mục tiêu", response);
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

    private void pickGoal() {
        if (goals.isEmpty()) {
            toast("Chưa có mục tiêu nào");
            return;
        }
        List<String> labels = new ArrayList<>();
        for (Map<String, Object> goal : goals) {
            labels.add(goal.get("name") + " - " + UiUtils.money(goal.get("saved_amount")));
        }
        ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[labels.size()];
        for (int i = 0; i < labels.size(); i++) {
            final Map<String, Object> picked = goals.get(i);
            actions[i] = (sheet, button) -> {
                showContributeDialog(picked);
                return true;
            };
        }
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Chọn mục tiêu để nạp tiền", null, labels.toArray(new String[0]), actions));
    }

    private void showContributeDialog(Map<String, Object> goal) {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> wallets) {
                LinearLayout container = UiUtils.dialogContainer(GoalsActivity.this);

                final EditText etAmount = new EditText(GoalsActivity.this);
                etAmount.setHint("Số tiền nạp");
                etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(GoalsActivity.this, etAmount);
                container.addView(etAmount);

                final List<String> walletLabels = new ArrayList<>();
                for (Map<String, Object> wallet : wallets) {
                    walletLabels.add(wallet.get("name") + " - " + UiUtils.money(wallet.get("balance")));
                }
                final Spinner spWallet = new Spinner(GoalsActivity.this);
                spWallet.setAdapter(new ArrayAdapter<>(GoalsActivity.this, android.R.layout.simple_spinner_dropdown_item, walletLabels));
                UiUtils.styleDialogSpinner(GoalsActivity.this, spWallet);
                container.addView(spWallet);

                ModernBottomSheetHelper.showBottomSheet(GoalsActivity.this,
                        ModernBottomSheetHelper.sheetForm(GoalsActivity.this, "Nạp tiền vào \"" + goal.get("name") + "\"", container, "Nạp", (sheet, button) -> {
                            double amount = UiUtils.parseAmount(etAmount.getText().toString());
                            if (amount <= 0) {
                                toast("Số tiền nạp phải lớn hơn 0");
                                return false;
                            }

                            Map<String, Object> payload = new HashMap<>();
                            payload.put("amount", amount);
                            payload.put("contributed_at", UiUtils.today());
                            payload.put("client_ref", OfflineStore.newClientRef());
                            if (!wallets.isEmpty()) {
                                payload.put("from_wallet_id",
                                        UiUtils.parseInt(wallets.get(spWallet.getSelectedItemPosition()).get("wallet_id"), 0));
                            }

                            api.contributeGoal(bearerToken, UiUtils.parseInt(goal.get("goal_id"), 0), payload)
                                    .enqueue(new Callback<Map<String, Object>>() {
                                        @Override
                                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                            if (handleUnauthorized(response)) return;
                                            if (response.isSuccessful()) {
                                                toast("Đã nạp tiền vào mục tiêu");
                                                load();
                                            } else {
                                                showApiError("Không nạp được", response);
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
}
