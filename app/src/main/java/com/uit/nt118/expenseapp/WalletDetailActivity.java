package com.uit.nt118.expenseapp;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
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
 * Trang chi tiết một ví.
 *
 * Bố cục theo thứ tự ưu tiên sử dụng: thẻ thông tin ví, danh sách thành viên (chỉ chiếm đúng khoảng
 * cần thiết để thấy hết thành viên), rồi tới lịch sử giao dịch chiếm phần lớn màn hình. Lịch sử chia
 * giao dịch thành hai loại thu nhập / chi tiêu và lọc được theo tên và theo loại. Các tính năng quản
 * lý còn lại (duyệt khoản chi chờ, hoạt động ví, ngưỡng duyệt, đối chiếu số dư, sổ cái bút toán kép,
 * lưu trữ ví, xóa ví) nằm trong menu ba chấm ở góc phải thanh tiêu đề.
 */
public class WalletDetailActivity extends BaseActivity {

    static final String EXTRA_WALLET_ID = "wallet_id";
    static final String EXTRA_WALLET_NAME = "wallet_name";
    static final String EXTRA_OPEN_APPROVALS = "open_approvals";

    /** Số giao dịch tải về cho một lần xem; bộ lọc chạy phía máy chủ nên không cần tải hết. */
    private static final int TX_LIMIT = 50;

    private int walletId;
    private String walletName = "";
    private Map<String, Object> wallet = new HashMap<>();
    private boolean openApprovalsOnLoad;

    /** Bộ lọc giao dịch: theo loại (null = tất cả) và theo tên/ghi chú/thành viên. */
    private String typeFilter;
    private String nameFilter = "";

    private final List<Map<String, Object>> transactions = new ArrayList<>();
    private TransactionAdapter transactionAdapter;

    private TextView segAll;
    private TextView segIncome;
    private TextView segExpense;
    private TextView tvTxSectionTitle;
    private TextView tvTxSummary;
    private TextView tvTxEmpty;
    private TextView tvMembersTitle;
    private LinearLayout memberList;
    private Button addMemberButton;

    /** Khoản chi đã bị chủ ví từ chối (thành viên thấy yêu cầu của chính mình). */
    private final List<Map<String, Object>> rejectedApprovals = new ArrayList<>();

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
        attachHeaderMenu();
        attachTransactions();
        loadWallet();
        loadMembers();
        loadRejectedApprovals();
        loadTransactions();
    }

    /** Menu ba chấm: gom các tính năng quản lý ví còn lại ra khỏi màn hình chính. */
    private void attachHeaderMenu() {
        addHeaderAction(R.drawable.ic_more_vert, "Quản lý ví", v -> showMoreMenu());
    }

    /** Menu ba chấm: gom các tính năng quản lý ví còn lại. */
    private void showMoreMenu() {
        List<String> labels = new ArrayList<>();
        List<ModernBottomSheetHelper.SheetAction> actions = new ArrayList<>();

        int pending = UiUtils.parseInt(wallet.get("pending_approvals"), 0);
        if (pending > 0) {
            labels.add("Duyệt khoản chi đang chờ · " + pending);
            actions.add((sheet, button) -> {
                loadPendingApprovals();
                return true;
            });
        }

        labels.add("Hoạt động ví chia sẻ");
        actions.add((sheet, button) -> {
            loadWalletActivity();
            return true;
        });

        double threshold = UiUtils.parseAmount(String.valueOf(wallet.get("approval_threshold")));
        labels.add("Ngưỡng duyệt khoản chi · " + (threshold > 0 ? UiUtils.money(threshold) : "đang tắt"));
        actions.add((sheet, button) -> {
            showThresholdDialog();
            return true;
        });

        labels.add("Đối chiếu số dư thực tế");
        actions.add((sheet, button) -> {
            showReconcileDialog();
            return true;
        });

        labels.add("Xem sổ cái bút toán kép");
        actions.add((sheet, button) -> {
            showLedger();
            return true;
        });

        if (isOwner()) {
            labels.add("Lưu trữ ví");
            actions.add((sheet, button) -> {
                confirmArchive();
                return true;
            });

            // Mục xóa luôn có mặt với chủ ví. Ví chia sẻ không xóa vĩnh viễn được vì máy chủ giữ
            // lịch sử chung của mọi thành viên, nên confirmDeleteHistory() giải thích và mời lưu trữ.
            labels.add("Xóa ví và toàn bộ lịch sử");
            actions.add((sheet, button) -> {
                confirmDeleteHistory();
                return true;
            });
        }

        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Quản lý ví " + walletName, null, labels.toArray(new String[0]),
                actions.toArray(new ModernBottomSheetHelper.SheetAction[0]), "Đóng"));
    }

    // ------------------------------------------------- Thông tin ví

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

    /** Vẽ lại thẻ thông tin ví theo dữ liệu vừa nạp. */
    private void render() {
        if (wallet.get("name") != null) walletName = String.valueOf(wallet.get("name"));
        setScreenTitle(walletName);
        ((TextView) findViewById(R.id.tvDetailWalletName)).setText(walletName);
        ((TextView) findViewById(R.id.tvDetailBalance)).setText(
                UiUtils.formatMoney(wallet.get("balance"), String.valueOf(wallet.get("currency"))));
        ((TextView) findViewById(R.id.tvDetailMeta)).setText(meta());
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

    // ------------------------------------------------- Lịch sử giao dịch

    /** Thanh chọn loại giao dịch và danh sách lịch sử chiếm phần lớn màn hình. */
    private void attachTransactions() {
        ListView list = findViewById(R.id.lvWalletTransactions);

        // Khối đầu trang gắn làm header của ListView: cuộn xuống thì nó trôi đi và lịch sử giao dịch
        // chiếm trọn màn hình, nhờ vậy xem được nhiều giao dịch hơn hẳn so với khối cố định trên đầu.
        View header = getLayoutInflater().inflate(R.layout.view_wallet_detail_header, list, false);
        list.addHeaderView(header, null, false);

        tvTxSectionTitle = findViewById(R.id.tvTxSectionTitle);
        tvTxSummary = findViewById(R.id.tvTxSummary);
        tvTxEmpty = findViewById(R.id.tvTxEmpty);

        segAll = findViewById(R.id.tvSegAll);
        segIncome = findViewById(R.id.tvSegIncome);
        segExpense = findViewById(R.id.tvSegExpense);
        segAll.setOnClickListener(v -> setTypeFilter(null));
        segIncome.setOnClickListener(v -> setTypeFilter("INCOME"));
        segExpense.setOnClickListener(v -> setTypeFilter("EXPENSE"));
        paintSegments();

        findViewById(R.id.btnTxFilter).setOnClickListener(v -> showFilterSheet());

        // Dòng phụ hiện tên thành viên đã tạo giao dịch thay cho tên ví (đang ở đúng ví này).
        transactionAdapter = new TransactionAdapter(this, transactions, true);
        list.setAdapter(transactionAdapter);
    }

    /** Đổi loại giao dịch đang xem: tải lại danh sách theo bộ lọc mới. */
    private void setTypeFilter(String type) {
        boolean same = typeFilter == null ? type == null : typeFilter.equals(type);
        if (same) return;
        typeFilter = type;
        paintSegments();
        loadTransactions();
    }

    private void paintSegments() {
        if (segAll == null) return;
        styleSegment(segAll, typeFilter == null);
        styleSegment(segIncome, "INCOME".equals(typeFilter));
        styleSegment(segExpense, "EXPENSE".equals(typeFilter));
    }

    /** Tô đậm lựa chọn đang chọn trong một hàng chọn (dùng chung cho thanh loại và chip trong sheet lọc). */
    private void styleSegment(TextView segment, boolean selected) {
        if (segment == null) return;
        segment.setBackgroundResource(selected ? R.drawable.bg_segment_selected : 0);
        segment.setTextColor(ContextCompat.getColor(this, selected ? R.color.text_on_accent : R.color.text_secondary));
        segment.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** Tải lịch sử giao dịch của ví theo bộ lọc hiện tại; lọc và phân trang chạy phía máy chủ. */
    private void loadTransactions() {
        setLoading(true);
        Map<String, String> query = new HashMap<>();
        query.put("wallet_id", String.valueOf(walletId));
        query.put("limit", String.valueOf(TX_LIMIT));
        if (typeFilter != null) query.put("type", typeFilter);
        if (!nameFilter.isEmpty()) query.put("q", nameFilter);

        api.getTransactions(bearerToken, query).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được giao dịch", response);
                    return;
                }
                UiUtils.collectList(response.body(), "transactions", transactions);
                transactionAdapter.notifyDataSetChanged();
                renderTransactionSummary(response.body());
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private void renderTransactionSummary(Map<String, Object> body) {
        int total = UiUtils.parseInt(body.get("total"), transactions.size());
        tvTxSectionTitle.setText("Lịch sử giao dịch · " + total);
        Map<String, Object> summary = UiUtils.asMap(body.get("summary"));
        tvTxSummary.setText("Thu " + UiUtils.money(summary.get("income"))
                + " · Chi " + UiUtils.money(summary.get("expense")));

        boolean filtered = !nameFilter.isEmpty() || typeFilter != null;
        tvTxEmpty.setVisibility(transactions.isEmpty() ? View.VISIBLE : View.GONE);
        tvTxEmpty.setText(filtered
                ? "Không có giao dịch nào khớp bộ lọc."
                : "Ví này chưa có giao dịch nào.");
    }

    /** Bộ lọc giao dịch: theo tên (ghi chú, danh mục, thành viên) và theo loại thu/chi. */
    private void showFilterSheet() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        body.addView(label("Tìm theo tên, ghi chú hoặc thành viên"));
        final EditText etName = new EditText(this);
        etName.setHint("Ví dụ: ăn uống, QA Test");
        etName.setSingleLine(true);
        etName.setText(nameFilter);
        UiUtils.styleDialogEditText(this, etName);
        body.addView(etName);

        body.addView(label("Loại giao dịch"));
        final String[] chosen = {typeFilter};
        final String[] chipValues = {null, "INCOME", "EXPENSE"};
        final String[] chipLabels = {"Tất cả", "Thu nhập", "Chi tiêu"};
        final TextView[] chips = new TextView[chipLabels.length];

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setBackgroundResource(R.drawable.bg_segment_track);
        int pad = (int) (3 * getResources().getDisplayMetrics().density);
        chipRow.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < chipLabels.length; i++) {
            final int index = i;
            TextView chip = new TextView(this);
            chip.setText(chipLabels[i]);
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setTextSize(13);
            chip.setLayoutParams(new LinearLayout.LayoutParams(
                    0, (int) (36 * getResources().getDisplayMetrics().density), 1f));
            chip.setOnClickListener(v -> {
                chosen[0] = chipValues[index];
                for (int j = 0; j < chips.length; j++) {
                    boolean on = chipValues[j] == null ? chosen[0] == null : chipValues[j].equals(chosen[0]);
                    styleSegment(chips[j], on);
                }
            });
            chips[i] = chip;
            chipRow.addView(chip);
        }
        for (int i = 0; i < chips.length; i++) {
            boolean on = chipValues[i] == null ? chosen[0] == null : chipValues[i].equals(chosen[0]);
            styleSegment(chips[i], on);
        }
        body.addView(chipRow);

        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetForm(this,
                "Lọc giao dịch", body,
                new String[]{"Xóa lọc", "Áp dụng"},
                new ModernBottomSheetHelper.SheetAction[]{
                        (sheet, button) -> {
                            nameFilter = "";
                            typeFilter = null;
                            paintSegments();
                            loadTransactions();
                            return true;
                        },
                        (sheet, button) -> {
                            nameFilter = etName.getText().toString().trim();
                            typeFilter = chosen[0];
                            paintSegments();
                            loadTransactions();
                            return true;
                        }
                },
                null));
    }

    // ------------------------------------------------- Thành viên ví

    /** Danh sách thành viên hiện ngay trên màn hình, chỉ chiếm đúng khoảng cần để thấy hết. */
    private void loadMembers() {
        api.getWalletMembers(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được thành viên", response);
                    return;
                }
                List<Map<String, Object>> members = new ArrayList<>();
                UiUtils.collectList(response.body(), "members", members);
                renderMembers(members);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi mạng", t);
            }
        });
    }

    private void renderMembers(List<Map<String, Object>> members) {
        memberList = findViewById(R.id.llMemberList);
        tvMembersTitle = findViewById(R.id.tvMembersTitle);
        addMemberButton = findViewById(R.id.btnAddMember);
        memberList.removeAllViews();
        // Hiện đủ mọi thành viên: khối đầu trang cuộn theo danh sách nên không cần giới hạn chiều cao.
        showAllMembers();

        tvMembersTitle.setText(members.isEmpty()
                ? "Thành viên ví"
                : "Thành viên ví · " + members.size());

        // Chỉ chủ ví mới thu hồi được quyền của người khác, nên xác định quyền trước khi gắn sự kiện.
        boolean meIsOwner = false;
        for (Map<String, Object> member : members) {
            if (isMe(member) && "OWNER".equalsIgnoreCase(String.valueOf(member.get("role")))) {
                meIsOwner = true;
                break;
            }
        }
        final boolean canRevoke = meIsOwner;

        LayoutInflater inflater = getLayoutInflater();
        for (Map<String, Object> member : members) {
            View row = inflater.inflate(R.layout.item_wallet_member, memberList, false);
            String fullName = String.valueOf(member.get("full_name"));
            boolean owner = "OWNER".equalsIgnoreCase(String.valueOf(member.get("role")));

            ((TextView) row.findViewById(R.id.tvMemberAvatar)).setText(initial(fullName));
            ((TextView) row.findViewById(R.id.tvMemberName)).setText(
                    fullName + (isMe(member) ? " (bạn)" : ""));
            ((TextView) row.findViewById(R.id.tvMemberRole)).setText(
                    (owner ? "Chủ ví" : "Thành viên") + " · " + member.get("email"));
            row.setOnClickListener(v -> {
                if (canRevoke) revokeMember(member);
            });
            memberList.addView(row);
        }

        if (members.isEmpty()) {
            TextView note = new TextView(this);
            note.setText("Ví này chưa chia sẻ cho ai.");
            note.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
            note.setTextSize(12);
            note.setPadding(0, (int) (6 * getResources().getDisplayMetrics().density), 0, 0);
            memberList.addView(note);
        }

        addMemberButton.setVisibility(canRevoke ? View.VISIBLE : View.GONE);
        addMemberButton.setOnClickListener(v -> showAddMemberDialog());
    }

    /**
     * Khung thành viên cao theo nội dung để hiện đủ mọi thành viên. Khối đầu trang nằm trong header
     * của danh sách nên số lượng thành viên không còn lấy mất chỗ cố định của lịch sử giao dịch.
     */
    private void showAllMembers() {
        View box = findViewById(R.id.svMemberList);
        if (box == null) return;
        android.view.ViewGroup.LayoutParams params = box.getLayoutParams();
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        box.setLayoutParams(params);
    }

    private boolean isMe(Map<String, Object> member) {
        return UiUtils.parseInt(member.get("user_id"), 0) == session.getUserId();
    }

    /** Chữ cái đầu của tên thành viên, dùng làm ảnh đại diện chữ. */
    private String initial(String name) {
        String trimmed = name == null ? "" : name.trim();
        return trimmed.isEmpty() ? "?" : trimmed.substring(0, 1).toUpperCase();
    }

    /** Thêm thành viên theo email rồi vẽ lại danh sách để thấy ngay kết quả. */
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
                                loadMembers();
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
                                loadMembers();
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
        try {
            amount = Double.parseDouble(raw.trim());
        } catch (Exception error) {
            toast("Nhập ngưỡng là số hợp lệ");
            return;
        }
        if (amount < 0) {
            toast("Ngưỡng không được âm");
            return;
        }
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
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    // ------------------------------------------------- Duyệt khoản chi đang chờ

    /** Danh sách khoản chi đang chờ chủ ví duyệt; bấm một dòng để duyệt hoặc từ chối. */
    private void loadPendingApprovals() {
        api.getWalletApprovals(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    showApiError("Không tải được yêu cầu duyệt", response);
                    return;
                }
                List<Map<String, Object>> approvals = new ArrayList<>();
                UiUtils.collectList(response.body(), "approvals", approvals);
                List<String> labels = new ArrayList<>();
                for (Map<String, Object> item : approvals) {
                    labels.add(item.get("requester_name") + " · " + item.get("category_name") + " · "
                            + UiUtils.money(item.get("amount")) + "\n   " + item.get("note"));
                }
                if (approvals.isEmpty()) {
                    toast("Không có khoản chi đang chờ duyệt");
                    return;
                }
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
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi kết nối", t);
            }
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
                    loadTransactions();
                    loadRejectedApprovals();
                } else showApiError("Không xử lý được yêu cầu", response);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    // ------------------------------------------------- Khoản chi bị từ chối

    /**
     * Khoản chi đã bị chủ ví từ chối. Khoản chi bị từ chối không sinh giao dịch, nên nếu không có
     * mục này thì thành viên không hề biết mình vừa bị từ chối.
     */
    private void loadRejectedApprovals() {
        api.getRejectedApprovals(bearerToken, walletId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) return;
                UiUtils.collectList(response.body(), "approvals", rejectedApprovals);
                renderRejectedCard();
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                // Mất mạng: giữ nguyên thẻ đang hiện, không chặn phần lịch sử giao dịch.
            }
        });
    }

    private void renderRejectedCard() {
        TextView card = findViewById(R.id.tvRejectedCard);
        if (card == null) return;
        if (rejectedApprovals.isEmpty()) {
            card.setVisibility(View.GONE);
            return;
        }
        card.setVisibility(View.VISIBLE);
        card.setText("⚠ " + rejectedApprovals.size() + " khoản chi bị từ chối · Xem");
        card.setOnClickListener(v -> showRejectedApprovals());
    }

    private void showRejectedApprovals() {
        List<String> labels = new ArrayList<>();
        for (Map<String, Object> item : rejectedApprovals) {
            String reviewer = item.get("reviewer_name") == null ? "chủ ví" : String.valueOf(item.get("reviewer_name"));
            labels.add(item.get("requester_name") + " · " + item.get("category_name") + " · "
                    + UiUtils.money(item.get("amount"))
                    + (item.get("note") == null ? "" : "\n   " + item.get("note"))
                    + "\n   Bị từ chối bởi " + reviewer + " · " + UiUtils.dateTime(item.get("reviewed_at")));
        }
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Khoản chi bị từ chối", null, labels.toArray(new String[0]), null, "Đóng"));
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
                            + "\n   " + UiUtils.dateTime(item.get("created_at"));
                    labels.add(line);
                }
                if (labels.isEmpty()) labels.add("Chưa có hoạt động");
                ModernBottomSheetHelper.showBottomSheet(WalletDetailActivity.this, ModernBottomSheetHelper.sheetRows(WalletDetailActivity.this,
                        "Hoạt động: " + walletName, null, labels.toArray(new String[0]), null, "Đóng"));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showNetworkError("Lỗi kết nối", t);
            }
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
        // Ví chia sẻ: máy chủ chặn xóa vĩnh viễn để không mất lịch sử chung của các thành viên,
        // nên nói rõ lý do và đề nghị lưu trữ thay vì để người dùng gặp lỗi sau khi đã xác nhận.
        if (Boolean.TRUE.equals(wallet.get("is_shared"))) {
            ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetForm(this,
                    "Xóa ví và toàn bộ lịch sử",
                    ModernBottomSheetHelper.sheetBody(this,
                            "Ví \"" + walletName + "\" đang chia sẻ cho thành viên khác nên không xóa vĩnh viễn được: "
                                    + "lịch sử chung của mọi thành viên sẽ mất theo. Bạn có thể lưu trữ ví để ẩn khỏi "
                                    + "danh sách mà vẫn giữ nguyên lịch sử.",
                            null),
                    new String[]{"Lưu trữ ví"},
                    new ModernBottomSheetHelper.SheetAction[]{
                            (sheet, button) -> {
                                confirmArchive();
                                return true;
                            }
                    },
                    "Đóng"));
            return;
        }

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

    // ------------------------------------------------- Đối chiếu số dư và sổ cái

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
                    loadTransactions();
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
                            .append(" | ").append(UiUtils.dateTime(entry.get("created_at")))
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
