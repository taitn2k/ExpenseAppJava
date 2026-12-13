package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import retrofit2.Response;

/**
 * Lớp cha cho các màn hình mới: chuẩn bị phiên đăng nhập, API, bộ nhớ offline,
 * xử lý 401 và gắn nút hành động vào layout danh sách dùng chung.
 */
public abstract class BaseActivity extends AppCompatActivity {

    protected SessionManager session;
    protected ApiService api;
    protected OfflineStore offline;
    protected String bearerToken;
    protected SyncManager syncManager;

    /** setSelectedItemId() cũng kích hoạt listener: trong lúc đồng bộ chỉ báo tab thì không được điều hướng. */
    private boolean syncingBottomNavigation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(this);
        api = ApiClient.getClient().create(ApiService.class);
        offline = new OfflineStore(this);
        syncManager = new SyncManager(this);
        bearerToken = session.bearer();
    }

    /** Mọi màn hình con dùng thanh tiêu đề chung: chừa vùng an toàn và gắn nút quay lại. */
    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        UiUtils.applySystemBarInsets(findViewById(android.R.id.content));
        OfflineBanner.attach(this);
        attachBottomNavigation();
        wireBackButton();
    }

    /** Thanh điều hướng cấp cao dùng chung cho các màn hình nghiệp vụ. */
    private void attachBottomNavigation() {
        // Màn hình trước khi đăng nhập (quên mật khẩu...) không có tab nào để điều hướng.
        if (session == null || !session.hasSession()) return;
        View content = findViewById(android.R.id.content);
        if (!(content instanceof ViewGroup) || ((ViewGroup) content).getChildCount() == 0) return;
        View rootView = ((ViewGroup) content).getChildAt(0);
        if (!(rootView instanceof LinearLayout)) return;
        LinearLayout root = (LinearLayout) rootView;
        if (root.getOrientation() != LinearLayout.VERTICAL || root.findViewById(R.id.bottomNavigation) != null) return;

        View navigation = getLayoutInflater().inflate(R.layout.view_bottom_navigation, root, false);
        root.addView(navigation, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        BottomNavigationView bottom = navigation.findViewById(R.id.bottomNavigation);
        bottom.setOnItemSelectedListener(item -> navigateBottomTab(item.getItemId()));
        // Chạm lại đúng tab đang tô sáng vẫn phải mở màn hình của tab đó: Material chỉ gọi listener
        // "selected" khi tab đổi, nên thiếu listener này thì tab đang sáng sẽ không phản hồi.
        bottom.setOnItemReselectedListener(item -> navigateBottomTab(item.getItemId()));
        syncBottomNavigation(bottom);
    }

    /** Tab cấp cao mà màn hình hiện tại thuộc về: màn hình con giữ tab của nhóm mình. */
    private int bottomNavSelectedItem() {
        if (this instanceof ReportsActivity) return R.id.nav_reports;
        // Trang chi tiết ví là màn hình con của nhóm Ví nên chỉ báo tab vẫn phải sáng ở tab Ví.
        if (this instanceof WalletsActivity || this instanceof WalletDetailActivity) return R.id.nav_wallets;
        return R.id.nav_more;
    }

    /**
     * Đưa chỉ báo tab về đúng tab của màn hình đang xem. Quay lại bằng nút Quay lại không đi qua
     * thanh tab nên chỉ báo có thể còn giữ tab của màn hình trước.
     */
    private void syncBottomNavigation(BottomNavigationView bottom) {
        int selected = bottomNavSelectedItem();
        if (bottom.getSelectedItemId() == selected) return;
        syncingBottomNavigation = true;
        try {
            bottom.setSelectedItemId(selected);
        } finally {
            syncingBottomNavigation = false;
        }
    }

    private boolean navigateBottomTab(int itemId) {
        if (syncingBottomNavigation) return true;
        Class<?> destination;
        if (itemId == R.id.nav_home) destination = MainActivity.class;
        else if (itemId == R.id.nav_reports) destination = ReportsActivity.class;
        else if (itemId == R.id.nav_wallets) destination = WalletsActivity.class;
        else if (itemId == R.id.nav_more) destination = MoreActivity.class;
        else return false;

        if (destination.isInstance(this)) return true;
        Intent intent = new Intent(this, destination);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        return true;
    }

    /**
     * Ba màn hình gốc của thanh điều hướng đáy (Báo cáo, Ví, Thêm tính năng) không có trang
     * trước để quay lại, nên thanh tiêu đề của chúng chỉ hiện tiêu đề; nút quay lại dành cho
     * các màn hình con.
     */
    private boolean isBottomNavRoot() {
        return this instanceof ReportsActivity || this instanceof WalletsActivity || this instanceof MoreActivity;
    }

    /** Nút "Quay lại" ở thanh tiêu đề: đưa người dùng về trang trước. */
    protected void wireBackButton() {
        View back = findViewById(R.id.btnBack);
        if (back == null) return;

        if (isBottomNavRoot()) {
            back.setVisibility(View.GONE);
            // Bỏ nút quay lại thì tiêu đề phải dời vào chỗ trống vừa có, nếu không sẽ dính sát mép.
            android.widget.TextView title = findViewById(R.id.tvScreenTitle);
            if (title != null) {
                ViewGroup.LayoutParams params = title.getLayoutParams();
                if (params instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) params).setMarginStart(
                            (int) (14 * getResources().getDisplayMetrics().density));
                    title.setLayoutParams(params);
                }
            }
            return;
        }

        back.setOnClickListener(v -> finish());
    }

    /** Gắn một nút biểu tượng vào góc phải thanh tiêu đề (trả về null nếu màn hình không có vùng đó). */
    protected android.widget.ImageButton addHeaderAction(int iconRes, String description,
                                                         View.OnClickListener listener) {
        LinearLayout actions = findViewById(R.id.headerActions);
        if (actions == null) return null;

        android.widget.ImageButton button = new android.widget.ImageButton(this);
        button.setImageResource(iconRes);
        button.setContentDescription(description);
        button.setBackgroundResource(R.drawable.bg_input);
        button.setImageTintList(android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.text_primary)));
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        int pad = (int) (8 * getResources().getDisplayMetrics().density);
        button.setPadding(pad, pad, pad, pad);
        int size = (int) (40 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.setMarginStart((int) (6 * getResources().getDisplayMetrics().density));
        button.setLayoutParams(params);
        button.setOnClickListener(listener);
        actions.addView(button);
        return button;
    }

    /** Tiêu đề hiển thị trên thanh tiêu đề chung. */
    protected void setScreenTitle(String title) {
        android.widget.TextView titleView = findViewById(R.id.tvScreenTitle);
        if (titleView != null) {
            titleView.setText(title);
        }
    }

    /** Màn hình cần đăng nhập: gọi trong onCreate, trả về false nếu đã chuyển sang màn hình đăng nhập. */
    protected boolean requireSession() {
        if (session.hasSession()) {
            bearerToken = session.bearer();
            return true;
        }
        offline.clearAll();
        startActivity(new Intent(this, LoginActivity.class));
        finish();
        return false;
    }

    /** Token hết hạn / không hợp lệ: xoá phiên và quay về đăng nhập. */
    protected boolean handleUnauthorized(Response<?> response) {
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

    // ------------------------------------------------- Trạng thái mạng (Wi-Fi/4G)

    private boolean connectivityKnown = false;

    /** Mạng vừa có trở lại: đẩy ngay các thao tác đang chờ đồng bộ thay vì chờ người dùng chạm. */
    private final ConnectivityMonitor.Listener connectivityListener = online -> {
        if (!connectivityKnown) {
            connectivityKnown = true;
            return;
        }
        if (online) {
            onNetworkRestored();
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
        BottomNavigationView bottom = findViewById(R.id.bottomNavigation);
        if (bottom != null) {
            syncBottomNavigation(bottom);
        }
    }

    /** Màn hình con ghi đè khi cần nạp lại dữ liệu sau khi mạng trở lại. */
    protected void onNetworkRestored() {
        syncManager.sync(null);
    }

    protected void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    protected void showApiError(String prefix, Response<?> response) {
        Toast.makeText(this, prefix + ": " + ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
    }

    protected void showNetworkError(String prefix, Throwable t) {
        Toast.makeText(this, prefix + ": " + (t == null ? "lỗi không xác định" : t.getMessage()), Toast.LENGTH_LONG).show();
    }

    /**
     * Gắn thêm một nút hành động vào vùng nút của layout danh sách. Mọi nút dùng chung một khuôn:
     * cao cố định 48dp, chữ 13sp tối đa hai dòng canh giữa, cùng bán kính bo góc, hai nút một hàng
     * cách nhau 8dp. Trước đây chiều cao là wrap_content nên nhãn dài xuống hai dòng làm cả hàng
     * cao lên, khiến lưới nút mỗi màn hình một khác.
     */
    protected Button addAction(String label, View.OnClickListener listener) {
        LinearLayout container = findViewById(R.id.actionContainer);
        // Màn hình chuyển hết hành động lên thanh tiêu đề thì không còn vùng nút ở đáy.
        if (container == null) return null;

        float density = getResources().getDisplayMetrics().density;
        int gap = (int) (8 * density);
        int height = (int) (48 * density);
        int minWidth = (int) (132 * density);

        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setBackgroundResource(R.drawable.bg_btn_outline);
        button.setBackgroundTintList(null);
        button.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        button.setMaxLines(2);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setPadding(gap, 0, gap, 0);
        button.setOnClickListener(listener);
        LinearLayout row = container;
        if (container.getOrientation() == LinearLayout.VERTICAL) {
            if (container.getChildCount() == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                // Hai nút trong một hàng bị căn theo đường chân chữ nên nút có nhãn hai dòng bị
                // đẩy lệch và cắt mất một phần chiều cao: tắt căn chân chữ để mọi nút đủ 48dp.
                row.setBaselineAligned(false);
                container.addView(row);
            } else {
                row = (LinearLayout) container.getChildAt(container.getChildCount() - 1);
                if (row.getChildCount() >= 2) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setBaselineAligned(false);
                    LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    rowParams.topMargin = gap;
                    container.addView(row, rowParams);
                } else if (row.getChildCount() == 1) {
                    // Nút lẻ đứng một mình ở hàng trước: cho giãn hết hàng và cao đúng 48dp để hàng
                    // trên bằng hàng dưới.
                    View previous = row.getChildAt(0);
                    LinearLayout.LayoutParams previousParams = new LinearLayout.LayoutParams(0, height, 1f);
                    previousParams.setMarginEnd(gap);
                    previous.setLayoutParams(previousParams);
                }
            }
            boolean paired = row.getChildCount() > 0;
            button.setMinWidth(paired ? 0 : minWidth);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    paired ? 0 : LinearLayout.LayoutParams.MATCH_PARENT,
                    height,
                    paired ? 1f : 0f);
            if (paired) params.setMarginEnd(gap);
            row.addView(button, params);
        } else {
            button.setMinWidth(minWidth);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    height);
            params.setMarginEnd(gap);
            button.setLayoutParams(params);
            container.addView(button);
        }
        return button;
    }

    protected void setLoading(boolean loading) {
        View progress = findViewById(R.id.progressBar);
        if (progress != null) {
            progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        }
    }

    protected void setSummary(String text) {
        android.widget.TextView summary = findViewById(R.id.tvScreenSummary);
        if (summary != null) {
            summary.setText(text);
        }
    }
}
