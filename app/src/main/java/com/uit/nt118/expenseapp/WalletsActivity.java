package com.uit.nt118.expenseapp;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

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
    private WalletAdapter adapter;
    private TextView tvEmptyWallets;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wallets);
        if (!requireSession()) return;

        setScreenTitle("Ví & tài khoản");
        tvEmptyWallets = findViewById(R.id.tvEmptyWallets);

        adapter = new WalletAdapter();
        ListView list = findViewById(R.id.lvWallets);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < wallets.size()) {
                showWalletActions(position);
            }
        });

        // Màn hình chỉ giữ hai hành động chính; phần quản lý nâng cao gom vào sheet ở nút ⋮.
        ((Button) findViewById(R.id.btnAddWallet)).setOnClickListener(v -> showCreateWalletDialog());
        ((Button) findViewById(R.id.btnTransferMoney)).setOnClickListener(v -> showTransferDialog());
        addHeaderAction(R.drawable.ic_more_vert, "Quản lý & tiện ích", v -> showManageSheet());

        loadWallets();
    }

    /**
     * Các chức năng quản lý nâng cao gom vào một sheet: mỗi dòng có tên và mô tả ngắn,
     * nhờ vậy màn hình chính không còn bảy nút cồng kềnh.
     */
    private void showManageSheet() {
        String[] labels = {
                "Đối chiếu số dư thực tế\n   Nhập số dư đang có và ghi giao dịch điều chỉnh cho khớp sổ sách",
                "Xem sổ cái bút toán kép\n   Kiểm tra ghi nợ, ghi có và tính cân bằng của từng ví",
                "Thành viên ví\n   Chia sẻ ví cho thành viên gia đình hoặc thu hồi quyền truy cập",
                "Hoạt động ví chia sẻ\n   Ai đã thêm, sửa, xóa giao dịch và khoản chi nào được duyệt",
                "Ngưỡng duyệt khoản chi\n   Khoản chi từ mức này trở lên phải chờ chủ ví duyệt",
                "Duyệt khoản chi đang chờ\n   Đồng ý hoặc từ chối đề nghị chi của thành viên",
                "Lưu trữ ví\n   Ẩn ví khỏi danh sách nhưng vẫn giữ toàn bộ lịch sử giao dịch"
        };
        ModernBottomSheetHelper.SheetAction[] actions = {
                (sheet, button) -> { showReconcileDialog(); return true; },
                (sheet, button) -> { showLedgerDialog(); return true; },
                (sheet, button) -> { showPickWalletForMembers(); return true; },
                (sheet, button) -> { showPickWalletForActivity(); return true; },
                (sheet, button) -> { showPickWalletForThreshold(); return true; },
                (sheet, button) -> { showPickWalletForApprovals(); return true; },
                (sheet, button) -> {
                    chooseWallet("Chọn ví để lưu trữ", true, this::confirmArchive);
                    return true;
                }
        };
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Quản lý & tiện ích", null, labels, actions, "Đóng"));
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
                adapter.notifyDataSetChanged();
                updateTotals(body);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    /** Thẻ tổng tài sản và trạng thái rỗng của danh sách ví. */
    private void updateTotals(Map<String, Object> body) {
        ((TextView) findViewById(R.id.tvTotalBalance)).setText(UiUtils.money(body.get("total_balance")));
        ((TextView) findViewById(R.id.tvWalletCount)).setText(
                wallets.size() + " ví · đã quy đổi về VND");
        tvEmptyWallets.setVisibility(wallets.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** Thẻ ví: icon, tên ví, loại/vai trò và số dư in đậm. */
    private class WalletAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return wallets.size();
        }

        @Override
        public Object getItem(int position) {
            return wallets.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView != null ? convertView
                    : getLayoutInflater().inflate(R.layout.item_wallet_card, parent, false);
            Map<String, Object> wallet = wallets.get(position);

            ((TextView) row.findViewById(R.id.tvWalletName)).setText(String.valueOf(wallet.get("name")));
            ((TextView) row.findViewById(R.id.tvWalletMeta)).setText(walletMeta(wallet));
            ((TextView) row.findViewById(R.id.tvWalletBalance)).setText(
                    UiUtils.formatMoney(wallet.get("balance"), String.valueOf(wallet.get("currency"))));
            return row;
        }
    }

    /** Dòng mô tả dưới tên ví: loại ví, vai trò của người đang đăng nhập và trạng thái chia sẻ. */
    private String walletMeta(Map<String, Object> wallet) {
        StringBuilder meta = new StringBuilder(walletTypeLabel(String.valueOf(wallet.get("type"))));
        meta.append(" · ").append("OWNER".equalsIgnoreCase(String.valueOf(wallet.get("my_role")))
                ? "Chủ ví" : "Thành viên");
        if (Boolean.TRUE.equals(wallet.get("is_shared"))) meta.append(" · chia sẻ");
        if (Boolean.TRUE.equals(wallet.get("is_archived"))) meta.append(" · đã lưu trữ");
        return meta.toString();
    }

    private String walletTypeLabel(String type) {
        switch (type == null ? "" : type.toUpperCase()) {
            case "CASH": return "Tiền mặt";
            case "BANK": return "Ngân hàng";
            case "EWALLET": return "Ví điện tử";
            case "CREDIT": return "Thẻ tín dụng";
            case "SAVINGS": return "Tiết kiệm";
            default: return "Khác";
        }
    }

    private void showCreateWalletDialog() {
        LinearLayout container = UiUtils.dialogContainer(WalletsActivity.this);

        final EditText etName = new EditText(WalletsActivity.this);
        etName.setHint("Tên ví (VD: Ví ngân hàng Vietcombank)");
        UiUtils.styleDialogEditText(WalletsActivity.this, etName);
        container.addView(etName);

        final Spinner spType = new Spinner(WalletsActivity.this);
        spType.setAdapter(new ArrayAdapter<>(WalletsActivity.this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"CASH - Tiền mặt", "BANK - Ngân hàng", "EWALLET - Ví điện tử", "CREDIT - Thẻ tín dụng", "SAVINGS - Tiết kiệm", "OTHER - Khác"}));
        UiUtils.styleDialogSpinner(WalletsActivity.this, spType);
        container.addView(spType);

        final EditText etOpening = new EditText(this);
        etOpening.setHint("Số dư ban đầu (bỏ trống = 0)");
        etOpening.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        UiUtils.styleDialogEditText(this, etOpening);
        container.addView(etOpening);

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Thêm ví", container, "Lưu", (sheet, button) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        toast("Nhập tên ví");
                        return false;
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
                    return true;
                }));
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

                LinearLayout container = UiUtils.dialogContainer(WalletsActivity.this);
                final Spinner spFrom = new Spinner(WalletsActivity.this);
                spFrom.setAdapter(new ArrayAdapter<>(WalletsActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                UiUtils.styleDialogSpinner(WalletsActivity.this, spFrom);
                container.addView(label("Ví nguồn"));
                container.addView(spFrom);

                final Spinner spTo = new Spinner(WalletsActivity.this);
                spTo.setAdapter(new ArrayAdapter<>(WalletsActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                spTo.setSelection(1);
                UiUtils.styleDialogSpinner(WalletsActivity.this, spTo);
                container.addView(label("Ví đích"));
                container.addView(spTo);

                final EditText etAmount = new EditText(WalletsActivity.this);
                etAmount.setHint("Số tiền chuyển");
                etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(WalletsActivity.this, etAmount);
                container.addView(etAmount);

                final EditText etFee = new EditText(WalletsActivity.this);
                etFee.setHint("Phí chuyển khoản (bỏ trống = 0)");
                etFee.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(WalletsActivity.this, etFee);
                container.addView(etFee);

                final EditText etNote = new EditText(WalletsActivity.this);
                etNote.setHint("Ghi chú");
                UiUtils.styleDialogEditText(WalletsActivity.this, etNote);
                container.addView(etNote);

                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this,
                        ModernBottomSheetHelper.sheetForm(WalletsActivity.this, "Chuyển khoản nội bộ (ghi sổ kép)", container, "Chuyển", (sheet, button) -> {
                            int from = spFrom.getSelectedItemPosition();
                            int to = spTo.getSelectedItemPosition();
                            double amount = UiUtils.parseAmount(etAmount.getText().toString());
                            if (from == to) {
                                toast("Ví nguồn và ví đích phải khác nhau");
                                return false;
                            }
                            if (amount <= 0) {
                                toast("Số tiền chuyển phải lớn hơn 0");
                                return false;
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
                            return true;
                        }));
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
                ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[labels.size()];
                for (int i = 0; i < labels.size(); i++) {
                    final int walletId = UiUtils.parseInt(items.get(i).get("wallet_id"), 0);
                    actions[i] = (sheet, button) -> {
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

                                    ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this,
                                            ModernBottomSheetHelper.sheetMessage(WalletsActivity.this, "Sổ cái bút toán kép", text.toString()));
                                }

                                @Override
                                public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                                    showNetworkError("Lỗi mạng", t);
                                }
                            });
                        return true;
                    };
                }
                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetRows(WalletsActivity.this,
                        "Chọn ví để xem sổ cái", null, labels.toArray(new String[0]), actions));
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
                ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[labels.size()];
                for (int i = 0; i < labels.size(); i++) {
                    final Map<String, Object> wallet = items.get(i);
                    actions[i] = (sheet, button) -> {
                        showMembersDialog(UiUtils.parseInt(wallet.get("wallet_id"), 0), String.valueOf(wallet.get("name")));
                        return true;
                    };
                }
                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetRows(WalletsActivity.this,
                        "Chọn ví để xem thành viên", null, labels.toArray(new String[0]), actions));
            }

            @Override
            public void onError(String message) {
                toast("Không tải được ví: " + message);
            }
        });
    }

    private interface WalletAction {
        void run(Map<String, Object> wallet);
    }

    private void chooseWallet(String title, boolean ownersOnly, WalletAction action) {
        LookupLoader.loadWallets(api, bearerToken, new LookupLoader.ItemsCallback() {
            @Override
            public void onLoaded(List<Map<String, Object>> items) {
                List<Map<String, Object>> available = new ArrayList<>();
                List<String> labels = new ArrayList<>();
                for (Map<String, Object> wallet : items) {
                    if (ownersOnly && !"OWNER".equalsIgnoreCase(String.valueOf(wallet.get("my_role")))) continue;
                    available.add(wallet);
                    labels.add(String.valueOf(wallet.get("name"))
                            + (Boolean.TRUE.equals(wallet.get("is_shared")) ? " [chia sẻ]" : ""));
                }
                if (available.isEmpty()) {
                    toast(ownersOnly ? "Chức năng này chỉ dành cho chủ ví" : "Chưa có ví để xem hoạt động");
                    return;
                }
                ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[available.size()];
                for (int i = 0; i < available.size(); i++) {
                    final Map<String, Object> picked = available.get(i);
                    actions[i] = (sheet, button) -> {
                        action.run(picked);
                        return true;
                    };
                }
                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetRows(WalletsActivity.this,
                        title, null, labels.toArray(new String[0]), actions));
            }

            @Override
            public void onError(String message) { toast("Không tải được ví: " + message); }
        });
    }

    private void showPickWalletForActivity() {
        chooseWallet("Chọn ví để xem hoạt động", false, wallet -> loadWalletActivity(
                UiUtils.parseInt(wallet.get("wallet_id"), 0), String.valueOf(wallet.get("name"))));
    }

    private void loadWalletActivity(int walletId, String walletName) {
        api.getWalletActivity(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được hoạt động ví", response);
                    return;
                }
                List<Map<String, Object>> activity = new ArrayList<>();
                UiUtils.collectList(response.body(), "activity", activity);
                List<String> labels = new ArrayList<>();
                for (Map<String, Object> item : activity) {
                    Object detailsValue = item.get("details");
                    Map<?, ?> details = detailsValue instanceof Map ? (Map<?, ?>) detailsValue : new HashMap<>();
                    Object amount = item.get("amount") != null ? item.get("amount") : details.get("amount");
                    String line = String.valueOf(item.get("actor_name")) + " · " + activityAction(String.valueOf(item.get("action")))
                            + (amount == null ? "" : " · " + UiUtils.money(amount))
                            + (item.get("note") == null ? "" : "\n   " + item.get("note"))
                            + "\n   " + String.valueOf(item.get("created_at"));
                    labels.add(line);
                }
                if (labels.isEmpty()) labels.add("Chưa có hoạt động");
                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetRows(WalletsActivity.this,
                        "Hoạt động: " + walletName, null, labels.toArray(new String[0]), null, "Đóng"));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { showNetworkError("Lỗi kết nối", t); }
        });
    }

    private String activityAction(String action) {
        switch (action) {
            case "TRANSACTION_CREATED": return "thêm giao dịch";
            case "TRANSACTION_UPDATED": return "sửa giao dịch";
            case "TRANSACTION_DELETED": return "xóa giao dịch";
            case "EXPENSE_REQUESTED": return "đề nghị khoản chi";
            case "EXPENSE_APPROVED": return "duyệt khoản chi";
            case "EXPENSE_REJECTED": return "từ chối khoản chi";
            default: return action;
        }
    }

    private void showPickWalletForThreshold() {
        chooseWallet("Chọn ví để đặt ngưỡng duyệt", true, wallet -> {
            int walletId = UiUtils.parseInt(wallet.get("wallet_id"), 0);
            EditText threshold = new EditText(WalletsActivity.this);
            threshold.setHint("Số tiền (0 để tắt)");
            threshold.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            threshold.setText(String.valueOf(wallet.get("approval_threshold") == null ? 0 : wallet.get("approval_threshold")));
            UiUtils.styleDialogEditText(WalletsActivity.this, threshold);
            ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetForm(WalletsActivity.this,
                    "Duyệt chi từ ngưỡng trở lên",
                    ModernBottomSheetHelper.sheetBody(WalletsActivity.this,
                            "Thành viên cần chủ ví duyệt các khoản chi đạt ngưỡng này. Nhập 0 để tắt.", threshold),
                    "Lưu",
                    (sheet, button) -> {
                        saveApprovalThreshold(walletId, threshold.getText().toString());
                        return true;
                    }));
        });
    }

    private void saveApprovalThreshold(int walletId, String raw) {
        double amount;
        try { amount = Double.parseDouble(raw.trim()); } catch (Exception error) { toast("Nhập ngưỡng là số hợp lệ"); return; }
        if (amount < 0) { toast("Ngưỡng không được âm"); return; }
        Map<String, Object> payload = new HashMap<>();
        payload.put("amount", amount);
        api.setWalletApprovalThreshold(bearerToken, walletId, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    toast(amount == 0 ? "Đã tắt duyệt khoản chi" : "Đã lưu ngưỡng duyệt " + UiUtils.money(amount));
                    loadWallets();
                } else showApiError("Không lưu được ngưỡng duyệt", response);
            }
            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { showNetworkError("Lỗi kết nối", t); }
        });
    }

    private void showPickWalletForApprovals() {
        chooseWallet("Chọn ví để duyệt khoản chi", true, wallet -> loadPendingApprovals(
                UiUtils.parseInt(wallet.get("wallet_id"), 0), String.valueOf(wallet.get("name"))));
    }

    private void loadPendingApprovals(int walletId, String walletName) {
        api.getWalletApprovals(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) { showApiError("Không tải được yêu cầu duyệt", response); return; }
                List<Map<String, Object>> approvals = new ArrayList<>();
                UiUtils.collectList(response.body(), "approvals", approvals);
                List<String> labels = new ArrayList<>();
                for (Map<String, Object> item : approvals) {
                    labels.add(item.get("requester_name") + " · " + item.get("category_name") + " · "
                            + UiUtils.money(item.get("amount")) + "\n   " + item.get("note"));
                }
                if (approvals.isEmpty()) { toast("Không có khoản chi đang chờ duyệt"); return; }
                ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[labels.size()];
                for (int i = 0; i < labels.size(); i++) {
                    final Map<String, Object> approval = approvals.get(i);
                    actions[i] = (sheet, button) -> {
                        showApprovalDecision(approval, walletId, walletName);
                        return true;
                    };
                }
                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetRows(WalletsActivity.this,
                        "Khoản chi chờ duyệt: " + walletName, null, labels.toArray(new String[0]), actions, "Đóng"));
            }
            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { showNetworkError("Lỗi kết nối", t); }
        });
    }

    private void showApprovalDecision(Map<String, Object> approval, int walletId, String walletName) {
        int approvalId = UiUtils.parseInt(approval.get("approval_id"), 0);
        String message = approval.get("requester_name") + " yêu cầu chi " + UiUtils.money(approval.get("amount"))
                + " cho " + approval.get("category_name") + "\n" + approval.get("note");
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetForm(this,
                "Xét duyệt khoản chi",
                ModernBottomSheetHelper.sheetBody(this, message, null),
                new String[]{"Từ chối", "Duyệt"},
                new ModernBottomSheetHelper.SheetAction[]{
                        (sheet, button) -> {
                            reviewApproval(approvalId, "REJECT", walletId, walletName);
                            return true;
                        },
                        (sheet, button) -> {
                            reviewApproval(approvalId, "APPROVE", walletId, walletName);
                            return true;
                        }
                },
                "Để sau"));
    }

    private void reviewApproval(int approvalId, String decision, int walletId, String walletName) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("decision", decision);
        api.reviewExpenseApproval(bearerToken, approvalId, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    toast("Đã " + ("APPROVE".equals(decision) ? "duyệt" : "từ chối") + " yêu cầu chi");
                    loadPendingApprovals(walletId, walletName);
                } else showApiError("Không xử lý được yêu cầu", response);
            }
            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { showNetworkError("Lỗi kết nối", t); }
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

                ModernBottomSheetHelper.SheetAction[] actions = new ModernBottomSheetHelper.SheetAction[labels.size()];
                for (int i = 0; i < labels.size(); i++) {
                    final int index = i;
                    actions[i] = (sheet, button) -> {
                        if (index < members.size()) {
                            revokeMember(walletId, walletName, members.get(index));
                        }
                        return true;
                    };
                }
                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetForm(WalletsActivity.this,
                        "Thành viên ví " + walletName,
                        ModernBottomSheetHelper.rowsView(WalletsActivity.this, labels.toArray(new String[0]), actions),
                        new String[]{"Chia sẻ thêm"},
                        new ModernBottomSheetHelper.SheetAction[]{
                                (sheet, button) -> {
                                    showAddMemberDialog(walletId, walletName);
                                    return true;
                                }
                        },
                        "Đóng"));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    /** Thêm thành viên theo email rồi mở lại danh sách để thấy ngay kết quả. */
    private void showAddMemberDialog(final int walletId, final String walletName) {
        final EditText etEmail = new EditText(WalletsActivity.this);
        etEmail.setHint("Email thành viên gia đình");
        etEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);

        LinearLayout container = UiUtils.dialogContainer(WalletsActivity.this);
        container.addView(label("Ví: " + walletName));
        UiUtils.styleDialogEditText(WalletsActivity.this, etEmail);
        container.addView(etEmail);

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Chia sẻ ví " + walletName, container, "Chia sẻ", (sheet, button) -> {
                    String email = etEmail.getText().toString().trim();
                    if (email.isEmpty()) {
                        toast("Nhập email thành viên");
                        return false;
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
                    return true;
                }));
    }

    /** Thu hồi quyền truy cập ví của một thành viên (chủ ví không tự thu hồi được). */
    private void revokeMember(final int walletId, final String walletName, Map<String, Object> member) {
        final int memberId = UiUtils.parseInt(member.get("user_id"), 0);
        if (memberId <= 0) return;
        if (memberId == session.getUserId()) {
            toast("Bạn là chủ ví nên không thể tự thu hồi quyền");
            return;
        }

        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetConfirm(this,
                "Thu hồi quyền chia sẻ",
                "Thu hồi quyền truy cập ví \"" + walletName + "\" của " + member.get("full_name") + "?",
                "Thu hồi",
                (sheet, button) -> {
                    api.removeWalletMember(bearerToken, walletId, memberId).enqueue(new Callback<Map<String, Object>>() {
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
                    });
                    return true;
                }));
    }

    private void confirmArchive(Map<String, Object> wallet) {
        int walletId = UiUtils.parseInt(wallet.get("wallet_id"), 0);
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetConfirm(this,
                "Lưu trữ ví",
                "Lưu trữ ví \"" + wallet.get("name") + "\"? Lịch sử giao dịch vẫn được giữ lại.",
                "Lưu trữ",
                (sheet, button) -> {
                    api.archiveWallet(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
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
                    });
                    return true;
                }));
    }

    private void showWalletActions(int position) {
        Map<String, Object> wallet = wallets.get(position);
        if (!"OWNER".equalsIgnoreCase(String.valueOf(wallet.get("my_role")))) {
            toast("Chỉ chủ ví mới có thể lưu trữ hoặc xóa ví");
            return;
        }
        boolean shared = Boolean.TRUE.equals(wallet.get("is_shared"));
        String[] actions = shared
                ? new String[]{"Lưu trữ ví (giữ lịch sử)"}
                : new String[]{"Lưu trữ ví (giữ lịch sử)", "Xóa ví và toàn bộ lịch sử"};
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                String.valueOf(wallet.get("name")), null, actions,
                new ModernBottomSheetHelper.SheetAction[]{
                        (sheet, button) -> {
                            confirmArchive(wallet);
                            return true;
                        },
                        (sheet, button) -> {
                            confirmDeleteHistory(position);
                            return true;
                        }
                },
                "Đóng"));
    }

    private void confirmDeleteHistory(int position) {
        Map<String, Object> wallet = wallets.get(position);
        int walletId = UiUtils.parseInt(wallet.get("wallet_id"), 0);
        String walletName = String.valueOf(wallet.get("name"));

        LinearLayout content = UiUtils.dialogContainer(WalletsActivity.this);
        TextView warning = new TextView(WalletsActivity.this);
        warning.setText("Thao tác này không thể hoàn tác. Ví và toàn bộ giao dịch, chuyển khoản, sổ cái, chia hóa đơn và khoản nợ sinh từ ví, lịch sử trả nợ qua ví, đóng góp mục tiêu, ngân sách, lịch giao dịch, yêu cầu duyệt, bộ nhớ đệm và thao tác offline liên quan sẽ bị xóa.\n\nNhập chính xác tên ví để xác nhận:");
        content.addView(warning);
        EditText confirmationName = new EditText(WalletsActivity.this);
        confirmationName.setHint(walletName);
        confirmationName.setSingleLine(true);
        UiUtils.styleDialogEditText(WalletsActivity.this, confirmationName);
        content.addView(confirmationName);

        BottomSheetDialog dialog = ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Xóa ví và lịch sử vĩnh viễn", content, "Xóa vĩnh viễn", (sheet, confirmButton) -> {
                    confirmButton.setEnabled(false);
                    api.deleteWalletAndHistory(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (!response.isSuccessful() || response.body() == null) {
                                confirmButton.setEnabled(true);
                                showApiError("Không xóa được ví", response);
                                return;
                            }
                            if (offline != null) offline.clearWalletHistory(walletId);
                            Map<String, Object> deleted = response.body().get("deleted") instanceof Map
                                    ? (Map<String, Object>) response.body().get("deleted") : new HashMap<>();
                            toast("Đã xóa ví và lịch sử: " + deleted.getOrDefault("transactions", 0)
                                    + " giao dịch, " + deleted.getOrDefault("debts", 0) + " khoản nợ");
                            sheet.dismiss();
                            loadWallets();
                        }

                        @Override
                        public void onFailure(Call<Map<String, Object>> call, Throwable error) {
                            confirmButton.setEnabled(true);
                            showNetworkError("Không kết nối được", error);
                        }
                    });
                    return false;
                }));
        Button deleteButton = dialog.findViewById(R.id.btnSave);
        deleteButton.setEnabled(false);
        confirmationName.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                deleteButton.setEnabled(walletName.equals(s.toString().trim()));
            }
            @Override public void afterTextChanged(android.text.Editable editable) { }
        });
    }

// dialogContainer moved to UiUtils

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

                LinearLayout container = UiUtils.dialogContainer(WalletsActivity.this);
                final Spinner spWallet = new Spinner(WalletsActivity.this);
                spWallet.setAdapter(new ArrayAdapter<>(WalletsActivity.this, android.R.layout.simple_spinner_dropdown_item, labels));
                UiUtils.styleDialogSpinner(WalletsActivity.this, spWallet);
                container.addView(spWallet);

                final EditText etActual = new EditText(WalletsActivity.this);
                etActual.setHint("Số dư thực tế đang có");
                etActual.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                UiUtils.styleDialogEditText(WalletsActivity.this, etActual);
                container.addView(etActual);

                final EditText etNote = new EditText(WalletsActivity.this);
                etNote.setHint("Ghi chú (bỏ trống = tự sinh)");
                UiUtils.styleDialogEditText(WalletsActivity.this, etNote);
                container.addView(etNote);

                ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this,
                        ModernBottomSheetHelper.sheetForm(WalletsActivity.this, "Đối chiếu số dư ví", container, "Kiểm tra", (sheet, button) -> {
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

                                    ModernBottomSheetHelper.showBottomSheet(WalletsActivity.this, ModernBottomSheetHelper.sheetConfirm(WalletsActivity.this,
                                            "Xác nhận điều chỉnh",
                                            recon.get("message")
                                                    + "\n\nSổ sách: " + UiUtils.money(recon.get("book_balance"))
                                                    + "\nThực tế: " + UiUtils.money(recon.get("actual_balance"))
                                                    + "\nLệch: " + UiUtils.money(recon.get("difference")),
                                            "Ghi điều chỉnh",
                                            (confirmSheet, confirmButton) -> {
                                                applyReconcile(walletId, actual, note);
                                                return true;
                                            }));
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
