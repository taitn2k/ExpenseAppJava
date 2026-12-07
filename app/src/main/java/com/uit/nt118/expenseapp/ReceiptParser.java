package com.uit.nt118.expenseapp;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lấy gợi ý an toàn từ OCR biên lai mà không nhầm mã giao dịch thành số tiền. */
final class ReceiptParser {

    private static final Pattern AMOUNT = Pattern.compile("(?<!\\d)(\\d[\\d., ]{1,})(?:\\s*(đ|₫|vnd))?", Pattern.CASE_INSENSITIVE);
    private static final String[] TOTAL_LABELS = {"tổng số tiền", "thành tiền", "total", "tổng cộng", "thanh toán", "cộng"};

    private ReceiptParser() {
    }

    static Double findAmount(String text) {
        String[] lines = text.split("\\R");

        // Ưu tiên số tiền giao dịch chính, không lấy dòng tổng gồm cả phí chuyển khoản.
        for (int i = 0; i < lines.length; i++) {
            String lower = lines[i].toLowerCase(Locale.ROOT);
            int label = lower.indexOf("số tiền");
            if (label < 0 || lower.contains("tổng") || lower.contains("phí")) continue;
            Double value = amountAfterLabel(lines, i, label + "số tiền".length());
            if (value != null) return value;
        }

        // Một số hóa đơn chỉ in tổng tiền; chỉ xét các dòng có nhãn rõ ràng.
        for (int i = 0; i < lines.length; i++) {
            String lower = lines[i].toLowerCase(Locale.ROOT);
            for (String label : TOTAL_LABELS) {
                int index = lower.indexOf(label);
                if (index < 0) continue;
                Double value = amountAfterLabel(lines, i, index + label.length());
                if (value != null) return value;
            }
        }

        // Nếu OCR làm mất nhãn, chỉ chấp nhận số có đơn vị tiền tệ in kèm.
        for (String line : lines) {
            Matcher matcher = AMOUNT.matcher(line);
            Double lastCurrencyAmount = null;
            while (matcher.find()) {
                if (matcher.group(2) == null) continue;
                lastCurrencyAmount = parseAmount(matcher.group(1));
            }
            if (lastCurrencyAmount != null) return lastCurrencyAmount;
        }
        return null;
    }

    private static Double amountAfterLabel(String[] lines, int labelLine, int valueStart) {
        String sameLine = lines[labelLine].substring(Math.min(valueStart, lines[labelLine].length()));
        Double value = parseLastAmount(sameLine);
        if (value != null) return value;

        for (int i = labelLine + 1; i < Math.min(lines.length, labelLine + 4); i++) {
            String next = lines[i].trim();
            String lower = next.toLowerCase(Locale.ROOT);
            if (lower.contains("mã giao dịch") || lower.contains("tên người") || lower.contains("thời gian")) break;
            value = parseLastAmount(next);
            if (value != null) return value;
        }
        return null;
    }

    private static Double parseLastAmount(String text) {
        Matcher matcher = AMOUNT.matcher(text);
        Double value = null;
        while (matcher.find()) value = parseAmount(matcher.group(1));
        return value;
    }

    private static Double parseAmount(String raw) {
        String digits = raw.replaceAll("[^0-9]", "");
        // Mã giao dịch/tài khoản dài thường có 13–20 chữ số, không phải số tiền.
        if (digits.length() < 3 || digits.length() > 12) return null;
        try {
            double value = Double.parseDouble(digits);
            return value > 0 ? value : null;
        } catch (NumberFormatException error) {
            return null;
        }
    }

    static String findNote(String text) {
        String[] lines = text.split("\\R");
        String note = findLabeledText(lines, "tên người thụ hưởng");
        if (note == null) note = findLabeledText(lines, "nội dung giao dịch");
        return note;
    }

    private static String findLabeledText(String[] lines, String label) {
        for (int i = 0; i < lines.length; i++) {
            String lower = lines[i].toLowerCase(Locale.ROOT);
            int index = lower.indexOf(label);
            if (index < 0) continue;
            String value = lines[i].substring(index + label.length()).replaceFirst("^[\\s:：-]+", "").trim();
            if (isUsefulNote(value)) return value;
            for (int j = i + 1; j < Math.min(lines.length, i + 3); j++) {
                value = lines[j].trim();
                if (isUsefulNote(value)) return value;
            }
        }
        return null;
    }

    private static boolean isUsefulNote(String value) {
        if (value.length() < 3 || value.matches(".*\\d{6,}.*")) return false;
        String lower = value.toLowerCase(Locale.ROOT);
        return !lower.contains("trạng thái") && !lower.contains("thời gian")
                && !lower.contains("mã giao dịch") && !lower.contains("ngân hàng");
    }
}
