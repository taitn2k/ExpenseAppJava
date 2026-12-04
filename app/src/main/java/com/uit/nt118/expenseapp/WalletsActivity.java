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

/** Nhiều ví/tài khoản, chuyển khoản nội bộ (sổ kép), ví chia sẻ gia đình. */
public class WalletsActivity extends BaseActivity {

    private final List<Map<String, Object>> wallets = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView tvTitle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_screen);
        if (!requireSession()) return;

        tvTitle = findViewById(R.id.tvScreenTitle);
        tvTitle.setText("Ví & tài khoản");

        adapter = new ArrayAdapter<>(this, R.layout.item_text_row, R.id.tvItemText, rows);
        ((ListView) findViewById(R.id.lvItems)).setAdapter(adapter);

        addAction("Thêm ví mới", v -> showCreateWalletDialog());
        addAction("Chuyển khoản giữa hai ví", v -> showTransferDialog());
        addAction("Đối chiếu số dư thực tế", v -> showReconcileDialog());
        addAction("Xem sổ cái bút toán kép", v -> showLedgerDialog());
        addAction("Thành viên ví (chia sẻ / thu hồi quyền)", v -> showPickWalletForMembers());
        addAction("Lưu trữ ví đang chọn", v -> {
            if (!wallets.isEmpty()) confirmArchive(0);
        });

        ((ListView) findViewById(R.id.lvItems)).setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < wallets.size()) {
                confirmArchive(position);
            }
        });

        loadWallets();
    }

    private void loadWallets() {
        setLoading(true);
        api.getWallets(bearerToken, new HashMap<>()).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được ví", response);
                    return;
                }

                Map<String, Object> body = response.body();
                UiUtils.collectList(body, "wallets", wallets);
                rows.clear();
                for (Map<String, Object> wallet : wallets) {
                    String name = String.valueOf(wallet.get("name"));
                    String type = String.valueOf(wallet.get("type"));
                    String currency = String.valueOf(wallet.get("currency"));
                    boolean shared = Boolean.TRUE.equals(wallet.get("is_shared"));
                    boolean archived = Boolean.TRUE.equals(wallet.get("is_archived"));
                    String role = String.valueOf(wallet.get("my_role"));

                    String line = name + " (" + type + ")"
                            + (shared ? " [chia sẻ]" : "")
                            + (archived ? " [đã lưu trữ]" : "")
                            + "\n   " + UiUtils.formatMoney(wallet.get("balance"), currency)
                            + " | vai trò: " + role;
                    rows.add(line);
                }
                adapter.notifyDataSetChanged();

                setSummary("Tổng tài sản quy đổi: " + UiUtils.money(body.get("total_balance"))
                        + " | " + wallets.size() + " ví");
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private void showCreateWalletDialog() {
        LinearLayout container = dialogContainer();

        final EditText etName = new EditText(this);
        etName.setHint("Tên ví (VD: Ví ngân hàng Vietcombank)");
        container.addView(etName);

        final Spinner spType = new Spinner(this);
        spType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"CASH - Tiền mặt", "BANK - Ngân hàng", "EWALLET - Ví điện tử", "CREDIT - Thẻ tín dụng", "SAVINGS - Tiết kiệm", "OTHER - Khác"}));
        container.addView(spType);

        final EditText etOpening = new EditText(this);
        etOpening.setHint("Số dư ban đầu (bỏ trống = 0)");
        etOpening.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        container.addView(etOpening);

        new AlertDialog.Builder(this)
                .setTitle("Thêm ví")
                .setView(container)
                .setPositiveButton("Lưu", (dialog, which) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        toast("Nhập tên ví");
                        return;
                    }
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("name", name);
                    payload.put("type", String.valueOf(spType.getSelectedItem()).split(" ")[0]);
                    payload.put("opening_balance", UiUtils.parseAmount(etOpening.getText().toString()));

                    api.createWallet(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (response.isSuccessful()) {
                                toast("Đã tạo ví");
                                loadWallets();
                            } else {
                                showApiError("Không tạo được ví", response);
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

    private void showTransferDialog() {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> items) {
                if (items.size() < 2) {
                    toast("Cần ít nhất 2 ví để chuyển khoản");
                    return;
                }
                final List<String> labels = new ArrayList<>();
                for (Map<String, Object> wallet : items) {
                    labels.add(wallet.get("name") + " (" + wallet.get("currency") + ") - "
                            + UiUtils.money(wallet.get("balance")));
                }

                LinearLayout container = dialogContainer();
                final Spinner spFrom = new Spinner(WalletsActivity.this);
                spFrom.setAdapter(new ArrayAdapter<>(WalletsActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                container.addView(label("Ví nguồn"));
                container.addView(spFrom);

                final Spinner spTo = new Spinner(WalletsActivity.this);
                spTo.setAdapter(new ArrayAdapter<>(WalletsActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                spTo.setSelection(1);
                container.addView(label("Ví đích"));
                container.addView(spTo);

                final EditText etAmount = new EditText(WalletsActivity.this);
                etAmount.setHint("Số tiền chuyển");
                etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                container.addView(etAmount);

                final EditText etFee = new EditText(WalletsActivity.this);
                etFee.setHint("Phí chuyển khoản (bỏ trống = 0)");
                etFee.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                container.addView(etFee);

                final EditText etNote = new EditText(WalletsActivity.this);
                etNote.setHint("Ghi chú");
                container.addView(etNote);

                new AlertDialog.Builder(WalletsActivity.this)
                        .setTitle("Chuyển khoản nội bộ (ghi sổ kép)")
                        .setView(container)
                        .setPositiveButton("Chuyển", (dialog, which) -> {
                            int from = spFrom.getSelectedItemPosition();
                            int to = spTo.getSelectedItemPosition();
                            double amount = UiUtils.parseAmount(etAmount.getText().toString());
                            if (from == to) {
                                toast("Ví nguồn và ví đích phải khác nhau");
                                return;
                            }
                            if (amount <= 0) {
                                toast("Số tiền chuyển phải lớn hơn 0");
                                return;
                            }

                            Map<String, Object> payload = new HashMap<>();
                            payload.put("from_wallet_id", UiUtils.parseInt(items.get(from).get("wallet_id"), 0));
                            payload.put("to_wallet_id", UiUtils.parseInt(items.get(to).get("wallet_id"), 0));
                            payload.put("amount", amount);
                            payload.put("fee", UiUtils.parseAmount(etFee.getText().toString()));
                            payload.put("note", etNote.getText().toString().trim());
                            payload.put("transfer_date", UiUtils.today());
                            payload.put("client_ref", OfflineStore.newClientRef());

                            api.transferBetweenWallets(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                                @Override
                                public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                    if (handleUnauthorized(response)) return;
                                    if (response.isSuccessful()) {
                                        toast("Chuyển khoản thành công, bút toán đã cân bằng");
                                        loadWallets();
                                    } else {
                                        showApiError("Không chuyển được", response);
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
                toast("Không tải được ví: " + message);
            }
        });
    }

    private void showLedgerDialog() {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> items) {
                final List<String> labels = new ArrayList<>();
                for (Map<String, Object> wallet : items) {
                    labels.add(String.valueOf(wallet.get("name")));
                }
                new AlertDialog.Builder(WalletsActivity.this)
                        .setTitle("Chọn ví để xem sổ cái")
                        .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                            int walletId = UiUtils.parseInt(items.get(which).get("wallet_id"), 0);
                            api.getWalletLedger(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
                                @Override
                                public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                    if (handleUnauthorized(response)) return;
                                    if (!response.isSuccessful() || response.body() == null) {
                                        showApiError("Không tải được sổ cái", response);
                                        return;
                                    }
                                    Map<String, Object> body = response.body();
                                    List<Map<String, Object>> entries = new ArrayList<>();
                                    UiUtils.collectList(body, "entries", entries);

                                    StringBuilder text = new StringBuilder();
                                    text.append("Tổng ghi nợ: ").append(UiUtils.money(body.get("debits")))
                                            .append("\nTổng ghi có: ").append(UiUtils.money(body.get("credits")))
                                            .append("\nBiến động ròng của ví: ").append(UiUtils.money(body.get("net_signed_amount")))
                                            .append("\nSổ kép cân bằng: ").append(Boolean.TRUE.equals(body.get("balanced")) ? "CÓ" : "KHÔNG")
                                            .append("\n\n");
                                    for (Map<String, Object> entry : entries) {
                                        text.append(String.valueOf(entry.get("direction")))
                                                .append(" ").append(UiUtils.money(entry.get("amount")))
                                                .append(" | ").append(entry.get("created_at"))
                                                .append("\n");
                                    }
                                    if (entries.isEmpty()) {
                                        text.append("Chưa có bút toán nào.");
                                    }

                                    new AlertDialog.Builder(WalletsActivity.this)
                                            .setTitle("Sổ cái bút toán kép")
                                            .setMessage(text.toString())
                                            .setPositiveButton("Đóng", null)
                                            .show();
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
                toast("Không tải được ví: " + message);
            }
        });
    }

    /** Chọn ví rồi mở danh sách thành viên để xem hoặc thu hồi quyền truy cập. */
    private void showPickWalletForMembers() {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> items) {
                if (items.isEmpty()) {
                    toast("Chưa có ví nào");
                    return;
                }
                final List<String> labels = new ArrayList<>();
                for (Map<String, Object> wallet : items) {
                    labels.add(String.valueOf(wallet.get("name"))
                            + (Boolean.TRUE.equals(wallet.get("is_shared")) ? " [chia sẻ]" : ""));
                }
                new AlertDialog.Builder(WalletsActivity.this)
                        .setTitle("Chọn ví để xem thành viên")
                        .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                            Map<String, Object> wallet = items.get(which);
                            showMembersDialog(UiUtils.parseInt(wallet.get("wallet_id"), 0), String.valueOf(wallet.get("name")));
                        })
                        .setNegativeButton("Hủy", null)
                        .show();
            }

            @Override
            public void onError(String message) {
                toast("Không tải được ví: " + message);
            }
        });
    }

    /** Danh sách thành viên của ví: bấm vào một thành viên để thu hồi quyền. */
    private void showMembersDialog(final int walletId, final String walletName) {
        if (walletId <= 0) return;
        api.getWalletMembers(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được thành viên", response);
                    return;
                }

                final List<Map<String, Object>> members = new ArrayList<>();
                UiUtils.collectList(response.body(), "members", members);

                final List<String> labels = new ArrayList<>();
                for (Map<String, Object> member : members) {
                    int memberId = UiUtils.parseInt(member.get("user_id"), 0);
                    boolean owner = memberId == session.getUserId();
                    labels.add(member.get("full_name") + " (" + member.get("email") + ")"
                            + "\n   vai trò: " + member.get("role") + (owner ? " - bạn" : ""));
                }
                if (labels.isEmpty()) {
                    labels.add("Ví này chưa chia sẻ cho ai. Bấm \"Chia sẻ thêm\" để thêm thành viên.");
                }

                new AlertDialog.Builder(WalletsActivity.this)
                        .setTitle("Thành viên ví " + walletName)
                        .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                            if (which >= members.size()) return;
                            revokeMember(walletId, walletName, members.get(which));
                        })
                        .setPositiveButton("Chia sẻ thêm", (dialog, which) -> showAddMemberDialog(walletId, walletName))
                        .setNegativeButton("Đóng", null)
                        .show();
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    /** Thêm thành viên theo email rồi mở lại danh sách để thấy ngay kết quả. */
    private void showAddMemberDialog(final int walletId, final String walletName) {
        final EditText etEmail = new EditText(this);
        etEmail.setHint("Email thành viên gia đình");
        etEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);

        LinearLayout container = dialogContainer();
        container.addView(label("Ví: " + walletName));
        container.addView(etEmail);

        new AlertDialog.Builder(this)
                .setTitle("Chia sẻ ví " + walletName)
                .setView(container)
                .setPositiveButton("Chia sẻ", (dialog, which) -> {
                    String email = etEmail.getText().toString().trim();
                    if (email.isEmpty()) {
                        toast("Nhập email thành viên");
                        return;
                    }
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("email", email);

                    api.addWalletMember(bearerToken, walletId, payload).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (response.isSuccessful() && response.body() != null) {
                                toast(String.valueOf(response.body().get("message")));
                                loadWallets();
                                showMembersDialog(walletId, walletName);
                            } else {
                                showApiError("Không chia sẻ được", response);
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

    /** Thu hồi quyền truy cập ví của một thành viên (chủ ví không tự thu hồi được). */
    private void revokeMember(final int walletId, final String walletName, Map<String, Object> member) {
        final int memberId = UiUtils.parseInt(member.get("user_id"), 0);
        if (memberId <= 0) return;
        if (memberId == session.getUserId()) {
            toast("Bạn là chủ ví nên không thể tự thu hồi quyền");
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Thu hồi quyền chia sẻ")
                .setMessage("Thu hồi quyền truy cập ví \"" + walletName + "\" của " + member.get("full_name") + "?")
                .setPositiveButton("Thu hồi", (dialog, which) -> api.removeWalletMember(bearerToken, walletId, memberId)
                        .enqueue(new Callback<Map<String, Object>>() {
                            @Override
                            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                if (handleUnauthorized(response)) return;
                                if (response.isSuccessful()) {
                                    toast("Đã thu hồi quyền chia sẻ ví");
                                    loadWallets();
                                    showMembersDialog(walletId, walletName);
                                } else {
                                    showApiError("Không thu hồi được", response);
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

    private void confirmArchive(int position) {
        Map<String, Object> wallet = wallets.get(position);
        int walletId = UiUtils.parseInt(wallet.get("wallet_id"), 0);
        new AlertDialog.Builder(this)
                .setTitle("Lưu trữ ví")
                .setMessage("Lưu trữ ví \"" + wallet.get("name") + "\"? Lịch sử giao dịch vẫn được giữ lại.")
                .setPositiveButton("Lưu trữ", (dialog, which) -> api.archiveWallet(bearerToken, walletId)
                        .enqueue(new Callback<Map<String, Object>>() {
                            @Override
                            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                if (handleUnauthorized(response)) return;
                                if (response.isSuccessful()) {
                                    toast("Đã lưu trữ ví");
                                    loadWallets();
                                } else {
                                    showApiError("Không lưu trữ được", response);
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

    private LinearLayout dialogContainer() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, pad);
        return container;
    }

    /**
     * Đối chiếu số dư: nhập số dư thực tế, xem trước mức lệch (dry_run) rồi mới ghi
     * một giao dịch điều chỉnh cho khớp sổ sách.
     */
    private void showReconcileDialog() {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> items) {
                if (items.isEmpty()) {
                    toast("Chưa có ví nào");
                    return;
                }

                final List<String> labels = new ArrayList<>();
                for (Map<String, Object> wallet : items) {
                    labels.add(wallet.get("name") + " - sổ sách " + UiUtils.money(wallet.get("balance")));
                }

                LinearLayout container = dialogContainer();
                final Spinner spWallet = new Spinner(WalletsActivity.this);
                spWallet.setAdapter(new ArrayAdapter<>(WalletsActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                container.addView(spWallet);

                final EditText etActual = new EditText(WalletsActivity.this);
                etActual.setHint("Số dư thực tế đang có");
                etActual.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                container.addView(etActual);

                final EditText etNote = new EditText(WalletsActivity.this);
                etNote.setHint("Ghi chú (bỏ trống = tự sinh)");
                container.addView(etNote);

                new AlertDialog.Builder(WalletsActivity.this)
                        .setTitle("Đối chiếu số dư ví")
                        .setView(container)
                        .setPositiveButton("Kiểm tra", (dialog, which) -> {
                            int walletId = UiUtils.parseInt(items.get(spWallet.getSelectedItemPosition()).get("wallet_id"), 0);
                            double actual = UiUtils.parseAmount(etActual.getText().toString());
                            final String note = etNote.getText().toString().trim();

                            Map<String, Object> payload = new HashMap<>();
                            payload.put("actual_balance", actual);
                            payload.put("dry_run", true);

                            api.reconcileWallet(bearerToken, walletId, payload).enqueue(new Callback<Map<String, Object>>() {
                                @Override
                                public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                                    if (handleUnauthorized(response)) return;
                                    if (!response.isSuccessful() || response.body() == null) {
                                        showApiError("Không đối chiếu được", response);
                                        return;
                                    }

                                    Map<String, Object> recon = UiUtils.asMap(response.body().get("reconciliation"));
                                    if (Boolean.TRUE.equals(recon.get("matched"))) {
                                        toast(String.valueOf(recon.get("message")));
                                        return;
                                    }

                                    new AlertDialog.Builder(WalletsActivity.this)
                                            .setTitle("Xác nhận điều chỉnh")
                                            .setMessage(recon.get("message")
                                                    + "\n\nSổ sách: " + UiUtils.money(recon.get("book_balance"))
                                                    + "\nThực tế: " + UiUtils.money(recon.get("actual_balance"))
                                                    + "\nLệch: " + UiUtils.money(recon.get("difference")))
                                            .setPositiveButton("Ghi điều chỉnh", (confirm, which) -> applyReconcile(walletId, actual, note))
                                            .setNegativeButton("Hủy", null)
                                            .show();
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
                toast("Không tải được ví: " + message);
            }
        });
    }

    private void applyReconcile(int walletId, double actual, String note) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("actual_balance", actual);
        payload.put("transaction_date", UiUtils.today());
        if (!note.isEmpty()) payload.put("note", note);

        api.reconcileWallet(bearerToken, walletId, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful() && response.body() != null) {
                    toast(String.valueOf(response.body().get("message")));
                    loadWallets();
                } else {
                    showApiError("Không điều chỉnh được", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, 0);
        return view;
    }
}
