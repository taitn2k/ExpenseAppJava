package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Cài đặt: hồ sơ, đổi mật khẩu, phiên đăng nhập, đa tiền tệ, sao lưu - phục hồi, đồng bộ, đăng xuất. */
public class SettingsActivity extends BaseActivity {

    private EditText etFullName, etAlertThreshold;
    private Spinner spCurrency;
    private TextView tvAccountInfo, tvRatesInfo;

    private final List<Map<String, Object>> currencies = new ArrayList<>();
    private final List<String> currencyLabels = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        setScreenTitle("Cài đặt");
        if (!requireSession()) return;

        etFullName = findViewById(R.id.etFullName);
        etAlertThreshold = findViewById(R.id.etAlertThreshold);
        spCurrency = findViewById(R.id.spCurrency);
        tvAccountInfo = findViewById(R.id.tvAccountInfo);
        tvRatesInfo = findViewById(R.id.tvRatesInfo);

        addAction("Lưu hồ sơ", v -> saveProfile());
        addAction("Đổi mật khẩu", v -> showChangePasswordDialog());
        addAction("Phiên đăng nhập đang hoạt động", v -> showSessionsDialog());
        addAction("Cập nhật tỷ giá", v -> showRateDialog());
        addAction("Sao lưu dữ liệu (JSON)", v -> exportBackup());
        addAction("Phục hồi từ file sao lưu", v -> restoreBackup());
        addAction("Đồng bộ offline ngay", v -> syncNow());
        addAction("Đăng xuất", v -> logout());

        loadProfile();
        loadCurrencies();
    }

    private void loadProfile() {
        setLoading(true);
        api.getProfile(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được hồ sơ", response);
                    return;
                }
                Map<String, Object> user = response.body().get("user") instanceof Map
                        ? castMap(response.body().get("user")) : new HashMap<>();

                etFullName.setText(user.get("full_name") == null ? "" : String.valueOf(user.get("full_name")));
                etAlertThreshold.setText(String.valueOf(UiUtils.parseInt(user.get("alert_threshold"), 80)));

                StringBuilder info = new StringBuilder();
                info.append(user.get("full_name")).append(" (").append(user.get("email")).append(")\n");
                info.append("Mã người dùng: ").append(user.get("user_id"))
                        .append(" | vai trò: ").append(user.get("role")).append("\n");
                info.append("Số dư tổng: ").append(UiUtils.money(user.get("balance"))).append("\n");

                List<Map<String, Object>> balances = new ArrayList<>();
                UiUtils.collectList(response.body(), "balances_by_currency", balances);
                for (Map<String, Object> balance : balances) {
                    info.append("  - ").append(balance.get("balance")).append(" ").append(balance.get("currency")).append("\n");
                }
                info.append("Ngày trên server: ").append(response.body().get("server_date"));
                tvAccountInfo.setText(info.toString());

                syncManager.sync((pushed, failed, cached, online) ->
                        setSummary(online
                                ? "Đã đồng bộ (" + cached + " giao dịch trong bộ nhớ đệm)"
                                : "Đang offline: " + cached + " giao dịch xem được từ bộ nhớ đệm"));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private void loadCurrencies() {
        api.getCurrencies(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) return;

                UiUtils.collectList(response.body(), "currencies", currencies);
                currencyLabels.clear();
                StringBuilder rates = new StringBuilder("Tỷ giá quy về " + response.body().get("base_currency") + ":\n");
                for (Map<String, Object> currency : currencies) {
                    currencyLabels.add(String.valueOf(currency.get("code")));
                    rates.append("  1 ").append(currency.get("code")).append(" = ")
                            .append(currency.get("rate_to_vnd")).append(" ")
                            .append(response.body().get("base_currency")).append("\n");
                }
                tvRatesInfo.setText(rates.toString());
                spCurrency.setAdapter(new ArrayAdapter<>(SettingsActivity.this,
                        android.R.layout.simple_spinner_dropdown_item, currencyLabels));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                // Không chặn màn hình nếu chỉ tải tỷ giá thất bại
            }
        });
    }

    private void saveProfile() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("full_name", etFullName.getText().toString().trim());
        payload.put("alert_threshold", UiUtils.parseInt(etAlertThreshold.getText().toString(), 80));
        if (!currencyLabels.isEmpty()) {
            payload.put("default_currency", currencyLabels.get(spCurrency.getSelectedItemPosition()));
        }

        api.updateProfile(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    toast("Đã lưu hồ sơ");
                    loadProfile();
                } else {
                    showApiError("Không lưu được hồ sơ", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private void showChangePasswordDialog() {
        LinearLayout container = UiUtils.dialogContainer(SettingsActivity.this);
        final EditText etCurrent = new EditText(SettingsActivity.this);
        etCurrent.setHint("Mật khẩu hiện tại");
        etCurrent.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        UiUtils.styleDialogEditText(SettingsActivity.this, etCurrent);
        container.addView(etCurrent);

        final EditText etNew = new EditText(SettingsActivity.this);
        etNew.setHint("Mật khẩu mới (>= 4 ký tự)");
        etNew.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        UiUtils.styleDialogEditText(SettingsActivity.this, etNew);
        container.addView(etNew);

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Đổi mật khẩu", container, "Đổi", (sheet, button) -> {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("current_password", etCurrent.getText().toString());
                    payload.put("new_password", etNew.getText().toString());

                    api.changePassword(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (response.isSuccessful() && response.body() != null) {
                                toast(String.valueOf(response.body().get("message")));
                            } else {
                                showApiError("Không đổi được mật khẩu", response);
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

    private void showSessionsDialog() {
        api.getSessions(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được phiên đăng nhập", response);
                    return;
                }
                List<Map<String, Object>> sessions = new ArrayList<>();
                UiUtils.collectList(response.body(), "sessions", sessions);

                StringBuilder text = new StringBuilder("Tổng số phiên: " + response.body().get("total") + "\n\n");
                for (Map<String, Object> item : sessions) {
                    text.append("- ").append(UiUtils.dateTime(item.get("created_at")))
                            .append(Boolean.TRUE.equals(item.get("revoked")) ? " [đã thu hồi]" : " [còn hiệu lực]")
                            .append("\n  ").append(item.get("user_agent")).append("\n");
                }

                ModernBottomSheetHelper.showBottomSheet(SettingsActivity.this,
                        ModernBottomSheetHelper.sheetMessage(SettingsActivity.this, "Phiên đăng nhập (refresh token)", text.toString()));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private void showRateDialog() {
        if (currencies.isEmpty()) {
            toast("Chưa tải được danh sách tiền tệ");
            return;
        }
        final List<String> labels = new ArrayList<>();
        for (Map<String, Object> currency : currencies) {
            labels.add(currency.get("code") + " (hiện tại " + currency.get("rate_to_vnd") + ")");
        }

        ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[labels.size()];
        for (int i = 0; i < labels.size(); i++) {
            final Map<String, Object> currency = currencies.get(i);
            actions[i] = (sheet, button) -> {
                final EditText etRate = new EditText(SettingsActivity.this);
                etRate.setHint("Tỷ giá mới (1 " + currency.get("code") + " = ? VND)");
                etRate.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                etRate.setText(String.valueOf(currency.get("rate_to_vnd")));
                UiUtils.styleDialogEditText(SettingsActivity.this, etRate);

                ModernBottomSheetHelper.showBottomSheet(SettingsActivity.this,
                        ModernBottomSheetHelper.sheetForm(SettingsActivity.this,
                                "Cập nhật tỷ giá " + currency.get("code"), etRate, "Lưu", (rateSheet, rateButton) -> {
                                    Map<String, Object> payload = new HashMap<>();
                                    payload.put("rate_to_vnd", UiUtils.parseAmount(etRate.getText().toString()));
                                    api.updateCurrencyRate(bearerToken, String.valueOf(currency.get("code")), payload)
                                            .enqueue(new Callback<Map<String, Object>>() {
                                                @Override
                                                public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                                    if (handleUnauthorized(response)) return;
                                                    if (response.isSuccessful()) {
                                                        toast("Đã cập nhật tỷ giá");
                                                        loadCurrencies();
                                                    } else {
                                                        showApiError("Không cập nhật được tỷ giá", response);
                                                    }
                                                }

                                                @Override
                                                public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                                                    showNetworkError("Lỗi mạng", t);
                                                }
                                            });
                                    return true;
                                }));
                return true;
            };
        }
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Chọn tiền tệ cần đổi tỷ giá", null, labels.toArray(new String[0]), actions));
    }

    private void exportBackup() {
        setLoading(true);
        api.exportBackup(bearerToken).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không sao lưu được", response);
                    return;
                }
                try {
                    String path = ApiClient.saveBody(SettingsActivity.this, response.body(), "sao-luu-" + UiUtils.today() + ".json");
                    toast("Đã sao lưu: " + path);
                } catch (IOException e) {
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

    private void restoreBackup() {
        File dir = new File(getExternalFilesDir(null), "exports");
        File[] files = dir.listFiles((d, name) -> name.endsWith(".json"));
        if (files == null || files.length == 0) {
            toast("Chưa có file sao lưu nào, hãy bấm \"Sao lưu dữ liệu\" trước");
            return;
        }

        List<String> labels = new ArrayList<>();
        for (File file : files) {
            labels.add(file.getName());
        }

        ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[files.length];
        for (int i = 0; i < files.length; i++) {
            final File file = files[i];
            actions[i] = (sheet, button) -> {
                try {
                    String content = readFile(file);
                    Object parsed = new Gson().fromJson(content, Map.class);
                    if (!(parsed instanceof Map)) {
                        toast("File sao lưu không hợp lệ");
                        return false;
                    }
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("payload", parsed);
                    payload.put("mode", "merge");

                    api.restoreBackup(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (response.isSuccessful() && response.body() != null) {
                                Map<String, Object> applied = castMap(response.body().get("applied"));
                                toast("Phục hồi xong: " + applied.get("transactions") + " giao dịch, "
                                        + applied.get("wallets") + " ví mới");
                            } else {
                                showApiError("Không phục hồi được", response);
                            }
                        }

                        @Override
                        public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                            showNetworkError("Lỗi mạng", t);
                        }
                    });
                    return true;
                } catch (Exception e) {
                    toast("Không đọc được file: " + e.getMessage());
                    return false;
                }
            };
        }
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Chọn file sao lưu để phục hồi", null, labels.toArray(new String[0]), actions));
    }

    private void syncNow() {
        setLoading(true);
        syncManager.sync((pushed, failed, cached, online) -> {
            setLoading(false);
            if (!online) {
                toast("Không có mạng, đang xem " + cached + " giao dịch từ bộ nhớ đệm");
                return;
            }
            toast("Đồng bộ xong: " + pushed + " thao tác đã gửi, " + failed + " lỗi, "
                    + offline.pendingCount() + " thao tác còn chờ");
        });
    }

    private void logout() {
        Map<String, Object> body = new HashMap<>();
        body.put("refresh_token", session.getRefreshToken());
        api.logout(bearerToken, body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                finishLogout();
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                finishLogout();
            }
        });
    }

    private void finishLogout() {
        session.clear();
        offline.clearAll();
        toast("Đã đăng xuất");
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }

    private String readFile(File file) throws IOException {
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) file.length()];
            int read = input.read(buffer);
            return new String(buffer, 0, Math.max(read, 0), StandardCharsets.UTF_8);
        }
    }

// dialogContainer moved to UiUtils

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new HashMap<>();
    }
}
