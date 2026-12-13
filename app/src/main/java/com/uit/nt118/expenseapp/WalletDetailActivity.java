package com.uit.nt118.expenseapp;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Trang chi tiết một ví. Bốn mục quản lý chính nằm trong thẻ nhóm: thành viên ví, hoạt động ví
 * chia sẻ, ngưỡng duyệt khoản chi và lưu trữ ví. Hai tiện ích ít dùng hơn (đối chiếu số dư thực tế,
 * xem sổ cái bút toán kép) là hai nút phụ ở dưới. Số khoản chi đang chờ duyệt hiện thành huy hiệu
 * trên thẻ ví ở danh sách; bấm huy hiệu mở trang này kèm danh sách chờ duyệt.
 */
public class WalletDetailActivity extends BaseActivity {

    static final String EXTRA_WALLET_ID = "wallet_id";
    static final String EXTRA_WALLET_NAME = "wallet_name";
    static final String EXTRA_OPEN_APPROVALS = "open_approvals";

    private int walletId;
    private String walletName = "";
    private Map<String, Object> wallet = new HashMap<>();
    private boolean openApprovalsOnLoad;
    private Button deleteHistoryButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wallet_detail);
        if (!requireSession()) return;

        walletId = getIntent().getIntExtra(EXTRA_WALLET_ID, 0);
        String extraName = getIntent().getStringExtra(EXTRA_WALLET_NAME);
        walletName = extraName == null ? "" : extraName;
        openApprovalsOnLoad = getIntent().getBooleanExtra(EXTRA_OPEN_APPROVALS, false);
        if (walletId <= 0) {
            toast("Không tìm thấy ví");
            finish();
            return;
        }

        setScreenTitle(walletName);
        bindRow(R.id.rowMembers, R.drawable.ic_wallet_members, "Thành viên ví", v -> showMembersDialog());
        bindRow(R.id.rowActivity, R.drawable.ic_wallet_activity, "Hoạt động ví chia sẻ", v -> loadWalletActivity());
        bindRow(R.id.rowThreshold, R.drawable.ic_wallet_threshold, "Ngưỡng duyệt khoản chi", v -> showThresholdDialog());
        bindRow(R.id.rowArchive, R.drawable.ic_wallet_archive, "Lưu trữ ví", v -> confirmArchive());

        addAction("Đối chiếu số dư thực tế", v -> showReconcileDialog());
        addAction("Xem sổ cái bút toán kép", v -> showLedger());

        loadWallet();
    }

    /** Gắn icon, nhãn và hành động cho một dòng quản lý chính trong thẻ nhóm. */
    private void bindRow(int rowId, int iconRes, String label, View.OnClickListener listener) {
        View row = findViewById(rowId);
        if (row == null) return;
        ((ImageView) row.findViewById(R.id.ivRowIcon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.tvRowLabel)).setText(label);
        row.setOnClickListener(listener);
    }

    /** Đổi nhãn một dòng quản lý khi cần kèm số liệu (số thành viên, mức ngưỡng duyệt). */
    private void setRowLabel(int rowId, String label) {
        View row = findViewById(rowId);
        if (row == null) return;
        ((TextView) row.findViewById(R.id.tvRowLabel)).setText(label);
    }

    /** Nạp lại thông tin ví từ máy chủ: số dư, vai trò, ngưỡng duyệt và số khoản chờ duyệt. */
    private void loadWallet() {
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
                List<Map<String, Object>> items = new ArrayList<>();
                UiUtils.collectList(response.body(), "wallets", items);
                for (Map<String, Object> item : items) {
                    if (UiUtils.parseInt(item.get("wallet_id"), 0) == walletId) {
                        wallet = item;
                        break;
                    }
                }
                render();
                if (openApprovalsOnLoad) {
                    openApprovalsOnLoad = false;
                    loadPendingApprovals();
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    /** Vẽ lại thẻ thông tin và nhãn các dòng quản lý theo dữ liệu ví vừa nạp. */
    private void render() {
        if (wallet.get("name") != null) walletName = String.valueOf(wallet.get("name"));
        setScreenTitle(walletName);
        ((TextView) findViewById(R.id.tvDetailWalletName)).setText(walletName);
        ((TextView) findViewById(R.id.tvDetailBalance)).setText(
                UiUtils.formatMoney(wallet.get("balance"), String.valueOf(wallet.get("currency"))));
        ((TextView) findViewById(R.id.tvDetailMeta)).setText(meta());

        int members = UiUtils.parseInt(wallet.get("member_count"), 0);
        setRowLabel(R.id.rowMembers, "Thành viên ví" + (members > 1 ? " · " + members + " người" : ""));
        double threshold = UiUtils.parseAmount(String.valueOf(wallet.get("approval_threshold")));
        setRowLabel(R.id.rowThreshold, "Ngưỡng duyệt khoản chi"
                + (threshold > 0 ? " · " + UiUtils.money(threshold) : " · đang tắt"));

        // Xóa vĩnh viễn chỉ dành cho ví riêng của chính mình; ví chia sẻ chỉ lưu trữ để giữ lịch sử chung.
        if (isOwner() && !Boolean.TRUE.equals(wallet.get("is_shared")) && deleteHistoryButton == null) {
            deleteHistoryButton = addAction("Xóa ví và toàn bộ lịch sử", v -> confirmDeleteHistory());
            if (deleteHistoryButton != null) {
                deleteHistoryButton.setTextColor(ContextCompat.getColor(this, R.color.expense));
            }
        }
    }

    private String meta() {
        StringBuilder meta = new StringBuilder(UiUtils.walletTypeLabel(String.valueOf(wallet.get("type"))));
        meta.append(" · ").append(isOwner() ? "Chủ ví" : "Thành viên");
        if (Boolean.TRUE.equals(wallet.get("is_shared"))) meta.append(" · chia sẻ");
        if (Boolean.TRUE.equals(wallet.get("is_archived"))) meta.append(" · đã lưu trữ");
        int pending = UiUtils.parseInt(wallet.get("pending_approvals"), 0);
        if (pending > 0) meta.append(" · ").append(pending).append(" khoản chờ duyệt");
        return meta.toString();
    }

    private boolean isOwner() {
        return "OWNER".equalsIgnoreCase(String.valueOf(wallet.get("my_role")));
    }

    // ------------------------------------------------- Ngưỡng duyệt khoản chi

    /** Ngưỡng duyệt: thành viên chi từ mức này trở lên phải chờ chủ ví duyệt. */
    private void showThresholdDialog() {
        EditText threshold = new EditText(WalletDetailActivity.this);
        threshold.setHint("Số tiền (0 để tắt)");
        threshold.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        threshold.setText(String.valueOf(wallet.get("approval_threshold") == null ? 0 : wallet.get("approval_threshold")));
        UiUtils.styleDialogEditText(WalletDetailActivity.this, threshold);
        ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this, ModernBottomSheetHelper.sheetForm(WalletDetailActivity.this,
                "Duyệt chi từ ngưỡng trở lên",
                ModernBottomSheetHelper.sheetBody(WalletDetailActivity.this,
                        "Thành viên cần chủ ví duyệt các khoản chi đạt ngưỡng này. Nhập 0 để tắt.", threshold),
                "Lưu",
                (sheet, button) -> {
                    saveApprovalThreshold(threshold.getText().toString());
                    return true;
                }));
    }

    private void saveApprovalThreshold(String raw) {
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
                    loadWallet();
                } else showApiError("Không lưu được ngưỡng duyệt", response);
            }
            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { showNetworkError("Lỗi kết nối", t); }
        });
    }

    // ------------------------------------------------- Duyệt khoản chi đang chờ

    /** Danh sách khoản chi đang chờ chủ ví duyệt; bấm một dòng để duyệt hoặc từ chối. */
    private void loadPendingApprovals() {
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
                        showApprovalDecision(approval);
                        return true;
                    };
                }
                ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this, ModernBottomSheetHelper.sheetRows(WalletDetailActivity.this,
                        "Khoản chi chờ duyệt: " + walletName, null, labels.toArray(new String[0]), actions, "Đóng"));
            }
            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { showNetworkError("Lỗi kết nối", t); }
        });
    }

    private void showApprovalDecision(Map<String, Object> approval) {
        int approvalId = UiUtils.parseInt(approval.get("approval_id"), 0);
        String message = approval.get("requester_name") + " yêu cầu chi " + UiUtils.money(approval.get("amount"))
                + " cho " + approval.get("category_name") + "\n" + approval.get("note");
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetForm(this,
                "Xét duyệt khoản chi",
                ModernBottomSheetHelper.sheetBody(this, message, null),
                new String[]{"Từ chối", "Duyệt"},
                new ModernBottomSheetHelper.SheetAction[]{
                        (sheet, button) -> {
                            reviewApproval(approvalId, "REJECT");
                            return true;
                        },
                        (sheet, button) -> {
                            reviewApproval(approvalId, "APPROVE");
                            return true;
                        }
                },
                "Để sau"));
    }

    private void reviewApproval(int approvalId, String decision) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("decision", decision);
        api.reviewExpenseApproval(bearerToken, approvalId, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    toast("Đã " + ("APPROVE".equals(decision) ? "duyệt" : "từ chối") + " yêu cầu chi");
                    loadPendingApprovals();
                    loadWallet();
                } else showApiError("Không xử lý được yêu cầu", response);
            }
            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { showNetworkError("Lỗi kết nối", t); }
        });
    }

    // ------------------------------------------------- Thành viên ví

    /** Danh sách thành viên của ví: bấm vào một thành viên để thu hồi quyền. */
    private void showMembersDialog() {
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
                            revokeMember(members.get(index));
                        }
                        return true;
                    };
                }
                ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this, ModernBottomSheetHelper.sheetForm(WalletDetailActivity.this,
                        "Thành viên ví " + walletName,
                        ModernBottomSheetHelper.rowsView(WalletDetailActivity.this, labels.toArray(new String[0]), actions),
                        new String[]{"Chia sẻ thêm"},
                        new ModernBottomSheetHelper.SheetAction[]{
                                (sheet, button) -> {
                                    showAddMemberDialog();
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
    private void showAddMemberDialog() {
        final EditText etEmail = new EditText(WalletDetailActivity.this);
        etEmail.setHint("Email thành viên gia đình");
        etEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);

        LinearLayout container = UiUtils.dialogContainer(WalletDetailActivity.this);
        container.addView(label("Ví: " + walletName));
        UiUtils.styleDialogEditText(WalletDetailActivity.this, etEmail);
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
                                loadWallet();
                                showMembersDialog();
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
    private void revokeMember(Map<String, Object> member) {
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
                                loadWallet();
                                showMembersDialog();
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

    // ------------------------------------------------- Hoạt động ví chia sẻ

    /** Ai đã thêm, sửa, xóa giao dịch và khoản chi nào đã được duyệt. */
    private void loadWalletActivity() {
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
                ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this, ModernBottomSheetHelper.sheetRows(WalletDetailActivity.this,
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

    // ------------------------------------------------- Lưu trữ và xóa ví

    private void confirmArchive() {
        if (!isOwner()) {
            toast("Chỉ chủ ví mới có thể lưu trữ ví");
            return;
        }
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetConfirm(this,
                "Lưu trữ ví",
                "Lưu trữ ví \"" + walletName + "\"? Lịch sử giao dịch vẫn được giữ lại.",
                "Lưu trữ",
                (sheet, button) -> {
                    api.archiveWallet(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
                        @Override
                        public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                            if (handleUnauthorized(response)) return;
                            if (response.isSuccessful()) {
                                toast("Đã lưu trữ ví");
                                finish();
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

    /** Xóa vĩnh viễn ví cùng toàn bộ lịch sử: phải nhập đúng tên ví để bật nút xác nhận. */
    private void confirmDeleteHistory() {
        LinearLayout content = UiUtils.dialogContainer(WalletDetailActivity.this);
        TextView warning = new TextView(WalletDetailActivity.this);
        warning.setText("Thao tác này không thể hoàn tác. Ví và toàn bộ giao dịch, chuyển khoản, sổ cái, chia hóa đơn và khoản nợ sinh từ ví, lịch sử trả nợ qua ví, đóng góp mục tiêu, ngân sách, lịch giao dịch, yêu cầu duyệt, bộ nhớ đệm và thao tác offline liên quan sẽ bị xóa.\n\nNhập chính xác tên ví để xác nhận:");
        content.addView(warning);
        EditText confirmationName = new EditText(WalletDetailActivity.this);
        confirmationName.setHint(walletName);
        confirmationName.setSingleLine(true);
        UiUtils.styleDialogEditText(WalletDetailActivity.this, confirmationName);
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
                            finish();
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

    // ------------------------------------------------- Nút phụ: đối chiếu và sổ cái

    /**
     * Đối chiếu số dư: nhập số dư thực tế, xem trước mức lệch (dry_run) rồi mới ghi
     * một giao dịch điều chỉnh cho khớp sổ sách.
     */
    private void showReconcileDialog() {
        final EditText etActual = new EditText(WalletDetailActivity.this);
        etActual.setHint("Số dư thực tế đang có");
        etActual.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        UiUtils.styleDialogEditText(WalletDetailActivity.this, etActual);

        final EditText etNote = new EditText(WalletDetailActivity.this);
        etNote.setHint("Ghi chú (bỏ trống = tự sinh)");
        UiUtils.styleDialogEditText(WalletDetailActivity.this, etNote);

        LinearLayout container = UiUtils.dialogContainer(WalletDetailActivity.this);
        container.addView(label("Ví: " + walletName + " - sổ sách " + UiUtils.money(wallet.get("balance"))));
        container.addView(etActual);
        container.addView(etNote);

        ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this,
                ModernBottomSheetHelper.sheetForm(WalletDetailActivity.this, "Đối chiếu số dư ví", container, "Kiểm tra", (sheet, button) -> {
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

                            ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this, ModernBottomSheetHelper.sheetConfirm(WalletDetailActivity.this,
                                    "Xác nhận điều chỉnh",
                                    recon.get("message")
                                            + "\n\nSổ sách: " + UiUtils.money(recon.get("book_balance"))
                                            + "\nThực tế: " + UiUtils.money(recon.get("actual_balance"))
                                            + "\nLệch: " + UiUtils.money(recon.get("difference")),
                                    "Ghi điều chỉnh",
                                    (confirmSheet, confirmButton) -> {
                                        applyReconcile(actual, note);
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

    private void applyReconcile(double actual, String note) {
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
                    loadWallet();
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

    /** Sổ cái bút toán kép của ví: tổng ghi nợ, ghi có và kết luận cân bằng. */
    private void showLedger() {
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

                ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this,
                        ModernBottomSheetHelper.sheetMessage(WalletDetailActivity.this, "Sổ cái bút toán kép", text.toString()));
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
