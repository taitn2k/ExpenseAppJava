package com.uit.nt118.expenseapp;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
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
        // Sheet mở ở trạng thái mở rộng: trạng thái mặc định có thể đặt sheet ở vị trí thu gọn nên phần
        // cuối nội dung và hàng nút nằm dưới màn hình.
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        // Chỉ sau khi hiện mới biết chỗ thật còn trống, nên chốt chiều cao ở đây.
        customView.post(() -> fitSheetToScreen(activity, dialog, customView));
        return dialog;
    }

    /**
     * Chốt chiều cao sheet theo chỗ thật còn trống.
     *
     * Mọi chỗ đều được đặt chiều cao tường minh: tay cầm, tiêu đề, hàng nút giữ đúng chiều cao tự nhiên
     * và vùng nội dung nhận phần còn lại. Không đặt tường minh thì LinearLayout chia chỗ theo kiểu "ai
     * đo trước thì lấy" — vùng nội dung (wrap_content) nuốt hết phần còn lại và hàng nút bị ép xuống 0,
     * đúng lỗi làm nút "Đóng" biến mất khỏi sheet "Tất toán nợ - tổng hợp".
     */
    private static void fitSheetToScreen(Activity activity, BottomSheetDialog dialog, View sheet) {
        ScrollView scroll = firstScrollView(sheet);
        if (scroll == null) {
            return;
        }
        int available = availableHeight(activity, dialog, sheet);
        if (available <= 0) {
            return;
        }

        ViewGroup root = sheet instanceof ViewGroup ? (ViewGroup) sheet : null;
        View actions = sheet.findViewById(R.id.llSheetActions);
        View container = sheet.findViewById(R.id.llContentContainer);
        if (root == null || actions == null || container == null) {
            return;
        }

        int width = root.getWidth() > 0
                ? root.getWidth()
                : activity.getResources().getDisplayMetrics().widthPixels;
        int exactWidth = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);

        // Phần cố định: tay cầm, tiêu đề, hàng nút và các khoảng đệm của khung sheet / khung nội dung.
        int fixed = slotHeight(root.getChildAt(0), exactWidth)
                + slotHeight(sheet.findViewById(R.id.tvSheetTitle), exactWidth)
                + slotHeight(actions, exactWidth)
                + root.getPaddingTop() + root.getPaddingBottom()
                + container.getPaddingTop() + container.getPaddingBottom();

        // Đo vùng nội dung theo đúng bề rộng đang hiển thị: đo với bề rộng 0 thì TextView không xuống
        // dòng, chiều cao bị hụt và dòng cuối của nội dung bị cắt mất.
        int scrollWidth = scroll.getWidth() > 0
                ? scroll.getWidth()
                : width - container.getPaddingLeft() - container.getPaddingRight();
        scroll.measure(View.MeasureSpec.makeMeasureSpec(scrollWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int natural = scroll.getMeasuredHeight();
        int contentHeight = Math.min(natural, Math.max(available - fixed, dp(activity, 72)));

        setHeight(scroll, contentHeight);
        setHeight(container, contentHeight + container.getPaddingTop() + container.getPaddingBottom());
        setHeight(actions, actions.getMeasuredHeight());
        setHeight(sheet, fixed + contentHeight);

        // Nội dung dài hơn chỗ trống thì tắt kéo sheet: khi bật kéo, BottomSheetBehavior giành mất thao
        // tác vuốt xuống nên nội dung cuộn xuống được mà không cuộn lên được (đúng lỗi đã đo: vuốt lên
        // đổi ảnh, vuốt xuống trả về nguyên trạng). Sheet ngắn không có gì để cuộn nên vẫn giữ kéo xuống
        // để đóng như bình thường.
        dialog.getBehavior().setDraggable(natural <= contentHeight);
    }

    /**
     * Chiều cao tự nhiên của một chỗ trong sheet, kể cả lề trên/dưới; view đang ẩn tính là 0.
     */
    private static int slotHeight(View view, int widthSpec) {
        if (view == null || view.getVisibility() == View.GONE) {
            return 0;
        }
        view.measure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = view.getMeasuredHeight();
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            height += margins.topMargin + margins.bottomMargin;
        }
        return height;
    }

    /** Đặt chiều cao tường minh cho một view, giữ nguyên các thuộc tính khác. */
    private static void setHeight(View view, int height) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.height = height;
        view.setLayoutParams(params);
    }

    /**
     * Chiều cao dùng được cho sheet: nhỏ hơn giữa vùng hiển thị của cửa sổ dialog và khung chứa sheet,
     * trừ 12dp an toàn cho thanh hệ thống.
     */
    private static int availableHeight(Activity activity, BottomSheetDialog dialog, View sheet) {
        View decor = dialog.getWindow() == null
                ? activity.getWindow().getDecorView()
                : dialog.getWindow().getDecorView();
        Rect frame = new Rect();
        decor.getWindowVisibleDisplayFrame(frame);
        int available = frame.height();

        // Khung chứa sheet (CoordinatorLayout của dialog) là chỗ tối đa sheet được phép chiếm.
        ViewParent outer = sheet.getParent() instanceof View
                ? ((View) sheet.getParent()).getParent()
                : null;
        if (outer instanceof View && ((View) outer).getHeight() > 0) {
            available = Math.min(available, ((View) outer).getHeight());
        }
        if (available <= 0) {
            available = activity.getResources().getDisplayMetrics().heightPixels;
        }
        return available - dp(activity, 12);
    }

    /** Vùng cuộn đầu tiên trong cây view (nội dung sheet chỉ có tối đa một vùng như vậy). */
    private static ScrollView firstScrollView(View view) {
        if (view instanceof ScrollView) {
            return (ScrollView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ScrollView found = firstScrollView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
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
            // Chiều cao vùng nội dung do showBottomSheet() giới hạn sau khi sheet hiện, để tay cầm,
            // tiêu đề và hàng nút luôn nằm trong màn hình. Việc giới hạn đó tìm vùng cuộn đầu tiên
            // trong sheet, nên nội dung chưa có vùng cuộn phải được bọc vào đây; không bọc thì sheet
            // cao hơn màn hình và hàng nút bị đẩy ra ngoài (nút "Lưu" mất ở sheet "Thêm khoản nợ /
            // cho vay" có bảy dòng).
            View scrollable = body instanceof ScrollView ? body : scrolling(activity, body);
            content.addView(scrollable, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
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
            body.addView(messageText(activity, message));
        }
        if (view != null) {
            body.addView(view);
        }
        // Cả đoạn mô tả lẫn nội dung kèm theo nằm trong MỘT vùng cuộn. Bọc riêng từng phần thì
        // fitSheetToScreen() chỉ đo được vùng cuộn đầu tiên và vùng sau bị ép xuống 0 (sheet
        // "Ví: ..." chỉ còn tiêu đề, mô tả và nút Đóng, mất hết các dòng chọn).
        return scrolling(activity, body);
    }

    /** Danh sách dòng bấm được, cuộn được khi dài; hành động null = dòng chỉ để đọc. */
    public static View rowsView(Activity activity, String[] labels, SheetAction[] actions) {
        return scrolling(activity, rowsLayout(activity, labels, actions));
    }

    /** Các dòng bấm được, chưa bọc vùng cuộn (để sheetBody gom chung vào một vùng cuộn). */
    private static LinearLayout rowsLayout(Activity activity, String[] labels, SheetAction[] actions) {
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

        return rows;
    }

    /** Sheet chọn một dòng trong danh sách; nút phụ "Hủy". */
    public static View sheetRows(Activity activity, String title, String message,
                                 String[] labels, SheetAction[] actions) {
        return sheetRows(activity, title, message, labels, actions, "Hủy");
    }

    /** Sheet chọn một dòng trong danh sách với nhãn nút phụ tuỳ chọn (null = ẩn nút phụ). */
    public static View sheetRows(Activity activity, String title, String message,
                                 String[] labels, SheetAction[] actions, String cancelText) {
        return sheetForm(activity, title, sheetBody(activity, message, rowsLayout(activity, labels, actions)),
                null, null, cancelText);
    }

    // ------------------------------------------------------------------ Dựng view con

    /**
     * Nội dung dạng đoạn văn, luôn đặt trong ScrollView để đoạn dài cuộn được bên trong sheet.
     * Trước đây đoạn ngắn (tối đa 14 dòng) trả về TextView trần: sheet dài hơn màn hình thì phần cuối
     * bị cắt mất và hàng nút bị đẩy ra ngoài, không còn cách nào cuộn tới (lỗi "cuộn xuống rồi không
     * cuộn lên được" ở sheet "Tất toán nợ - tổng hợp").
     */
    private static View messageView(Activity activity, String message) {
        return scrolling(activity, messageText(activity, message));
    }

    /** Đoạn mô tả trần, không bọc vùng cuộn (dùng khi đã có vùng cuộn bao ngoài). */
    private static TextView messageText(Activity activity, String message) {
        TextView text = new TextView(activity);
        text.setText(message == null ? "" : message);
        text.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        text.setTextSize(14);
        text.setLineSpacing(dp(activity, 6), 1.15f);
        return text;
    }

    /**
     * Bọc nội dung trong ScrollView cao theo nội dung; chiều cao tối đa do showBottomSheet() quyết
     * định sau khi đo được chỗ trống thật của sheet.
     */
    private static ScrollView scrolling(Activity activity, View content) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        // Giữ lề của nội dung: ô nhập trong hộp thoại có lề dọc riêng, bỏ đi thì biểu mẫu dồn cục.
        FrameLayout.LayoutParams inner = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        if (content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams old = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
            inner.setMargins(old.leftMargin, old.topMargin, old.rightMargin, old.bottomMargin);
        }
        scroll.addView(content, inner);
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
