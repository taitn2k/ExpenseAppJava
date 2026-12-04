package com.uit.nt118.expenseapp;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/**
 * Dải cảnh báo "mất kết nối" dùng chung cho mọi màn hình.
 *
 * Gắn một lần ngay đầu layout (mọi màn hình đều là LinearLayout dọc) rồi tự ẩn/hiện theo
 * ConnectivityMonitor, nên trạng thái Wi-Fi/4G hiện ra tức thì mà người dùng không phải chạm gì.
 */
public final class OfflineBanner {

    private OfflineBanner() {
    }

    public static void attach(final Activity activity) {
        if (activity == null) {
            return;
        }
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null || content.getChildCount() == 0) {
            return;
        }
        View rootView = content.getChildAt(0);
        if (!(rootView instanceof LinearLayout)) {
            return;
        }
        LinearLayout root = (LinearLayout) rootView;
        if (root.getOrientation() != LinearLayout.VERTICAL || root.findViewById(R.id.tvOfflineBanner) != null) {
            return;
        }

        final View banner = LayoutInflater.from(activity).inflate(R.layout.view_offline_banner, root, false);
        final ConnectivityMonitor monitor = ConnectivityMonitor.of(activity);
        final ConnectivityMonitor.Listener listener = online ->
                banner.setVisibility(online ? View.GONE : View.VISIBLE);
        // Nghe trạng thái mạng trong lúc màn hình còn hiển thị, tự bỏ nghe khi màn hình đóng
        banner.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                monitor.removeListener(listener);
            }
        });
        root.addView(banner, 0);
        monitor.addListener(listener);
    }
}
