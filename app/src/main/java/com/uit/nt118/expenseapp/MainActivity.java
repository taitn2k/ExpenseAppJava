package com.uit.nt118.expenseapp;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình chính: danh sách giao dịch có lọc/tìm kiếm/phân trang DO SERVER thực hiện,
 * xem được khi offline nhờ bộ nhớ đệm, và mở các màn hình nghiệp vụ mới từ menu.
 */
public class MainActivity extends AppCompatActivity {
    private static final int RECEIPT_IMAGE_REQUEST = 721;
    private EditText receiptAmountField, receiptNoteField, receiptDateField;

    private TextView tvWelcome, tvBalance, tvOfflineInfo, tvIncomeValue, tvExpenseValue, tvListCaption;
    private TextView chipAll, chipIncome, chipExpense;
    private EditText etSearchTx;
    private LinearLayout statsRow;
    private ProgressBar barSpend;
    private ListView lvTransactions;
    private Button btnAddTx, btnStats, btnLoadMore, btnLogout;

    private SessionManager session;
    private OfflineStore offline;
    private SyncManager syncManager;
    private String bearerToken;
    private ApiService apiService;

    // Dữ liệu hiển thị (đã lọc/phân trang ở server)
    private final List<Map<String, Object>> transactionsData = new ArrayList<>();
    private TransactionAdapter txAdapter;

    private final List<Integer> categoryIds = new ArrayList<>();
    private final List<String> categoryNames = new ArrayList<>();
    private final List<String> categoryTypes = new ArrayList<>();

    private String selectedFilterType = "ALL";
    private String searchQuery = "";

    private int currentPage = 1;
    private int totalPages = 1;
    private int totalCount = 0;
    private int walletCount = 0;

    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        UiUtils.applySystemBarInsets(findViewById(android.R.id.content));
        OfflineBanner.attach(this);

        session = new SessionManager(this);
        offline = new OfflineStore(this);
        syncManager = new SyncManager(this);

        if (!session.hasSession()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        bearerToken = session.bearer();
        // Kiểm tra nhắc định kỳ / cảnh báo ngân sách chạy cả khi app đã đóng (WorkManager)
        NotificationScheduler.schedule(this);

        // Thông báo: tạo kênh và xin quyền (Android 13 trở lên mới cần hỏi người dùng)
        NotificationHelper.ensureChannel(this);
        requestNotificationPermission();

        // Khối số dư, thao tác nằm ở header và nút tải thêm nằm ở footer của danh sách,
        // nhờ vậy cả màn hình cuộn liền mạch và danh sách giao dịch luôn đủ chỗ hiển thị.
        lvTransactions = findViewById(R.id.lvTransactions);
        View mainHeader = getLayoutInflater().inflate(R.layout.view_main_header, lvTransactions, false);
        lvTransactions.addHeaderView(mainHeader, null, false);
        View listFooter = getLayoutInflater().inflate(R.layout.view_list_footer, lvTransactions, false);
        lvTransactions.addFooterView(listFooter, null, false);

        tvWelcome = mainHeader.findViewById(R.id.tvWelcome);
        tvBalance = mainHeader.findViewById(R.id.tvBalance);
        tvOfflineInfo = mainHeader.findViewById(R.id.tvOfflineInfo);
        tvListCaption = mainHeader.findViewById(R.id.tvListCaption);
        statsRow = mainHeader.findViewById(R.id.statsRow);
        tvIncomeValue = mainHeader.findViewById(R.id.tvIncomeValue);
        tvExpenseValue = mainHeader.findViewById(R.id.tvExpenseValue);
        barSpend = mainHeader.findViewById(R.id.barSpend);
        chipAll = mainHeader.findViewById(R.id.chipAll);
        chipIncome = mainHeader.findViewById(R.id.chipIncome);
        chipExpense = mainHeader.findViewById(R.id.chipExpense);
        etSearchTx = mainHeader.findViewById(R.id.etSearchTx);
        btnAddTx = mainHeader.findViewById(R.id.btnAddTx);
        btnStats = mainHeader.findViewById(R.id.btnStats);
        btnLogout = mainHeader.findViewById(R.id.btnLogout);
        btnLoadMore = listFooter.findViewById(R.id.btnLoadMore);

        tvWelcome.setText("Xin chào, " + session.getFullName());

        txAdapter = new TransactionAdapter(this, transactionsData);
        lvTransactions.setAdapter(txAdapter);

        setupFilterAndSearch();

        apiService = ApiClient.getClient().create(ApiService.class);

        loadCategories();
        syncThenLoad();

        btnAddTx.setOnClickListener(v -> showAddTransactionDialog());
        btnStats.setOnClickListener(v -> loadStatsOverview());
        btnLoadMore.setOnClickListener(v -> {
            if (currentPage < totalPages) {
                currentPage += 1;
                loadTransactions(false);
            } else {
                toast("Đã hiển thị hết giao dịch");
            }
        });

        lvTransactions.setOnItemClickListener((parent, view, position, id) -> {
            int index = position - lvTransactions.getHeaderViewsCount();
            if (index < 0 || index >= transactionsData.size()) return;
            showEditTransactionDialog(transactionsData.get(index));
        });

        lvTransactions.setOnItemLongClickListener((parent, view, position, id) -> {
            int index = position - lvTransactions.getHeaderViewsCount();
            if (index < 0 || index >= transactionsData.size()) return true;
            Map<String, Object> tx = transactionsData.get(index);
            Object idObj = tx.get("transaction_id");
            if (idObj == null) return true;

            int txId = parseInt(idObj, -1);
            if (txId <= 0) return true;
            String note = tx.get("note") != null ? tx.get("note").toString() : "giao dịch này";

            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Xóa giao dịch")
                    .setMessage("Bạn có chắc muốn xóa \"" + note + "\"?")
                    .setPositiveButton("Xóa", (dialog, which) -> deleteTransactionById(txId))
                    .setNegativeButton("Hủy", null)
                    .show();
            return true;
        });

        btnLogout.setOnClickListener(v -> logout());
        findViewById(R.id.btnOverflow).setOnClickListener(this::showMainMenu);
    }

    // ---------------------------------------------------------------- Menu

    /** Menu nghiệp vụ mở từ nút ⋮ trên thanh tiêu đề (ActionBar đã bỏ để không đè nội dung). */
    private void showMainMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.main_menu, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> handleMenuAction(item.getItemId()));
        popup.show();
    }

    private boolean handleMenuAction(int id) {
        if (id == R.id.menu_insights) {
            startActivity(new Intent(this, InsightsActivity.class));
            return true;
        }
        if (id == R.id.menu_wallets) {
            startActivity(new Intent(this, WalletsActivity.class));
            return true;
        }
        if (id == R.id.menu_budgets) {
            startActivity(new Intent(this, BudgetsActivity.class));
            return true;
        }
        if (id == R.id.menu_recurring) {
            startActivity(new Intent(this, RecurringActivity.class));
            return true;
        }
        if (id == R.id.menu_debts) {
            startActivity(new Intent(this, DebtsActivity.class));
            return true;
        }
        if (id == R.id.menu_goals) {
            startActivity(new Intent(this, GoalsActivity.class));
            return true;
        }
        if (id == R.id.menu_reports) {
            startActivity(new Intent(this, ReportsActivity.class));
            return true;
        }
        if (id == R.id.menu_sync) {
            syncThenLoad();
            return true;
        }
        if (id == R.id.menu_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return false;
    }

    // ------------------------------------------------- Trạng thái mạng (Wi-Fi/4G)

    private boolean connectivityKnown = false;

    /** Mạng đổi trạng thái: có mạng thì đồng bộ lại, mất mạng thì chuyển sang bộ nhớ đệm. */
    private final ConnectivityMonitor.Listener connectivityListener = online -> {
        if (!connectivityKnown) {
            connectivityKnown = true;
            return;
        }
        if (online) {
            toast("Đã có mạng trở lại - đang đồng bộ dữ liệu");
            syncThenLoad();
        } else {
            toast("Mất kết nối mạng - đang xem dữ liệu offline");
            showCachedTransactions("Thiết bị vừa mất kết nối");
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        connectivityKnown = false;
        ConnectivityMonitor.of(this).addListener(connectivityListener);
    }

    @Override
    protected void onStop() {
        ConnectivityMonitor.of(this).removeListener(connectivityListener);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Quay lại từ màn hình khác: nạp lại số dư và giao dịch (ví/ngân sách có thể vừa đổi)
        if (session != null && session.hasSession()) {
            loadTransactions(true);
            // Nhắc giao dịch định kỳ tới hạn và cảnh báo ngân sách chạm ngưỡng
            NotificationHelper.checkAndNotify(this, apiService, bearerToken);
        }
    }

    /** Android 13 trở lên phải được người dùng đồng ý mới hiện được thông báo. */
    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (NotificationHelper.canNotify(this)) return;
        ActivityCompat.requestPermissions(this,
                new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1001);
    }

    // ---------------------------------------------------------------- Lọc và tìm kiếm (server)

    private boolean handleUnauthorized(Response<?> response) {
        if (response == null || response.code() != 401) {
            return false;
        }
        session.clear();
        offline.clearAll();
        Toast.makeText(this, "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại", Toast.LENGTH_LONG).show();
        startActivity(new Intent(this, LoginActivity.class));
        finish();
        return true;
    }

    private void setupFilterAndSearch() {
        chipAll.setOnClickListener(v -> selectFilter("ALL"));
        chipIncome.setOnClickListener(v -> selectFilter("INCOME"));
        chipExpense.setOnClickListener(v -> selectFilter("EXPENSE"));
        applyFilterChips();

        etSearchTx.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                // Chờ người dùng ngừng gõ rồi mới gọi server, tránh gửi request mỗi ký tự
                if (pendingSearch != null) {
                    searchHandler.removeCallbacks(pendingSearch);
                }
                pendingSearch = () -> {
                    currentPage = 1;
                    loadTransactions(true);
                };
                searchHandler.postDelayed(pendingSearch, 400);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    /** Đổi bộ lọc loại giao dịch rồi tải lại trang đầu. */
    private void selectFilter(String type) {
        if (type.equals(selectedFilterType)) {
            return;
        }
        selectedFilterType = type;
        applyFilterChips();
        currentPage = 1;
        loadTransactions(true);
    }

    /** Chip đang chọn được tô xanh neon, các chip còn lại để nền chìm. */
    private void applyFilterChips() {
        styleFilterChip(chipAll, "ALL".equals(selectedFilterType));
        styleFilterChip(chipIncome, "INCOME".equals(selectedFilterType));
        styleFilterChip(chipExpense, "EXPENSE".equals(selectedFilterType));
    }

    private void styleFilterChip(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_on : R.drawable.bg_chip_off);
        chip.setTextColor(ContextCompat.getColor(this, selected ? R.color.accent : R.color.text_secondary));
    }

    /** Tham số lọc/tìm kiếm/phân trang gửi cho server. */
    private Map<String, String> buildQuery() {
        Map<String, String> query = new HashMap<>();
        query.put("page", String.valueOf(currentPage));
        query.put("limit", "20");
        if (!"ALL".equals(selectedFilterType)) {
            query.put("type", selectedFilterType);
        }
        if (!searchQuery.isEmpty()) {
            query.put("q", searchQuery);
        }
        return query;
    }

    /** Đồng bộ offline rồi nạp dữ liệu; nếu mất mạng thì hiển thị bộ nhớ đệm. */
    private void syncThenLoad() {
        syncManager.sync((pushed, failed, cached, online) -> {
            if (online && pushed > 0) {
                toast("Đã gửi " + pushed + " thao tác đã làm khi offline");
            }
            loadTransactions(true);
        });
    }

    private void loadCategories() {
        apiService.getCategories(bearerToken).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    return;
                }
                categoryIds.clear();
                categoryNames.clear();
                categoryTypes.clear();

                for (Map<String, Object> item : response.body()) {
                    int idVal = parseInt(item.get("category_id"), -1);
                    Object nameVal = item.get("name");
                    Object typeVal = item.get("type");
                    if (idVal > 0 && nameVal != null && typeVal != null) {
                        categoryIds.add(idVal);
                        categoryNames.add(nameVal + " (" + typeVal + ")");
                        categoryTypes.add(typeVal.toString());
                    }
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                // Không chặn màn hình khi chỉ tải danh mục thất bại
            }
        });
    }

    /** @param replaceList true: thay danh sách (trang 1 hoặc đổi bộ lọc); false: nối thêm trang sau. */
    private void loadTransactions(boolean replaceList) {
        apiService.getTransactions(bearerToken, buildQuery()).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    Toast.makeText(MainActivity.this, "Lỗi tải giao dịch: " + ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
                    showCachedTransactions("Không tải được từ server");
                    return;
                }

                Map<String, Object> body = response.body();
                NumberFormat vndFormat = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));
                double balance = parseAmount(body.get("balance"));
                tvBalance.setText(vndFormat.format(balance));
                tvBalance.setTextColor(ContextCompat.getColor(MainActivity.this,
                        balance < 0 ? R.color.expense : R.color.income));

                totalCount = parseInt(body.get("total"), 0);
                totalPages = parseInt(body.get("total_pages"), 1);

                List<Map<String, Object>> page = new ArrayList<>();
                UiUtils.collectList(body, "transactions", page);

                if (replaceList) {
                    transactionsData.clear();
                }
                transactionsData.addAll(page);
                renderTransactions();

                // Bộ nhớ đệm chỉ lưu trang đầu không lọc để xem được khi offline
                if (replaceList && currentPage == 1 && "ALL".equals(selectedFilterType) && searchQuery.isEmpty()) {
                    offline.cacheTransactions(page);
                }

                showSyncState("Đang online - lọc/tìm kiếm/phân trang do server thực hiện");
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                showCachedTransactions("Mất kết nối: " + t.getMessage());
            }
        });
    }

    /** Hiển thị danh sách đang có trong bộ nhớ (đã lọc/phân trang ở server). */
    private void renderTransactions() {
        txAdapter.notifyDataSetChanged();
        tvListCaption.setText(transactionsData.isEmpty()
                ? "Chưa có giao dịch"
                : totalCount + " giao dịch");

        btnLoadMore.setEnabled(currentPage < totalPages);
        btnLoadMore.setText(currentPage < totalPages
                ? "Tải thêm (trang " + currentPage + "/" + totalPages + ")"
                : "Đã hết (" + totalCount + " giao dịch)");
    }

    private void showCachedTransactions(String reason) {
        // Truy vấn ngay trên SQLite để bộ lọc và ô tìm kiếm vẫn đúng khi mất mạng
        List<Map<String, Object>> cached = offline.queryCachedTransactions(selectedFilterType, searchQuery, 200);
        if (cached.isEmpty()) {
            boolean filtered = !"ALL".equals(selectedFilterType) || !searchQuery.isEmpty();
            Toast.makeText(this,
                    filtered
                            ? "Không có giao dịch khớp bộ lọc trong bộ nhớ đệm"
                            : "Lỗi kết nối giao dịch: " + reason,
                    Toast.LENGTH_LONG).show();
            return;
        }
        transactionsData.clear();
        transactionsData.addAll(cached);
        totalCount = cached.size();
        totalPages = 1;
        renderTransactions();
        showSyncState("Đang OFFLINE - hiển thị " + cached.size() + " giao dịch từ bộ nhớ đệm" + offlineFilterLabel());
    }

    /** Mô tả bộ lọc đang áp dụng cho danh sách đọc từ bộ nhớ đệm (rỗng khi không lọc gì). */
    private String offlineFilterLabel() {
        if ("ALL".equals(selectedFilterType) && searchQuery.isEmpty()) return "";
        String type = "INCOME".equals(selectedFilterType) ? "thu"
                : "EXPENSE".equals(selectedFilterType) ? "chi" : "tất cả";
        return "\nLọc offline: loại " + type
                + (searchQuery.isEmpty() ? "" : ", từ khoá \"" + searchQuery + "\"");
    }

    private void showSyncState(String text) {
        int pending = offline.pendingCount();
        tvOfflineInfo.setVisibility(View.VISIBLE);
        tvOfflineInfo.setText(text + (pending > 0 ? "\n" + pending + " thao tác đang chờ đồng bộ" : ""));
    }

    // ---------------------------------------------------------------- Thêm/sửa/xoá giao dịch

    private void showAddTransactionDialog() {
        if (categoryIds.isEmpty()) {
            loadCategories();
            Toast.makeText(this, "Đang tải danh mục, thử bấm lại sau giây lát", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, pad);

        final Spinner spCategory = new Spinner(this);
        spCategory.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, categoryNames));
        container.addView(spCategory);

        final EditText etAmount = new EditText(this);
        receiptAmountField = etAmount;
        etAmount.setHint("Số tiền (VD: 35000)");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        container.addView(etAmount);

        final EditText etNote = new EditText(this);
        receiptNoteField = etNote;
        etNote.setHint("Ghi chú (VD: Cơm trưa)");
        etNote.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        container.addView(etNote);

        final EditText etDate = new EditText(this);
        receiptDateField = etDate;
        etDate.setHint("Ngày giao dịch (yyyy-MM-dd)");
        etDate.setText(new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date()));
        UiUtils.attachDatePicker(this, etDate);
        container.addView(etDate);

        Button btnScanReceipt = new Button(this);
        btnScanReceipt.setText("Quét ảnh hóa đơn");
        btnScanReceipt.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(intent, "Chọn ảnh hóa đơn"), RECEIPT_IMAGE_REQUEST);
        });
        container.addView(btnScanReceipt, 0);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Thêm giao dịch")
                .setView(container)
                .setPositiveButton("Lưu", null)
                .setNegativeButton("Hủy", null)
                .create();

        dialog.setOnShowListener(d -> {
            final Button btnSave = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            btnSave.setOnClickListener(v -> {
                int idx = spCategory.getSelectedItemPosition();
                if (idx < 0 || idx >= categoryIds.size()) {
                    Toast.makeText(this, "Chưa chọn được danh mục, thử bấm lại sau giây lát", Toast.LENGTH_SHORT).show();
                    return;
                }

                String amountStr = etAmount.getText().toString().trim();
                double amount = parseAmount(amountStr);
                if (amount <= 0) {
                    Toast.makeText(this, "Số tiền phải lớn hơn 0", Toast.LENGTH_SHORT).show();
                    return;
                }

                Map<String, Object> payload = new HashMap<>();
                payload.put("category_id", categoryIds.get(idx));
                payload.put("amount", amount);
                payload.put("type", categoryTypes.get(idx));
                payload.put("note", etNote.getText().toString().trim());
                payload.put("transaction_date", etDate.getText().toString().trim());
                // Khoá chống trùng: gửi lại khi đồng bộ offline cũng không tạo giao dịch mới
                payload.put("client_ref", OfflineStore.newClientRef());

                btnSave.setEnabled(false);
                apiService.createTransaction(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                    @Override
                    public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                        if (handleUnauthorized(response)) return;
                        if (response.isSuccessful()) {
                            btnSave.setEnabled(true);
                            dialog.dismiss();
                            showBudgetWarnings(response.body());
                            loadTransactions(true);
                            if (statsRow.getVisibility() == View.VISIBLE) {
                                loadStatsOverview();
                            }
                        } else {
                            btnSave.setEnabled(true);
                            Toast.makeText(MainActivity.this, "Lỗi lưu giao dịch: " + ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                        btnSave.setEnabled(true);
                        // Không có mạng: xếp vào hàng đợi, đồng bộ khi có mạng trở lại
                        offline.queueOperation("UPSERT_TRANSACTION", (String) payload.get("client_ref"), payload);
                        Toast.makeText(MainActivity.this,
                                "Đã lưu tạm khi offline, sẽ tự đồng bộ khi có mạng", Toast.LENGTH_LONG).show();
                        dialog.dismiss();
                        showSyncState("Đang OFFLINE - giao dịch mới đã lưu vào hàng đợi");
                    }
                });
            });
        });
        dialog.setOnDismissListener(d -> {
            receiptAmountField = null;
            receiptNoteField = null;
            receiptDateField = null;
        });
        dialog.show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != RECEIPT_IMAGE_REQUEST || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri imageUri = data.getData();
        try {
            InputImage image = InputImage.fromFilePath(this, imageUri);
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                    .addOnSuccessListener(result -> applyReceiptText(result.getText()))
                    .addOnFailureListener(error -> toast("Không đọc được hóa đơn. Thử ảnh rõ hơn."));
        } catch (Exception error) {
            toast("Không mở được ảnh hóa đơn");
        }
    }

    /** Điền gợi ý từ OCR vào biểu mẫu; người dùng kiểm tra và lưu giao dịch như bình thường. */
    private void applyReceiptText(String text) {
        if (text == null || text.trim().isEmpty() || receiptAmountField == null) {
            toast("Không tìm thấy nội dung hóa đơn");
            return;
        }
        String[] lines = text.split("\\R");
        String date = findReceiptDate(text);
        if (date != null && receiptDateField != null) receiptDateField.setText(date);

        String merchant = "";
        for (String line : lines) {
            String candidate = line.trim();
            if (candidate.length() >= 3 && !candidate.matches(".*\\d{3,}.*")) { merchant = candidate; break; }
        }
        if (!merchant.isEmpty() && receiptNoteField != null) receiptNoteField.setText(merchant);

        Double amount = findReceiptAmount(lines);
        if (amount == null) {
            toast("Đã đọc hóa đơn nhưng chưa nhận ra tổng tiền; vui lòng nhập số tiền");
            return;
        }
        receiptAmountField.setText(String.valueOf(amount.longValue()));
        toast("Đã điền thông tin đọc được. Vui lòng kiểm tra trước khi lưu.");
    }

    private static String findReceiptDate(String text) {
        Matcher iso = Pattern.compile("\\b(20\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})\\b").matcher(text);
        if (iso.find()) return String.format(Locale.US, "%04d-%02d-%02d", Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)));
        Matcher local = Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})[/-](20\\d{2})\\b").matcher(text);
        if (local.find()) return String.format(Locale.US, "%04d-%02d-%02d", Integer.parseInt(local.group(3)), Integer.parseInt(local.group(2)), Integer.parseInt(local.group(1)));
        return null;
    }

    private static Double findReceiptAmount(String[] lines) {
        Pattern number = Pattern.compile("(?<!\\d)(\\d[\\d., ]{2,})(?:\\s*(?:đ|vnd))?", Pattern.CASE_INSENSITIVE);
        for (String line : lines) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (!(lower.contains("total") || lower.contains("tổng") || lower.contains("thanh toán") || lower.contains("cộng"))) continue;
            Matcher m = number.matcher(line);
            Double last = null;
            while (m.find()) last = parseReceiptNumber(m.group(1));
            if (last != null && last > 0) return last;
        }
        Double largest = null;
        for (String line : lines) {
            Matcher m = number.matcher(line);
            while (m.find()) {
                Double value = parseReceiptNumber(m.group(1));
                if (value != null && value > 0 && (largest == null || value > largest)) largest = value;
            }
        }
        return largest;
    }

    private static Double parseReceiptNumber(String raw) {
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() < 3) return null;
        try { return Double.parseDouble(digits); } catch (NumberFormatException e) { return null; }
    }

    /** Hiển thị cảnh báo ngân sách nếu giao dịch vừa lưu làm chạm ngưỡng hoặc vượt. */
    private void showBudgetWarnings(Map<String, Object> body) {
        if (body == null) return;
        Object warningsObj = body.get("warnings");
        if (!(warningsObj instanceof List) || ((List<?>) warningsObj).isEmpty()) return;

        StringBuilder text = new StringBuilder();
        for (Object item : (List<?>) warningsObj) {
            if (item instanceof Map) {
                Object message = ((Map<?, ?>) item).get("message");
                if (message != null) {
                    text.append("- ").append(message).append("\n");
                }
            }
        }
        if (text.length() == 0) return;

        new AlertDialog.Builder(this)
                .setTitle("Cảnh báo ngân sách")
                .setMessage(text.toString())
                .setPositiveButton("Đã hiểu", null)
                .show();
    }

    private void showEditTransactionDialog(Map<String, Object> tx) {
        if (categoryIds.isEmpty()) {
            loadCategories();
            Toast.makeText(this, "Đang tải danh mục, thử bấm lại sau giây lát", Toast.LENGTH_SHORT).show();
            return;
        }

        final int txId = parseInt(tx.get("transaction_id"), -1);
        if (txId <= 0) return;

        int currentCatId = parseInt(tx.get("category_id"), categoryIds.get(0));
        double currentAmount = parseAmount(tx.get("amount"));
        String currentNote = tx.get("note") != null ? String.valueOf(tx.get("note")) : "";
        String currentDate = tx.get("transaction_date") != null ? String.valueOf(tx.get("transaction_date")) : "";
        if (currentDate.length() >= 10) {
            currentDate = currentDate.substring(0, 10);
        } else if (currentDate.isEmpty()) {
            currentDate = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
        }

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, pad);

        final Spinner spCategory = new Spinner(this);
        spCategory.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, categoryNames));
        int selectedIdx = categoryIds.indexOf(currentCatId);
        if (selectedIdx >= 0) {
            spCategory.setSelection(selectedIdx);
        }
        container.addView(spCategory);

        final EditText etAmount = new EditText(this);
        etAmount.setHint("Số tiền");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (currentAmount > 0) {
            etAmount.setText(currentAmount == Math.floor(currentAmount)
                    ? String.valueOf((long) currentAmount) : String.valueOf(currentAmount));
        }
        container.addView(etAmount);

        final EditText etNote = new EditText(this);
        etNote.setHint("Ghi chú");
        etNote.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etNote.setText(currentNote);
        container.addView(etNote);

        final EditText etDate = new EditText(this);
        etDate.setHint("Ngày giao dịch (yyyy-MM-dd)");
        etDate.setText(currentDate);
        UiUtils.attachDatePicker(this, etDate);
        container.addView(etDate);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Sửa giao dịch")
                .setView(container)
                .setPositiveButton("Cập nhật", null)
                .setNegativeButton("Hủy", null)
                .create();

        dialog.setOnShowListener(d -> {
            final Button btnSave = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            btnSave.setOnClickListener(v -> {
                int idx = spCategory.getSelectedItemPosition();
                if (idx < 0 || idx >= categoryIds.size()) {
                    Toast.makeText(this, "Chưa chọn được danh mục", Toast.LENGTH_SHORT).show();
                    return;
                }
                double amount = parseAmount(etAmount.getText().toString().trim());
                if (amount <= 0) {
                    Toast.makeText(this, "Số tiền phải lớn hơn 0", Toast.LENGTH_SHORT).show();
                    return;
                }
                String dateStr = etDate.getText().toString().trim();
                if (parseDate(dateStr) == null) {
                    Toast.makeText(this, "Ngày giao dịch không hợp lệ (yyyy-MM-dd)", Toast.LENGTH_SHORT).show();
                    return;
                }

                Map<String, Object> payload = new HashMap<>();
                payload.put("category_id", categoryIds.get(idx));
                payload.put("amount", amount);
                payload.put("type", categoryTypes.get(idx));
                payload.put("note", etNote.getText().toString().trim());
                payload.put("transaction_date", dateStr);

                btnSave.setEnabled(false);
                updateTransactionById(txId, payload, btnSave, dialog);
            });
        });
        dialog.show();
    }

    private void updateTransactionById(int txId, Map<String, Object> payload, Button btnSave, AlertDialog dialog) {
        apiService.updateTransaction(bearerToken, txId, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    Toast.makeText(MainActivity.this, "Đã cập nhật giao dịch", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    showBudgetWarnings(response.body());
                    loadTransactions(true);
                    if (statsRow.getVisibility() == View.VISIBLE) {
                        loadStatsOverview();
                    }
                } else {
                    btnSave.setEnabled(true);
                    Toast.makeText(MainActivity.this, "Lỗi cập nhật: " + ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                btnSave.setEnabled(true);
                Toast.makeText(MainActivity.this, "Không sửa được khi offline: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void deleteTransactionById(int txId) {
        apiService.deleteTransaction(bearerToken, txId).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    Toast.makeText(MainActivity.this, "Đã xóa giao dịch", Toast.LENGTH_SHORT).show();
                    loadTransactions(true);
                    if (statsRow.getVisibility() == View.VISIBLE) {
                        loadStatsOverview();
                    }
                } else {
                    Toast.makeText(MainActivity.this, "Không xóa được: " + ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                Toast.makeText(MainActivity.this, "Lỗi mạng: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadStatsOverview() {
        apiService.getStatsOverview(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful() || response.body() == null) {
                    Toast.makeText(MainActivity.this, "Lỗi tải thống kê: " + ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
                    return;
                }
                Map<String, Object> stats = response.body();
                NumberFormat vnd = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));
                double income = parseAmount(stats.get("total_income"));
                double expense = parseAmount(stats.get("total_expense"));
                tvIncomeValue.setText(vnd.format(income));
                tvExpenseValue.setText(vnd.format(expense));
                double total = income + expense;
                barSpend.setProgress(total > 0 ? (int) Math.round(expense * 100 / total) : 0);
                statsRow.setVisibility(View.VISIBLE);
                walletCount = UiUtils.parseInt(stats.get("total_transactions"), 0);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                Toast.makeText(MainActivity.this, "Lỗi tải thống kê: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void logout() {
        Map<String, Object> body = new HashMap<>();
        body.put("refresh_token", session.getRefreshToken());
        apiService.logout(bearerToken, body).enqueue(new Callback<Map<String, Object>>() {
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
        startActivity(new Intent(MainActivity.this, LoginActivity.class));
        finish();
    }

    // ---------------------------------------------------------------- Tiện ích

    /** Mở hộp chọn ngày và ghi ngày đã chọn (yyyy-MM-dd) vào ô nhập. */
    private void showDatePicker(final EditText target, String currentValue) {
        Calendar calendar = Calendar.getInstance();
        Date parsed = parseDate(currentValue);
        if (parsed != null) {
            calendar.setTime(parsed);
        }
        new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(year, month, dayOfMonth);
            target.setText(new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(picked.getTime()));
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private Date parseDate(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        format.setLenient(false);
        try {
            return format.parse(value.trim());
        } catch (ParseException e) {
            return null;
        }
    }

    private double parseAmount(Object value) {
        return UiUtils.parseAmount(value);
    }

    private int parseInt(Object value, int defaultVal) {
        return UiUtils.parseInt(value, defaultVal);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
