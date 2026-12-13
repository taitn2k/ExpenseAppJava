package com.uit.nt118.expenseapp;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Adapter cho danh sách giao dịch: mỗi dòng là một thẻ có biểu tượng danh mục, mô tả ngắn và số
 * tiền tô màu xanh (thu) / đỏ (chi) để nhìn là hiểu ngay. Dùng cho cả màn hình chính (dòng phụ là
 * tên ví) và trang chi tiết ví (dòng phụ là tên thành viên đã tạo giao dịch).
 */
public class TransactionAdapter extends BaseAdapter {

    private final LayoutInflater inflater;
    private final List<Map<String, Object>> data;
    private final int incomeColor;
    private final int expenseColor;
    private final boolean showMember;

    public TransactionAdapter(Context context, List<Map<String, Object>> data) {
        this(context, data, false);
    }

    /**
     * @param showMember true: dòng phụ hiện tên thành viên đã tạo giao dịch (trang chi tiết ví);
     *                   false: hiện tên ví (màn hình chính).
     */
    public TransactionAdapter(Context context, List<Map<String, Object>> data, boolean showMember) {
        this.inflater = LayoutInflater.from(context);
        this.data = data;
        this.showMember = showMember;
        this.incomeColor = ContextCompat.getColor(context, R.color.income);
        this.expenseColor = ContextCompat.getColor(context, R.color.expense);
    }

    @Override
    public int getCount() {
        return data.size();
    }

    @Override
    public Object getItem(int position) {
        return data.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View row = convertView;
        if (row == null) {
            row = inflater.inflate(R.layout.item_transaction, parent, false);
        }

        Map<String, Object> tx = data.get(position);
        boolean income = "INCOME".equalsIgnoreCase(text(tx.get("type")));
        String category = text(tx.get("category_name"));
        String note = text(tx.get("note"));
        String wallet = text(tx.get("wallet_name"));

        TextView icon = row.findViewById(R.id.tvTxIcon);
        TextView title = row.findViewById(R.id.tvTxTitle);
        TextView subtitle = row.findViewById(R.id.tvTxSubtitle);
        TextView amount = row.findViewById(R.id.tvTxAmount);

        icon.setText(iconFor(category));
        icon.setBackgroundResource(income ? R.drawable.bg_avatar_income : R.drawable.bg_avatar_expense);

        if (!note.isEmpty()) {
            title.setText(note);
        } else {
            title.setText(category.isEmpty() ? "Giao dịch" : category);
        }

        StringBuilder meta = new StringBuilder(category);
        appendPart(meta, showMember ? text(tx.get("created_by_name")) : wallet);
        appendPart(meta, shortDate(text(tx.get("transaction_date"))));
        subtitle.setText(meta);

        amount.setText((income ? "+ " : "- ") + UiUtils.money(tx.get("amount")));
        amount.setTextColor(income ? incomeColor : expenseColor);
        return row;
    }

    /** Ghép các phần mô tả bằng dấu " · ", bỏ qua phần rỗng. */
    private static void appendPart(StringBuilder target, String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        if (target.length() > 0) {
            target.append(" · ");
        }
        target.append(value);
    }

    /** "2026-12-02" thành "02/12/2026" cho dễ đọc. */
    private static String shortDate(String value) {
        if (value.length() >= 10) {
            return value.substring(8, 10) + "/" + value.substring(5, 7) + "/" + value.substring(0, 4);
        }
        return value;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /** Biểu tượng theo danh mục: giúp nhận ra loại chi tiêu ngay khi lướt danh sách. */
    private static String iconFor(String category) {
        String key = category.toLowerCase(new Locale("vi", "VN"));
        if (key.contains("ăn") || key.contains("uống")) return "🍜";
        if (key.contains("di chuyển") || key.contains("xăng") || key.contains("xe")) return "🚌";
        if (key.contains("nhà") || key.contains("điện") || key.contains("nước")) return "🏠";
        if (key.contains("mua") || key.contains("sắm")) return "🛍️";
        if (key.contains("sức khỏe") || key.contains("y tế") || key.contains("thuốc")) return "💊";
        if (key.contains("giải trí") || key.contains("phim") || key.contains("chơi")) return "🎮";
        if (key.contains("giáo dục") || key.contains("học")) return "📚";
        if (key.contains("lương") || key.contains("thu nhập")) return "💰";
        if (key.contains("tiết kiệm") || key.contains("đầu tư")) return "🏦";
        if (key.contains("quà") || key.contains("biếu")) return "🎁";
        return "💳";
    }
}
