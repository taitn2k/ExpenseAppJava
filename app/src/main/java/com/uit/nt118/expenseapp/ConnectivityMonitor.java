package com.uit.nt118.expenseapp;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Theo dõi Wi-Fi/4G NGAY khi hệ thống đổi trạng thái.
 *
 * Trước đây app chỉ hỏi UiUtils.isOnline() đúng lúc người dùng chạm vào màn hình, nên khi bật
 * hay tắt Wi-Fi/4G thì giao diện vẫn hiển thị trạng thái cũ cho tới lần chạm sau. Lớp này đăng ký
 * NetworkCallback một lần duy nhất ở Application: mọi thay đổi được phát ngay cho các màn hình
 * đang mở, và luôn trả lời tức thời bằng trạng thái mới nhất.
 */
public final class ConnectivityMonitor {

    public interface Listener {
        /** Chạy trên luồng chính mỗi khi trạng thái mạng đổi. */
        void onConnectivityChanged(boolean online);
    }

    private static final String TAG = "ConnectivityMonitor";

    private static ConnectivityMonitor instance;

    private final ConnectivityManager manager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile boolean online;
    private boolean callbackReceived;
    private ConnectivityManager.NetworkCallback callback;

    private ConnectivityMonitor(Context context) {
        Context appContext = context.getApplicationContext();
        manager = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        online = UiUtils.isOnline(appContext);
        register();
    }

    /** Gọi sớm ở Application để không bỏ lỡ thay đổi mạng nào. */
    public static synchronized void init(Context context) {
        if (instance == null) {
            instance = new ConnectivityMonitor(context);
        }
    }

    /** Đối tượng dùng chung; tự khởi tạo nếu Application chưa gọi init(). */
    public static ConnectivityMonitor of(Context context) {
        if (instance == null) {
            init(context);
        }
        return instance;
    }

    /** Trạng thái mạng mới nhất, được cập nhật ngay khi Wi-Fi/4G đổi. */
    public boolean isOnline() {
        return online;
    }

    /** Đăng ký nhận thay đổi; gọi lại ngay bằng trạng thái hiện tại để màn hình hiển thị đúng. */
    public void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.addIfAbsent(listener);
        listener.onConnectivityChanged(online);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void register() {
        if (manager == null) {
            Log.w(TAG, "Không có ConnectivityManager nên không theo dõi được trạng thái mạng");
            return;
        }
        callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                evaluate();
            }

            @Override
            public void onLost(Network network) {
                evaluate();
            }

            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                evaluate();
            }
        };
        try {
            manager.registerDefaultNetworkCallback(callback);
        } catch (RuntimeException e) {
            Log.w(TAG, "Không đăng ký được NetworkCallback: " + e.getMessage());
        }
    }

    /**
     * Đọc lại trạng thái thật từ hệ thống rồi chỉ phát khi có thay đổi.
     * Wi-Fi có thể đã kết nối nhưng chưa ra được internet, nên chỉ khi hệ thống xác nhận
     * (NET_CAPABILITY_VALIDATED) mới coi là đang online.
     */
    private void evaluate() {
        boolean nowOnline = hasInternet(manager.getNetworkCapabilities(manager.getActiveNetwork()));
        synchronized (this) {
            if (callbackReceived && nowOnline == online) {
                return;
            }
            callbackReceived = true;
            online = nowOnline;
        }
        Log.i(TAG, nowOnline ? "Có kết nối mạng trở lại" : "Mất kết nối mạng");
        notifyListeners(nowOnline);
    }

    private void notifyListeners(final boolean nowOnline) {
        main.post(() -> {
            for (Listener listener : listeners) {
                try {
                    listener.onConnectivityChanged(nowOnline);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Listener lỗi: " + e.getMessage());
                }
            }
        });
    }

    private static boolean hasInternet(NetworkCapabilities capabilities) {
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
}
