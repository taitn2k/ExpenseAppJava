package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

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
        wireBackButton();
    }

    /** Nút "Quay lại" ở thanh tiêu đề: đưa người dùng về trang trước. */
    protected void wireBackButton() {
        View back = findViewById(R.id.btnBack);
        if (back != null) {
            back.setOnClickListener(v -> finish());
        }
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

    /** Gắn thêm một nút hành động vào vùng nút của layout danh sách. */
    protected Button addAction(String label, View.OnClickListener listener) {
        LinearLayout container = findViewById(R.id.actionContainer);
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setBackgroundResource(R.drawable.bg_btn_outline);
        button.setBackgroundTintList(null);
        button.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.topMargin = (int) (8 * getResources().getDisplayMetrics().density);
        button.setLayoutParams(params);
        button.setOnClickListener(listener);
        container.addView(button);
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
