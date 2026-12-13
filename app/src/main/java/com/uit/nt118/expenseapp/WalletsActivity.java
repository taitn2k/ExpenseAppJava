package com.uit.nt118.expenseapp;

import android.content.Intent;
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
    private boolean loadedOnce;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wallets);
        if (!requireSession()) return;

        setScreenTitle("Ví & tài khoản");
        addHeaderAction(R.drawable.ic_refresh, "Tải lại danh sách ví", v -> loadWallets());
        tvEmptyWallets = findViewById(R.id.tvEmptyWallets);

        adapter = new WalletAdapter();
        ListView list = findViewById(R.id.lvWallets);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < wallets.size()) {
                openWalletDetail(wallets.get(position), false);
            }
        });
        // Tính năng ẩn: nhấn giữ thẻ ví mở nhanh hai thao tác quản lý hay dùng (lưu trữ / xóa ví).
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < wallets.size()) {
                showWalletQuickActions(wallets.get(position));
                return true;
            }
            return false;
        });

        // Màn hình chỉ giữ hai hành động chính; mọi chức năng quản lý nâng cao nằm ở trang chi tiết ví.
        ((Button) findViewById(R.id.btnAddWallet)).setOnClickListener(v -> showCreateWalletDialog());
        ((Button) findViewById(R.id.btnTransferMoney)).setOnClickListener(v -> showTransferDialog());

        loadWallets();
    }

    /** Mở trang chi tiết ví: bấm vào thẻ ví ở danh sách hoặc vào huy hiệu khoản chờ duyệt. */
    private void openWalletDetail(Map<String, Object> wallet, boolean openApprovals) {
        Intent intent = new Intent(this, WalletDetailActivity.class);
        intent.putExtra(WalletDetailActivity.EXTRA_WALLET_ID, UiUtils.parseInt(wallet.get("wallet_id"), 0));
        intent.putExtra(WalletDetailActivity.EXTRA_WALLET_NAME, String.valueOf(wallet.get("name")));
        intent.putExtra(WalletDetailActivity.EXTRA_OPEN_APPROVALS, openApprovals);
        startActivity(intent);
    }

    /** Huy hiệu số khoản chi đang chờ duyệt: chỉ chủ ví thấy, bấm vào mở thẳng danh sách chờ duyệt. */
    private void bindPendingBadge(View row, Map<String, Object> wallet) {
        TextView badge = row.findViewById(R.id.tvWalletPending);
        int pending = UiUtils.parseInt(wallet.get("pending_approvals"), 0);
        if (pending <= 0 || !"OWNER".equalsIgnoreCase(String.valueOf(wallet.get("my_role")))) {
            badge.setVisibility(View.GONE);
            badge.setOnClickListener(null);
            return;
        }
        badge.setVisibility(View.VISIBLE);
        badge.setText(pending + " chờ duyệt");
        badge.setOnClickListener(v -> openWalletDetail(wallet, true));
    }

    /**
     * Nhấn giữ thẻ ví: sheet thao tác nhanh gồm lưu trữ và xóa ví.
     *
     * Chỉ chủ ví thực hiện được (máy chủ cũng chặn bằng ownerOnly), ví đang lưu trữ thì không hiện
     * lại mục lưu trữ. Ví chia sẻ không xóa vĩnh viễn được nên confirmDeleteWallet() mời lưu trữ.
     */
    private void showWalletQuickActions(Map<String, Object> wallet) {
        final int walletId = UiUtils.parseInt(wallet.get("wallet_id"), 0);
        final String name = String.valueOf(wallet.get("name"));
        if (!"OWNER".equalsIgnoreCase(String.valueOf(wallet.get("my_role")))) {
            toast("Chỉ chủ ví mới có thể lưu trữ hoặc xóa ví");
            return;
        }

        List<String> labels = new ArrayList<>();
        List<ModernBottomSheetHelper.SheetAction> actions = new ArrayList<>();
        if (!Boolean.TRUE.equals(wallet.get("is_archived"))) {
            labels.add("Lưu trữ ví");
            actions.add((sheet, button) -> {
                confirmArchiveWallet(walletId, name);
                return true;
            });
        }
        labels.add("Xóa ví và toàn bộ lịch sử");
        actions.add((sheet, button) -> {
            confirmDeleteWallet(wallet, walletId, name);
            return true;
        });

        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Ví: " + name, "Thao tác nhanh cho ví này.", labels.toArray(new String[0]),
                actions.toArray(new ModernBottomSheetHelper.SheetAction[0]), "Đóng"));
    }

    /** Lưu trữ ví: giữ nguyên lịch sử, chỉ ẩn khỏi danh sách đang dùng. */
    private void confirmArchiveWallet(int walletId, String name) {
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetConfirm(this,
                "Lưu trữ ví",
                "Lưu trữ ví \"" + name + "\"? Lịch sử giao dịch vẫn được giữ lại.",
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

    /**
     * Xóa ví cùng toàn bộ lịch sử. Ví chia sẻ không xóa vĩnh viễn được (máy chủ giữ lịch sử chung
     * của các thành viên) nên chỉ mời lưu trữ thay vì để người dùng gặp lỗi sau khi đã xác nhận.
     */
    private void confirmDeleteWallet(Map<String, Object> wallet, int walletId, String name) {
        if (Boolean.TRUE.equals(wallet.get("is_shared"))) {
            ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetForm(this,
                    "Xóa ví " + name,
                    ModernBottomSheetHelper.sheetBody(this,
                            "Ví đang chia sẻ cho thành viên khác nên không xóa vĩnh viễn được: lịch sử chung sẽ mất theo. "
                                    + "Bạn có thể lưu trữ ví để ẩn khỏi danh sách mà vẫn giữ nguyên lịch sử.",
                            null),
                    new String[]{"Lưu trữ ví"},
                    new ModernBottomSheetHelper.SheetAction[]{
                            (sheet, button) -> {
                                confirmArchiveWallet(walletId, name);
                                return true;
                            }
                    },
                    "Đóng"));
            return;
        }

        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetConfirm(this,
                "Xóa ví và toàn bộ lịch sử",
                "Xóa vĩnh viễn ví \"" + name + "\" cùng toàn bộ giao dịch, chuyển khoản, ngân sách, nợ và dữ liệu "
                        + "liên quan? Thao tác này không thể hoàn tác.",
                "Xóa vĩnh viễn",
                (sheet, button) -> {
                    api.deleteWalletAndHistory(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (!response.isSuccessful() || response.body() == null) {
                                showApiError("Không xóa được ví", response);
                                return;
                            }
                            if (offline != null) offline.clearWalletHistory(walletId);
                            Map<String, Object> deleted = response.body().get("deleted") instanceof Map
                                    ? (Map<String, Object>) response.body().get("deleted") : new HashMap<>();
                            toast("Đã xóa ví và lịch sử: " + deleted.getOrDefault("transactions", 0)
                                    + " giao dịch, " + deleted.getOrDefault("debts", 0) + " khoản nợ");
                            loadWallets();
                        }

                        @Override
                        public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                            showNetworkError("Lỗi kết nối", t);
                        }
                    });
                    return true;
                }));
    }

    /** Quay lại từ trang chi tiết ví: nạp lại để thấy ví vừa lưu trữ, ngưỡng hoặc thành viên mới. */
    @Override
    protected void onResume() {
        super.onResume();
        if (loadedOnce) loadWallets();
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
                loadedOnce = true;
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
            bindPendingBadge(row, wallet);
            ((TextView) row.findViewById(R.id.tvWalletBalance)).setText(
                    UiUtils.formatMoney(wallet.get("balance"), String.valueOf(wallet.get("currency"))));
            return row;
        }
    }

    /** Dòng mô tả dưới tên ví: loại ví, vai trò của người đang đăng nhập và trạng thái chia sẻ. */
    private String walletMeta(Map<String, Object> wallet) {
        StringBuilder meta = new StringBuilder(UiUtils.walletTypeLabel(String.valueOf(wallet.get("type"))));
        meta.append(" · ").append("OWNER".equalsIgnoreCase(String.valueOf(wallet.get("my_role")))
                ? "Chủ ví" : "Thành viên");
        if (Boolean.TRUE.equals(wallet.get("is_shared"))) meta.append(" · chia sẻ");
        if (Boolean.TRUE.equals(wallet.get("is_archived"))) meta.append(" · đã lưu trữ");
        return meta.toString();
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

// dialogContainer moved to UiUtils

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, 0);
        return view;
    }
}
