package com.uit.nt118.expenseapp;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

/**
 * Hộp thoại dạng bottom sheet dùng chung cho toàn app, thay cho hộp thoại kiểu cũ.
 *
 * Cách dùng: dựng nội dung bằng các hàm {@code sheetMessage / sheetConfirm / sheetForm / rowsView},
 * rồi hiện bằng {@link #showBottomSheet(Activity, View)}. Nút trong sheet tự đóng sheet khi bấm,
 * nên màn hình không phải giữ tham chiếu tới hộp thoại.
 */
public final class ModernBottomSheetHelper {

    /** Tag đánh dấu nút chỉ đóng sheet. */
    private static final String TAG_CANCEL = "sheet_cancel";
    /** Tag đánh dấu nút có hành động riêng (hành động giữ ở tag {@link #ACTION_KEY}). */
    private static final String TAG_ACTION = "sheet_action";
    /**
     * Khoá tag chứa hành động của nút. Phải là id tài nguyên của app: View.setTag(int, Object) ném
     * IllegalArgumentException với mọi khoá không thuộc package tài nguyên của ứng dụng.
     */
    private static final int ACTION_KEY = R.id.sheet_action_tag;

    private ModernBottomSheetHelper() {
    }

    /**
     * Hành động của một nút trong sheet.
     * Trả về true để đóng sheet ngay; false để giữ sheet mở (dữ liệu chưa hợp lệ hoặc đang chờ mạng).
     */
    public interface SheetAction {
        /**
         * @param sheet  sheet đang mở, dùng để đóng sau khi gọi API xong.
         * @param button nút vừa bấm, dùng để tạm khoá trong lúc chờ mạng.
         */
        boolean run(BottomSheetDialog sheet, View button);
    }

    /** Hiện BottomSheetDialog với khung layout đã định sẵn. */
    public static BottomSheetDialog showBottomSheet(Activity activity, View customView) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(customView);
        wireButtons(customView, dialog);
        dialog.show();
        return dialog;
    }

    // ------------------------------------------------------------------ Nội dung sheet

    /** Sheet chỉ để đọc: tiêu đề + nội dung, một nút "Đóng". */
    public static View sheetMessage(Activity activity, String title, String message) {
        return sheetForm(activity, title, messageView(activity, message), null, null, "Đóng");
    }

    /** Sheet xác nhận: nút phụ "Hủy" và nút chính chạy hành động. */
    public static View sheetConfirm(Activity activity, String title, String message,
                                    String confirmText, SheetAction onConfirm) {
        return sheetForm(activity, title, messageView(activity, message),
                new String[]{confirmText}, new SheetAction[]{onConfirm}, "Hủy");
    }

    /** Sheet biểu mẫu chỉ để đọc (ví dụ bảng sổ cái dựng sẵn), một nút "Đóng". */
    public static View sheetForm(Activity activity, String title, View body) {
        return sheetForm(activity, title, body, null, null, "Đóng");
    }

    /** Sheet biểu mẫu: nút phụ "Hủy" và nút chính chạy hành động. */
    public static View sheetForm(Activity activity, String title, View body,
                                 String confirmText, SheetAction onConfirm) {
        return sheetForm(activity, title, body, new String[]{confirmText}, new SheetAction[]{onConfirm}, "Hủy");
    }

    /**
     * Khung sheet chung: tiêu đề + nội dung + hàng nút.
     *
     * @param actionLabels nhãn các nút hành động, nút cuối cùng là nút chính; null = chỉ có nút phụ.
     * @param actions      hành động tương ứng từng nhãn; phần tử null nghĩa là nút chỉ đóng sheet.
     * @param cancelText   nhãn nút phụ; null hoặc rỗng = ẩn nút phụ.
     */
    public static View sheetForm(Activity activity, String title, View body,
                                 String[] actionLabels, SheetAction[] actions, String cancelText) {
        View sheet = LayoutInflater.from(activity).inflate(R.layout.bottom_sheet_dialog_base, null);

        TextView tvTitle = sheet.findViewById(R.id.tvSheetTitle);
        if (title == null || title.isEmpty()) {
            tvTitle.setVisibility(View.GONE);
        } else {
            tvTitle.setText(title);
        }

        LinearLayout content = sheet.findViewById(R.id.llContentContainer);
        if (body != null) {
            // Khung sheet đã có padding 24dp nên nội dung bên trong không cần padding riêng.
            if (body instanceof ViewGroup) {
                body.setPadding(0, 0, 0, 0);
            }
            // Biểu mẫu dài (ScrollView) chỉ chiếm tối đa 55% màn hình rồi cuộn bên trong.
            if (body instanceof ScrollView) {
                body.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, maxContentHeight(activity)));
            }
            content.addView(body);
        }

        LinearLayout row = sheet.findViewById(R.id.llSheetActions);
        MaterialButton cancel = sheet.findViewById(R.id.btnCancel);
        MaterialButton primary = sheet.findViewById(R.id.btnSave);

        if (cancelText == null || cancelText.isEmpty()) {
            cancel.setVisibility(View.GONE);
        } else {
            cancel.setText(cancelText);
            cancel.setTag(TAG_CANCEL);
        }

        if (actionLabels == null || actionLabels.length == 0) {
            primary.setVisibility(View.GONE);
        } else {
            for (int i = 0; i < actionLabels.length - 1; i++) {
                MaterialButton extra = actionButton(activity, actionLabels[i], false);
                attachAction(extra, actions == null || i >= actions.length ? null : actions[i]);
                row.addView(extra, row.indexOfChild(primary));
            }
            primary.setText(actionLabels[actionLabels.length - 1]);
            attachAction(primary, actions == null ? null : actions[actions.length - 1]);
        }

        // Chia đều bề rộng cho mọi nút đang hiện. Trước đây hàng nút dùng weightSum cố định trong
        // XML nên khi sheet có thêm nút ("Xóa lọc" đứng cạnh "Áp dụng") tổng weight vượt weightSum
        // và nút cuối bị đẩy ra ngoài mép phải — đó là lỗi giao diện ở sheet lọc giao dịch.
        equalizeActionWidths(activity, row);
        return sheet;
    }

    /** Chia đều bề rộng cho các nút đang hiện trong hàng hành động, mỗi bên cách nhau 4dp. */
    private static void equalizeActionWidths(Activity activity, LinearLayout row) {
        int gap = dp(activity, 4);
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child.getVisibility() == View.GONE) {
                continue;
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            params.setMargins(gap, 0, gap, 0);
            child.setLayoutParams(params);
        }
    }

    /** Nội dung sheet gồm một đoạn mô tả và một view (có thể null) đặt bên dưới. */
    public static View sheetBody(Activity activity, String message, View view) {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        if (message != null && !message.isEmpty()) {
            body.addView(messageView(activity, message));
        }
        if (view != null) {
            body.addView(view);
        }
        return body;
    }

    /** Danh sách dòng bấm được, cuộn được khi dài; hành động null = dòng chỉ để đọc. */
    public static View rowsView(Activity activity, String[] labels, SheetAction[] actions) {
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            TextView row = new TextView(activity);
            row.setText(labels[i]);
            row.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
            row.setTextSize(14);
            row.setBackgroundResource(R.drawable.bg_btn_outline);
            row.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, dp(activity, 4), 0, dp(activity, 4));
            row.setLayoutParams(params);
            if (actions != null && i < actions.length && actions[i] != null) {
                attachAction(row, actions[i]);
                row.setClickable(true);
                row.setFocusable(true);
            }
            rows.addView(row);
        }

        ScrollView scroll = new ScrollView(activity);
        int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.55f);
        int contentHeight = labels.length * dp(activity, 60);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.min(contentHeight, maxHeight)));
        scroll.addView(rows);
        return scroll;
    }

    /** Sheet chọn một dòng trong danh sách; nút phụ "Hủy". */
    public static View sheetRows(Activity activity, String title, String message,
                                 String[] labels, SheetAction[] actions) {
        return sheetRows(activity, title, message, labels, actions, "Hủy");
    }

    /** Sheet chọn một dòng trong danh sách với nhãn nút phụ tuỳ chọn (null = ẩn nút phụ). */
    public static View sheetRows(Activity activity, String title, String message,
                                 String[] labels, SheetAction[] actions, String cancelText) {
        return sheetForm(activity, title, sheetBody(activity, message, rowsView(activity, labels, actions)),
                null, null, cancelText);
    }

    // ------------------------------------------------------------------ Dựng view con

    private static View messageView(Activity activity, String message) {
        String value = message == null ? "" : message;
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        text.setTextSize(14);
        text.setLineSpacing(dp(activity, 6), 1.15f);

        int lines = value.split("\n", -1).length;
        if (lines <= 14) {
            return text;
        }
        ScrollView scroll = new ScrollView(activity);
        int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.55f);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.min(lines * dp(activity, 22), maxHeight)));
        scroll.addView(text);
        return scroll;
    }

    private static MaterialButton actionButton(Activity activity, String label, boolean primary) {
        MaterialButton button = new MaterialButton(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setCornerRadius(dp(activity, 12));
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12));
        if (primary) {
            button.setBackgroundTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(activity, R.color.accent_primary)));
            button.setTextColor(ContextCompat.getColor(activity, R.color.text_on_accent));
        } else {
            button.setBackgroundTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(activity, R.color.bg_input)));
            button.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(activity, 4), 0, dp(activity, 4), 0);
        button.setLayoutParams(params);
        return button;
    }

    private static int maxContentHeight(Activity activity) {
        return (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.55f);
    }

    private static int dp(Activity activity, int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------ Nối hành động cho nút

    private static void attachAction(View view, SheetAction action) {
        if (action == null) {
            return;
        }
        view.setTag(TAG_ACTION);
        view.setTag(ACTION_KEY, action);
    }

    /** Nút gắn TAG_CANCEL đóng sheet; nút gắn hành động chạy hành động rồi tự đóng nếu hành động trả về true. */
    private static void wireButtons(View root, BottomSheetDialog dialog) {
        List<View> views = new ArrayList<>();
        collect(root, views);
        for (View view : views) {
            Object tag = view.getTag();
            if (TAG_CANCEL.equals(tag)) {
                view.setOnClickListener(clicked -> dialog.dismiss());
            } else if (TAG_ACTION.equals(tag)) {
                Object action = view.getTag(ACTION_KEY);
                if (action instanceof SheetAction) {
                    view.setOnClickListener(clicked -> {
                        if (((SheetAction) action).run(dialog, clicked)) {
                            dialog.dismiss();
                        }
                    });
                }
            }
        }
    }

    private static void collect(View view, List<View> out) {
        out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collect(group.getChildAt(i), out);
            }
        }
    }
}
