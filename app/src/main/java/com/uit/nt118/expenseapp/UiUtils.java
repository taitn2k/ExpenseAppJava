package com.uit.nt118.expenseapp;

import android.app.DatePickerDialog;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import android.app.DatePickerDialog;

/** Hàm dùng chung cho các màn hình: đọc số, định dạng tiền, chọn ngày, kiểm tra mạng. */
public final class UiUtils {

    private UiUtils() {
    }

    public static double parseAmount(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) return ((Number) value).doubleValue();
        try {
            return Double.parseDouble(value.toString().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static int parseInt(Object value, int defaultVal) {
        if (value == null) return defaultVal;
        if (value instanceof Number) return ((Number) value).intValue();
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    public static String formatMoney(Object value, String currency) {
        NumberFormat format = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));
        String text = format.format(parseAmount(value));
        if (currency != null && !"VND".equals(currency)) {
            text = text + " (" + currency + ")";
        }
        return text;
    }

    public static String money(Object value) {
        return NumberFormat.getCurrencyInstance(new Locale("vi", "VN")).format(parseAmount(value));
    }

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
    }

    public static String month() {
        return today().substring(0, 7);
    }

    /**
     * Mốc thời gian máy chủ ("2026-12-12T11:56:18.800Z") thành "11:56:18 12/12/2026": đúng thứ tự
     * giờ phút giây rồi ngày tháng năm, bỏ phần đuôi mili-giây và ký tự "Z" vốn chỉ làm chuỗi dài
     * khó đọc. Giữ nguyên số giờ máy chủ gửi vì app không quy đổi múi giờ ở chỗ nào khác.
     * Chuỗi không nhận ra dạng này thì trả về nguyên bản để không mất thông tin.
     */
    public static String dateTime(Object value) {
        String raw = value == null ? "" : String.valueOf(value).trim();
        if (raw.isEmpty()) return "";
        String text = raw.replace('T', ' ').trim();
        if (text.length() >= 19 && text.charAt(4) == '-' && text.charAt(7) == '-'
                && text.charAt(10) == ' ' && text.charAt(13) == ':' && text.charAt(16) == ':') {
            String date = text.substring(0, 10);
            String time = text.substring(11, 19);
            return time + " " + date.substring(8, 10) + "/" + date.substring(5, 7) + "/" + date.substring(0, 4);
        }
        return raw;
    }

    /** Ô nhập ngày: bấm vào mở DatePicker và ghi lại theo dạng yyyy-MM-dd. */
    public static void attachDatePicker(final Context context, final EditText target) {
        target.setFocusable(false);
        target.setClickable(true);
        target.setOnClickListener(v -> {
            Calendar calendar = Calendar.getInstance();
            Date parsed = parseDate(target.getText().toString());
            if (parsed != null) calendar.setTime(parsed);
            new DatePickerDialog(context, (view, year, month, dayOfMonth) -> {
                Calendar picked = Calendar.getInstance();
                picked.set(year, month, dayOfMonth);
                target.setText(new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(picked.getTime()));
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
        });
    }

    public static Date parseDate(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        format.setLenient(false);
        try {
            return format.parse(value.trim());
        } catch (ParseException e) {
            return null;
        }
    }

    /** Danh sách Map từ body JSON dạng {"key": [ {...}, ... ]}. */
    @SuppressWarnings("unchecked")
    public static void collectList(Map<String, Object> body, String key, List<Map<String, Object>> target) {
        target.clear();
        if (body == null) return;
        Object listObj = body.get(key);
        if (listObj instanceof List) {
            for (Object item : (List<?>) listObj) {
                if (item instanceof Map) {
                    target.add((Map<String, Object>) item);
                }
            }
        }
    }

    /** Ép một giá trị JSON thành Map; trả Map rỗng nếu không phải Map. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new HashMap<>();
    }

    public static boolean isOnline(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(manager.getActiveNetwork());
            return capabilities != null
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        }
        //noinspection deprecation
        return manager.getActiveNetworkInfo() != null && manager.getActiveNetworkInfo().isConnected();
    }

    public static LinearLayout dialogContainer(Context context) {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (20 * context.getResources().getDisplayMetrics().density);
        container.setPadding(p, p / 2, p, p / 2);
        return container;
    }

    /**
     * Áp kiểu ô nhập dùng chung cho EditText dựng bằng code: đúng nền, màu chữ và lề mà style
     * {@code Widget.ExpenseAppJava.EditText} trong XML dùng, nên hộp thoại và màn hình không lệch kiểu.
     */
    public static void styleDialogEditText(Context context, EditText editText) {
        editText.setBackgroundResource(R.drawable.bg_input_light);
        editText.setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_on_light));
        editText.setHintTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_muted));
        editText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                context.getResources().getDimension(R.dimen.input_text_size));
        editText.setMinHeight(context.getResources().getDimensionPixelSize(R.dimen.input_min_height));
        int padH = context.getResources().getDimensionPixelSize(R.dimen.input_padding_horizontal);
        int padV = context.getResources().getDimensionPixelSize(R.dimen.input_padding_vertical);
        editText.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        int marginV = (int) (8 * context.getResources().getDisplayMetrics().density);
        params.setMargins(0, marginV, 0, marginV);
        editText.setLayoutParams(params);
    }

    /** Nhãn tiếng Việt cho loại ví, dùng chung cho danh sách ví và trang chi tiết ví. */
    public static String walletTypeLabel(String type) {
        switch (type == null ? "" : type.toUpperCase()) {
            case "CASH": return "Tiền mặt";
            case "BANK": return "Ngân hàng";
            case "EWALLET": return "Ví điện tử";
            case "CREDIT": return "Thẻ tín dụng";
            case "SAVINGS": return "Tiết kiệm";
            default: return "Khác";
        }
    }

    public static void styleDialogSpinner(Context context, android.widget.Spinner spinner) {
        spinner.setBackgroundResource(R.drawable.bg_input_light);
        spinner.setPopupBackgroundDrawable(
                androidx.core.content.ContextCompat.getDrawable(context, R.drawable.bg_input_light));
        int padH = (int) (16 * context.getResources().getDisplayMetrics().density);
        int padV = (int) (12 * context.getResources().getDisplayMetrics().density);
        spinner.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        int marginV = (int) (8 * context.getResources().getDisplayMetrics().density);
        params.setMargins(0, marginV, 0, marginV);
        spinner.setLayoutParams(params);
    }

    /**
     * Như {@link #styleDialogEditText} nhưng thấp hơn: dùng cho biểu mẫu nhiều dòng trong bottom
     * sheet (ví dụ "Thêm khoản nợ / cho vay" có bảy dòng) để cả biểu mẫu lẫn hàng nút lọt trong
     * màn hình.
     */
    public static void styleCompactDialogEditText(Context context, EditText editText) {
        styleDialogEditText(context, editText);
        int padH = context.getResources().getDimensionPixelSize(R.dimen.input_padding_horizontal);
        int padV = context.getResources().getDimensionPixelSize(R.dimen.input_padding_vertical_compact);
        editText.setMinHeight(context.getResources().getDimensionPixelSize(R.dimen.input_min_height_compact));
        editText.setPadding(padH, padV, padH, padV);
        editText.setLayoutParams(compactInputParams(context));
    }

    /** Như {@link #styleDialogSpinner} nhưng thấp hơn, cùng lý do như trên. */
    public static void styleCompactDialogSpinner(Context context, android.widget.Spinner spinner) {
        styleDialogSpinner(context, spinner);
        // Ô chọn tự cao theo mục bên trong (48dp) nên phải chốt chiều cao cho bằng các ô nhập cùng
        // biểu mẫu. Mục bên trong đã tự canh giữa chữ, nên không đệm dọc thêm — đệm vào là chữ bị cắt.
        int padH = context.getResources().getDimensionPixelSize(R.dimen.input_padding_horizontal);
        spinner.setPadding(padH, 0, padH, 0);
        LinearLayout.LayoutParams params = compactInputParams(context);
        params.height = context.getResources().getDimensionPixelSize(R.dimen.input_min_height_compact);
        spinner.setLayoutParams(params);
    }

    /** Lề dọc sát nhau cho các dòng của biểu mẫu nhiều dòng trong bottom sheet. */
    private static LinearLayout.LayoutParams compactInputParams(Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        int marginV = context.getResources().getDimensionPixelSize(R.dimen.input_margin_vertical_compact);
        params.setMargins(0, marginV, 0, marginV);
        return params;
    }

    /**
     * App chạy tràn viền (edge-to-edge từ Android 15) nên nội dung bị vẽ dưới thanh trạng thái
     * và thanh điều hướng. Hàm này đẩy nội dung vào vùng an toàn: trên là thanh trạng thái,
     * dưới là thanh điều hướng, nhờ vậy không còn chồng lên tiêu đề hay bị che mất nút.
     */
    public static void applySystemBarInsets(final View root) {
        applySystemBarInsets(root, false);
    }

    /** @param withIme true: chừa thêm chỗ cho bàn phím ảo (màn hình có ô nhập). */
    public static void applySystemBarInsets(final View root, final boolean withIme) {
        if (root == null) return;

        final int paddingLeft = root.getPaddingLeft();
        final int paddingTop = root.getPaddingTop();
        final int paddingRight = root.getPaddingRight();
        final int paddingBottom = root.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            int bottom = bars.bottom;
            if (withIme) {
                bottom = Math.max(bottom, windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom);
            }
            view.setPadding(paddingLeft + bars.left, paddingTop + bars.top,
                    paddingRight + bars.right, paddingBottom + bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(root);
    }
}
