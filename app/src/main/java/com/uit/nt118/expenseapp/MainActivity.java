package com.uit.nt118.expenseapp;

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
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomnavigation.BottomNavigationView;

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
    private ImageButton btnToggleBalance;
    private ImageButton btnBudgetWarning;
    /** Ngân sách đã vượt hạn mức, dùng cho dấu chấm than trên trang chính. */
    private final List<Map<String, Object>> exceededBudgets = new ArrayList<>();
    private TextView chipAll, chipIncome, chipExpense;
    private EditText etSearchTx;
    private LinearLayout statsRow;
    private ProgressBar barSpend;
    private ListView lvTransactions;
    private Button btnStats, btnLoadMore, btnAdvancedFilters;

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
    private final List<Integer> walletFilterIds = new ArrayList<>();
    private final List<String> walletFilterNames = new ArrayList<>();
    private final List<Boolean> walletFilterShared = new ArrayList<>();

    private String selectedFilterType = "ALL";
    private String searchQuery = "";
    private String filterFrom = "", filterTo = "", filterMinAmount = "", filterMaxAmount = "";
    private String filterCategoryId = "", filterWalletId = "";
    private String currentBalanceText = "0 ₫";
    private boolean balanceHidden;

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
        btnToggleBalance = mainHeader.findViewById(R.id.btnToggleBalance);
        btnBudgetWarning = mainHeader.findViewById(R.id.btnBudgetWarning);
        btnBudgetWarning.setOnClickListener(v -> showExceededBudgets());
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
        btnAdvancedFilters = mainHeader.findViewById(R.id.btnAdvancedFilters);
        btnStats = mainHeader.findViewById(R.id.btnStats);
        btnLoadMore = listFooter.findViewById(R.id.btnLoadMore);

        tvWelcome.setText("Xin chào, " + session.getFullName());
        balanceHidden = getSharedPreferences("ui_prefs", MODE_PRIVATE)
                .getBoolean("balance_hidden_" + session.getUserId(), false);
        btnToggleBalance.setOnClickListener(v -> {
            balanceHidden = !balanceHidden;
            getSharedPreferences("ui_prefs", MODE_PRIVATE).edit()
                    .putBoolean("balance_hidden_" + session.getUserId(), balanceHidden)
                    .apply();
            renderBalance();
        });
        renderBalance();

        txAdapter = new TransactionAdapter(this, transactionsData);
        lvTransactions.setAdapter(txAdapter);

        setupFilterAndSearch();

        apiService = ApiClient.getClient().create(ApiService.class);

        loadCategories();
        loadWalletFilterOptions();
        syncThenLoad();

        findViewById(R.id.fabQuickAdd).setOnClickListener(this::showQuickAddMenu);
        btnStats.setOnClickListener(v -> loadStatsOverview());
        btnAdvancedFilters.setOnClickListener(v -> showAdvancedFilters());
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

            ModernBottomSheetHelper.showBottomSheet(MainActivity.this, ModernBottomSheetHelper.sheetConfirm(MainActivity.this,
                    "Xóa giao dịch",
                    "Bạn có chắc muốn xóa \"" + note + "\"?",
                    "Xóa",
                    (sheet, button) -> {
                        deleteTransactionById(txId);
                        return true;
                    }));
            return true;
        });

        findViewById(R.id.btnRefresh).setOnClickListener(v -> syncThenLoad());
        findViewById(R.id.btnOverflow).setOnClickListener(this::showMainMenu);
        BottomNavigationView navigation = findViewById(R.id.bottomNavigation);
        navigation.setSelectedItemId(R.id.nav_home);
        navigation.setOnItemSelectedListener(item -> navigateToTab(item.getItemId()));
        // Chạm lại tab Trang chủ khi đang ở trang chủ: không điều hướng nhưng vẫn phải được xử lý.
        navigation.setOnItemReselectedListener(item -> navigateToTab(item.getItemId()));
    }

    /** Mở màn hình của tab cấp cao; tab Trang chủ chính là màn hình này nên chỉ cần giữ chỉ báo. */
    private boolean navigateToTab(int itemId) {
        Class<?> destination;
        if (itemId == R.id.nav_home) return true;
        if (itemId == R.id.nav_reports) destination = ReportsActivity.class;
        else if (itemId == R.id.nav_wallets) destination = WalletsActivity.class;
        else if (itemId == R.id.nav_more) destination = MoreActivity.class;
        else return false;
        Intent intent = new Intent(this, destination);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        return true;
    }

    // ---------------------------------------------------------------- Menu

    /** Menu nghiệp vụ mở từ nút ⋮ trên thanh tiêu đề (ActionBar đã bỏ để không đè nội dung). */
    private void showMainMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.main_menu, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> handleMenuAction(item.getItemId()));
        popup.show();
    }

    // Style helpers moved to UiUtils (styleDialogEditText, styleDialogSpinner, dialogContainer)

    /** FAB nhóm thao tác tạo giao dịch để trang chủ giữ được không gian cho danh sách. */
    private void showQuickAddMenu(View anchor) {
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetRows(this,
                "Tạo mới", null, new String[]{"Thêm giao dịch", "Chia hóa đơn"},
                new ModernBottomSheetHelper.SheetAction[]{
                        (sheet, button) -> {
                            showAddTransactionDialog();
                            return true;
                        },
                        (sheet, button) -> {
                            showSplitBillDialog();
                            return true;
                        }
                },
                "Đóng"));
    }

    private boolean handleMenuAction(int id) {
        if (id == R.id.menu_more) {
            startActivity(new Intent(this, MoreActivity.class));
            return true;
        }
        if (id == R.id.menu_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        if (id == R.id.menu_logout) {
            logout();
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
        // Quay lại dashboard bằng nút Quay lại: chỉ báo tab phải trở về "Trang chủ" như màn hình đang xem.
        BottomNavigationView navigation = findViewById(R.id.bottomNavigation);
        if (navigation != null && navigation.getSelectedItemId() != R.id.nav_home) {
            navigation.setSelectedItemId(R.id.nav_home);
        }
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
        if (!filterFrom.isEmpty()) query.put("from", filterFrom);
        if (!filterTo.isEmpty()) query.put("to", filterTo);
        if (!filterCategoryId.isEmpty()) query.put("category_id", filterCategoryId);
        if (!filterWalletId.isEmpty()) query.put("wallet_id", filterWalletId);
        if (!filterMinAmount.isEmpty()) query.put("min_amount", filterMinAmount);
        if (!filterMaxAmount.isEmpty()) query.put("max_amount", filterMaxAmount);
        return query;
    }

    private void loadWalletFilterOptions() {
        apiService.getWallets(bearerToken, new HashMap<>()).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                List<Map<String, Object>> items = new ArrayList<>();
                UiUtils.collectList(response.body(), "wallets", items);
                walletFilterIds.clear();
                walletFilterNames.clear();
                walletFilterShared.clear();
                for (Map<String, Object> item : items) {
                    walletFilterIds.add(parseInt(item.get("wallet_id"), 0));
                    walletFilterNames.add(String.valueOf(item.get("name")));
                    walletFilterShared.add(Boolean.TRUE.equals(item.get("is_shared")));
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) { }
        });
    }

    private void showAdvancedFilters() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);

        EditText from = new EditText(this);
        from.setHint("Từ ngày (yyyy-MM-dd)");
        from.setText(filterFrom);
        UiUtils.attachDatePicker(this, from);
        UiUtils.styleDialogEditText(this, from);
        form.addView(from);
        EditText to = new EditText(this);
        to.setHint("Đến ngày (yyyy-MM-dd)");
        to.setText(filterTo);
        UiUtils.attachDatePicker(this, to);
        UiUtils.styleDialogEditText(this, to);
        form.addView(to);

        EditText min = new EditText(this);
        min.setHint("Từ bao nhiêu tiền");
        min.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        min.setText(filterMinAmount);
        UiUtils.styleDialogEditText(this, min);
        form.addView(min);
        EditText max = new EditText(this);
        max.setHint("Đến bao nhiêu tiền");
        max.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        max.setText(filterMaxAmount);
        UiUtils.styleDialogEditText(this, max);
        form.addView(max);

        List<String> categoryLabels = new ArrayList<>();
        categoryLabels.add("Tất cả danh mục");
        categoryLabels.addAll(categoryNames);
        Spinner category = new Spinner(this);
        category.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, categoryLabels));
        int selectedCategory = categoryIds.indexOf(parseInt(filterCategoryId, -1));
        if (selectedCategory >= 0) category.setSelection(selectedCategory + 1);
        UiUtils.styleDialogSpinner(this, category);
        form.addView(category);

        List<String> walletLabels = new ArrayList<>();
        walletLabels.add("Tất cả ví");
        walletLabels.addAll(walletFilterNames);
        Spinner wallet = new Spinner(this);
        wallet.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, walletLabels));
        int selectedWallet = walletFilterIds.indexOf(parseInt(filterWalletId, -1));
        if (selectedWallet >= 0) wallet.setSelection(selectedWallet + 1);
        UiUtils.styleDialogSpinner(this, wallet);
        form.addView(wallet);

        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetForm(this, "Lọc giao dịch", form,
                new String[]{"Xóa lọc", "Áp dụng"},
                new ModernBottomSheetHelper.SheetAction[]{
                        (sheet, button) -> {
                            filterFrom = filterTo = filterMinAmount = filterMaxAmount = "";
                            filterCategoryId = filterWalletId = "";
                            currentPage = 1;
                            updateAdvancedFilterLabel();
                            loadTransactions(true);
                            return true;
                        },
                        (sheet, button) -> {
                            filterFrom = from.getText().toString().trim();
                            filterTo = to.getText().toString().trim();
                            filterMinAmount = min.getText().toString().trim();
                            filterMaxAmount = max.getText().toString().trim();
                            int categoryPosition = category.getSelectedItemPosition();
                            filterCategoryId = categoryPosition > 0 && categoryPosition <= categoryIds.size()
                                    ? String.valueOf(categoryIds.get(categoryPosition - 1)) : "";
                            int walletPosition = wallet.getSelectedItemPosition();
                            filterWalletId = walletPosition > 0 && walletPosition <= walletFilterIds.size()
                                    ? String.valueOf(walletFilterIds.get(walletPosition - 1)) : "";
                            currentPage = 1;
                            updateAdvancedFilterLabel();
                            loadTransactions(true);
                            return true;
                        }
                },
                null));
    }

    private void updateAdvancedFilterLabel() {
        btnAdvancedFilters.setText(hasAdvancedFilters() ? "Lọc nâng cao · Đang bật" : "Lọc nâng cao");
    }

    private boolean hasAdvancedFilters() {
        return !filterFrom.isEmpty() || !filterTo.isEmpty() || !filterMinAmount.isEmpty()
                || !filterMaxAmount.isEmpty() || !filterCategoryId.isEmpty() || !filterWalletId.isEmpty();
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
        // Nạp lại cả danh sách (mở màn hình, làm mới, sau khi thêm/sửa/xóa) thì cập nhật luôn
        // dấu chấm than vượt ngân sách ở khối số dư.
        if (replaceList) loadBudgetWarning();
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
                currentBalanceText = vndFormat.format(balance);
                renderBalance();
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
                if (replaceList && currentPage == 1 && "ALL".equals(selectedFilterType)
                        && searchQuery.isEmpty() && !hasAdvancedFilters()) {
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

    private void renderBalance() {
        tvBalance.setText(balanceHidden ? "••••••••" : currentBalanceText);
        btnToggleBalance.setImageResource(balanceHidden ? R.drawable.ic_visibility_off : R.drawable.ic_visibility);
        btnToggleBalance.setContentDescription(balanceHidden ? "Hiện số dư" : "Ẩn số dư");
    }

    private int billParticipantCount(String friendNames) {
        List<String> uniqueNames = new ArrayList<>();
        for (String name : friendNames.split(",")) {
            String normalized = name.trim().toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty() && !uniqueNames.contains(normalized)) uniqueNames.add(normalized);
        }
        return uniqueNames.size() + 1;
    }

    private void showCachedTransactions(String reason) {
        // Truy vấn ngay trên SQLite để bộ lọc và ô tìm kiếm vẫn đúng khi mất mạng
        List<Map<String, Object>> cached = offline.queryCachedTransactions(selectedFilterType, searchQuery, 200);
        cached.removeIf(tx -> !matchesAdvancedFilters(tx));
        if (cached.isEmpty()) {
            boolean filtered = !"ALL".equals(selectedFilterType) || !searchQuery.isEmpty() || hasAdvancedFilters();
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
        if ("ALL".equals(selectedFilterType) && searchQuery.isEmpty() && !hasAdvancedFilters()) return "";
        String type = "INCOME".equals(selectedFilterType) ? "thu"
                : "EXPENSE".equals(selectedFilterType) ? "chi" : "tất cả";
        return "\nLọc offline: loại " + type
                + (searchQuery.isEmpty() ? "" : ", từ khoá \"" + searchQuery + "\"")
                + (hasAdvancedFilters() ? ", kèm bộ lọc nâng cao" : "");
    }

    private boolean matchesAdvancedFilters(Map<String, Object> tx) {
        String date = String.valueOf(tx.get("transaction_date"));
        if (!filterFrom.isEmpty() && date.compareTo(filterFrom) < 0) return false;
        if (!filterTo.isEmpty() && date.compareTo(filterTo) > 0) return false;
        double amount = parseAmount(tx.get("amount"));
        if (!filterMinAmount.isEmpty() && amount < parseAmount(filterMinAmount)) return false;
        if (!filterMaxAmount.isEmpty() && amount > parseAmount(filterMaxAmount)) return false;
        if (!filterCategoryId.isEmpty() && parseInt(tx.get("category_id"), -1) != parseInt(filterCategoryId, -2)) return false;
        return filterWalletId.isEmpty() || parseInt(tx.get("wallet_id"), -1) == parseInt(filterWalletId, -2);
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

        LinearLayout container = UiUtils.dialogContainer(this);

        final Spinner spCategory = new Spinner(this);
        spCategory.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, categoryNames));
        UiUtils.styleDialogSpinner(this, spCategory);
        container.addView(spCategory);

        List<String> walletLabels = new ArrayList<>();
        walletLabels.add("Ví mặc định");
        walletLabels.addAll(walletFilterNames);
        final Spinner spWallet = new Spinner(this);
        spWallet.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, walletLabels));
        UiUtils.styleDialogSpinner(this, spWallet);
        container.addView(spWallet);

        final EditText etAmount = new EditText(this);
        receiptAmountField = etAmount;
        etAmount.setHint("Số tiền (VD: 35000)");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        UiUtils.styleDialogEditText(this, etAmount);
        container.addView(etAmount);

        final EditText etNote = new EditText(this);
        receiptNoteField = etNote;
        etNote.setHint("Ghi chú (VD: Cơm trưa)");
        etNote.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        UiUtils.styleDialogEditText(this, etNote);
        container.addView(etNote);

        final EditText etDate = new EditText(this);
        receiptDateField = etDate;
        etDate.setHint("Ngày giao dịch (yyyy-MM-dd)");
        etDate.setText(new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date()));
        UiUtils.attachDatePicker(this, etDate);
        UiUtils.styleDialogEditText(this, etDate);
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

        final BottomSheetDialog dialog = ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Thêm giao dịch", container, "Lưu", (sheet, btnSave) -> {
                    int idx = spCategory.getSelectedItemPosition();
                    if (idx < 0 || idx >= categoryIds.size()) {
                        Toast.makeText(this, "Chưa chọn được danh mục, thử bấm lại sau giây lát", Toast.LENGTH_SHORT).show();
                        return false;
                    }

                    String amountStr = etAmount.getText().toString().trim();
                    double amount = parseAmount(amountStr);
                    if (amount <= 0) {
                        Toast.makeText(this, "Số tiền phải lớn hơn 0", Toast.LENGTH_SHORT).show();
                        return false;
                    }

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("category_id", categoryIds.get(idx));
                    payload.put("amount", amount);
                    payload.put("type", categoryTypes.get(idx));
                    int walletPosition = spWallet.getSelectedItemPosition();
                    if (walletPosition > 0 && walletPosition <= walletFilterIds.size()) {
                        payload.put("wallet_id", walletFilterIds.get(walletPosition - 1));
                    }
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
                                sheet.dismiss();
                                if (response.body() != null && Boolean.TRUE.equals(response.body().get("pending_approval"))) {
                                    Toast.makeText(MainActivity.this, "Đã gửi yêu cầu chi, đang chờ chủ ví phê duyệt", Toast.LENGTH_LONG).show();
                                } else {
                                    showBudgetWarnings(response.body());
                                }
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
                            sheet.dismiss();
                            showSyncState("Đang OFFLINE - giao dịch mới đã lưu vào hàng đợi");
                        }
                    });
                    return false;
                }));
        dialog.setOnDismissListener(d -> {
            receiptAmountField = null;
            receiptNoteField = null;
            receiptDateField = null;
        });
    }

    /** Tách phần chi của bản thân khỏi các khoản bạn bè nợ lại sau khi thanh toán hóa đơn. */
    private void showSplitBillDialog() {
        if (categoryIds.isEmpty()) {
            loadCategories();
            toast("Đang tải danh mục, thử lại sau giây lát");
            return;
        }
        if (walletFilterIds.isEmpty()) {
            loadWalletFilterOptions();
            toast("Đang tải ví, thử lại sau giây lát");
            return;
        }

        List<Integer> expenseCategoryIds = new ArrayList<>();
        List<String> expenseCategoryNames = new ArrayList<>();
        for (int i = 0; i < categoryIds.size(); i++) {
            if ("EXPENSE".equalsIgnoreCase(categoryTypes.get(i))) {
                expenseCategoryIds.add(categoryIds.get(i));
                expenseCategoryNames.add(categoryNames.get(i));
            }
        }
        if (expenseCategoryIds.isEmpty()) {
            toast("Chưa tải được danh mục chi tiêu");
            return;
        }

        List<Integer> personalWalletIds = new ArrayList<>();
        List<String> personalWalletNames = new ArrayList<>();
        for (int i = 0; i < walletFilterIds.size(); i++) {
            if (i < walletFilterShared.size() && !walletFilterShared.get(i)) {
                personalWalletIds.add(walletFilterIds.get(i));
                personalWalletNames.add(walletFilterNames.get(i));
            }
        }
        if (personalWalletIds.isEmpty()) {
            toast("Chia hóa đơn cần có ví cá nhân");
            return;
        }

        LinearLayout form = UiUtils.dialogContainer(this);

        EditText billName = new EditText(this);
        billName.setHint("Tên hóa đơn (VD: Ăn tối)");
        UiUtils.styleDialogEditText(this, billName);
        form.addView(billName);
        EditText total = new EditText(this);
        total.setHint("Tổng hóa đơn");
        total.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        UiUtils.styleDialogEditText(this, total);
        form.addView(total);

        Spinner mode = new Spinner(this);
        mode.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Chia đều", "Chia theo từng món"}));
        UiUtils.styleDialogSpinner(this, mode);
        form.addView(mode);

        EditText friends = new EditText(this);
        friends.setHint("Tên bạn bè, cách nhau bằng dấu phẩy (VD: An, Bình)");
        friends.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        UiUtils.styleDialogEditText(this, friends);
        form.addView(friends);

        TextView payerLabel = new TextView(this);
        payerLabel.setText("Người thanh toán hóa đơn");
        payerLabel.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        payerLabel.setTextSize(14);
        form.addView(payerLabel);
        Spinner payer = new Spinner(this);
        List<String> payerOptions = new ArrayList<>();
        payerOptions.add("Tôi (" + session.getFullName() + ")");
        ArrayAdapter<String> payerAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, payerOptions);
        payer.setAdapter(payerAdapter);
        form.addView(payer);

        TextView participantCount = new TextView(this);
        participantCount.setText("Số người tham gia: 1 (bao gồm người thanh toán)");
        participantCount.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        participantCount.setTextSize(13);
        int halfPadding = (int) (8 * getResources().getDisplayMetrics().density);
        participantCount.setPadding(0, 0, 0, halfPadding);
        form.addView(participantCount);
        friends.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                participantCount.setText("Số người tham gia: " + billParticipantCount(s.toString())
                        + " (bao gồm người thanh toán)");
                String selectedPayer = payer.getSelectedItem() == null ? "" : String.valueOf(payer.getSelectedItem());
                payerOptions.clear();
                payerOptions.add("Tôi (" + session.getFullName() + ")");
                for (String rawName : s.toString().split(",")) {
                    String name = rawName.trim();
                    if (name.isEmpty() || name.equalsIgnoreCase("Tôi") || name.equalsIgnoreCase("Toi")) continue;
                    boolean exists = false;
                    for (int i = 1; i < payerOptions.size(); i++) {
                        if (payerOptions.get(i).equalsIgnoreCase(name)) { exists = true; break; }
                    }
                    if (!exists) payerOptions.add(name);
                }
                payerAdapter.notifyDataSetChanged();
                int selected = 0;
                for (int i = 1; i < payerOptions.size(); i++) {
                    if (payerOptions.get(i).equalsIgnoreCase(selectedPayer)) { selected = i; break; }
                }
                payer.setSelection(selected);
            }
            @Override public void afterTextChanged(Editable editable) { }
        });

        EditText items = new EditText(this);
        items.setHint("Mỗi dòng: người, món, số tiền\nTôi = " + session.getFullName()
                + "\nVí dụ: Tôi, Món chính, 100000\nAn, Nước, 30000");
        items.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        items.setMinLines(3);
        items.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        UiUtils.styleDialogEditText(this, items);
        form.addView(items);
        items.setVisibility(View.GONE);
        mode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                items.setVisibility(position == 1 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });

        Spinner category = new Spinner(this);
        category.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, expenseCategoryNames));
        form.addView(category);
        Spinner wallet = new Spinner(this);
        wallet.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, personalWalletNames));
        form.addView(wallet);
        EditText date = new EditText(this);
        date.setHint("Ngày hóa đơn (yyyy-MM-dd)");
        date.setText(UiUtils.today());
        UiUtils.attachDatePicker(this, date);
        UiUtils.styleDialogEditText(this, date);
        form.addView(date);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        final String clientRef = OfflineStore.newClientRef();
        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Chia hóa đơn", scroll, "Lưu", (sheet, save) -> {
            String title = billName.getText().toString().trim();
            double totalAmount = parseAmount(total.getText().toString());
            if (title.isEmpty() || totalAmount <= 0) {
                toast("Nhập tên hóa đơn và tổng tiền hợp lệ");
                return false;
            }
            List<String> participantNames = new ArrayList<>();
            for (String name : friends.getText().toString().split(",")) {
                if (!name.trim().isEmpty()) participantNames.add(name.trim());
            }
            if (participantNames.isEmpty()) {
                toast("Nhập tên ít nhất một người bạn");
                return false;
            }

            Map<String, Object> payload = new HashMap<>();
            payload.put("bill_name", title);
            payload.put("total_amount", totalAmount);
            payload.put("mode", mode.getSelectedItemPosition() == 0 ? "EQUAL" : "ITEMS");
            payload.put("participants", participantNames);
            payload.put("payer", payer.getSelectedItemPosition() == 0 ? "Tôi" : String.valueOf(payer.getSelectedItem()));
            payload.put("category_id", expenseCategoryIds.get(category.getSelectedItemPosition()));
            payload.put("wallet_id", personalWalletIds.get(wallet.getSelectedItemPosition()));
            payload.put("transaction_date", date.getText().toString().trim());
            payload.put("client_ref", clientRef);
            if (mode.getSelectedItemPosition() == 1) {
                List<Map<String, Object>> itemRows = new ArrayList<>();
                for (String line : items.getText().toString().split("\\r?\\n")) {
                    if (line.trim().isEmpty()) continue;
                    String[] parts = line.split(",", 3);
                    if (parts.length != 3 || parts[0].trim().isEmpty() || parts[1].trim().isEmpty()
                            || parseAmount(parts[2].trim()) <= 0) {
                        toast("Mỗi dòng món cần theo mẫu: người, tên món, số tiền");
                        return false;
                    }
                    Map<String, Object> item = new HashMap<>();
                    item.put("person", parts[0].trim());
                    item.put("label", parts[1].trim());
                    item.put("amount", parseAmount(parts[2].trim()));
                    itemRows.add(item);
                }
                payload.put("items", itemRows);
            }

            save.setEnabled(false);
            apiService.createBillSplit(bearerToken, payload).enqueue(new Callback<Map<String, Object>>() {
                @Override public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                    if (handleUnauthorized(response)) return;
                    save.setEnabled(true);
                    if (!response.isSuccessful() || response.body() == null) {
                        Toast.makeText(MainActivity.this, "Không chia được hóa đơn: " + ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
                        return;
                    }
                    Map<String, Object> result = response.body();
                    Object loanList = result.get("loans");
                    int loanCount = loanList instanceof List ? ((List<?>) loanList).size() : 0;
                    String payerName = String.valueOf(result.getOrDefault("payer", "Tôi"));
                    if ("Tôi".equalsIgnoreCase(payerName) || "Toi".equalsIgnoreCase(payerName)) {
                        toast("Người trả: " + session.getFullName() + " · " + (participantNames.size() + 1)
                                + " người · phần của bạn " + UiUtils.money(result.get("my_share"))
                                + " và " + loanCount + " khoản cho vay");
                    } else {
                        toast("Người trả: " + payerName + " · " + (participantNames.size() + 1)
                                + " người · bạn nợ " + payerName + " " + UiUtils.money(result.get("my_share")));
                    }
                    showBudgetWarnings(result);
                    sheet.dismiss();
                    loadTransactions(true);
                    if (statsRow.getVisibility() == View.VISIBLE) loadStatsOverview();
                }
                @Override public void onFailure(Call<Map<String, Object>> call, Throwable error) {
                    save.setEnabled(true);
                    Toast.makeText(MainActivity.this, "Không gửi được hóa đơn. Có thể thử lại an toàn.", Toast.LENGTH_LONG).show();
                }
            });
            return false;
        }));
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
        String date = findReceiptDate(text);
        if (date != null && receiptDateField != null) receiptDateField.setText(date);

        String note = ReceiptParser.findNote(text);
        if (note != null && receiptNoteField != null) receiptNoteField.setText(note);

        Double amount = ReceiptParser.findAmount(text);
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

    /** Hiển thị cảnh báo ngân sách nếu giao dịch vừa lưu làm chạm ngưỡng hoặc vượt. */
    /**
     * Tải cảnh báo ngân sách; chỉ hiện dấu chấm than khi có ngân sách đã vượt hạn mức (EXCEEDED).
     */
    private void loadBudgetWarning() {
        apiService.getBudgetAlerts(bearerToken).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                List<Map<String, Object>> items = new ArrayList<>();
                UiUtils.collectList(response.body(), "alerts", items);
                exceededBudgets.clear();
                for (Map<String, Object> alert : items) {
                    if ("EXCEEDED".equalsIgnoreCase(String.valueOf(alert.get("level")))) {
                        exceededBudgets.add(alert);
                    }
                }
                btnBudgetWarning.setVisibility(exceededBudgets.isEmpty() ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                // Mất mạng thì giữ nguyên trạng thái cũ, không báo lỗi làm phiền người dùng.
            }
        });
    }

    /** Danh sách đúng những ngân sách đã vượt hạn mức, kèm số tiền vượt và % đã dùng. */
    private void showExceededBudgets() {
        if (exceededBudgets.isEmpty()) {
            toast("Không có ngân sách nào vượt hạn mức");
            return;
        }
        StringBuilder text = new StringBuilder();
        for (Map<String, Object> alert : exceededBudgets) {
            text.append("- ").append(alert.get("message"))
                    .append(" · đã dùng ").append(alert.get("percent_used")).append("%\n");
        }
        ModernBottomSheetHelper.showBottomSheet(this, ModernBottomSheetHelper.sheetMessage(this,
                "Vượt ngân sách (" + exceededBudgets.size() + ")", text.toString().trim()));
    }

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

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetMessage(this, "Cảnh báo ngân sách", text.toString()));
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
        UiUtils.styleDialogEditText(this, etAmount);
        container.addView(etAmount);

        final EditText etNote = new EditText(this);
        etNote.setHint("Ghi chú");
        etNote.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etNote.setText(currentNote);
        UiUtils.styleDialogEditText(this, etNote);
        container.addView(etNote);

        final EditText etDate = new EditText(this);
        etDate.setHint("Ngày giao dịch (yyyy-MM-dd)");
        etDate.setText(currentDate);
        UiUtils.attachDatePicker(this, etDate);
        UiUtils.styleDialogEditText(this, etDate);
        container.addView(etDate);

        ModernBottomSheetHelper.showBottomSheet(this,
                ModernBottomSheetHelper.sheetForm(this, "Sửa giao dịch", container, "Cập nhật", (sheet, btnSave) -> {
                    int idx = spCategory.getSelectedItemPosition();
                    if (idx < 0 || idx >= categoryIds.size()) {
                        Toast.makeText(this, "Chưa chọn được danh mục", Toast.LENGTH_SHORT).show();
                        return false;
                    }
                    double amount = parseAmount(etAmount.getText().toString().trim());
                    if (amount <= 0) {
                        Toast.makeText(this, "Số tiền phải lớn hơn 0", Toast.LENGTH_SHORT).show();
                        return false;
                    }
                    String dateStr = etDate.getText().toString().trim();
                    if (parseDate(dateStr) == null) {
                        Toast.makeText(this, "Ngày giao dịch không hợp lệ (yyyy-MM-dd)", Toast.LENGTH_SHORT).show();
                        return false;
                    }

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("category_id", categoryIds.get(idx));
                    payload.put("amount", amount);
                    payload.put("type", categoryTypes.get(idx));
                    payload.put("note", etNote.getText().toString().trim());
                    payload.put("transaction_date", dateStr);

                    btnSave.setEnabled(false);
                    updateTransactionById(txId, payload, btnSave, sheet);
                    return false;
                }));
    }

    private void updateTransactionById(int txId, Map<String, Object> payload, View btnSave, BottomSheetDialog sheet) {
        apiService.updateTransaction(bearerToken, txId, payload).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (handleUnauthorized(response)) return;
                if (response.isSuccessful()) {
                    Toast.makeText(MainActivity.this, "Đã cập nhật giao dịch", Toast.LENGTH_SHORT).show();
                    sheet.dismiss();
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
