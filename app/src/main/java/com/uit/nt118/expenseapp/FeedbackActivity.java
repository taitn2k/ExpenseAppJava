package com.uit.nt118.expenseapp;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Phản hồi &amp; báo lỗi: người dùng chọn loại (đánh giá kèm số sao, hoặc báo lỗi), viết nội dung
 * rồi gửi lên server; hoặc mở ứng dụng email soạn sẵn thư gửi tới {@link #CONTACT_EMAIL}.
 * Số sao chỉ gửi kèm khi là đánh giá và người dùng đã chấm.
 */
public class FeedbackActivity extends BaseActivity {

    /** Địa chỉ nhận phản hồi qua Gmail — đổi tại đây nếu nhóm dùng hộp thư khác. */
    static final String CONTACT_EMAIL = "taukhua.vn12345@gmail.com";

    private static final String TYPE_RATING = "RATING";
    private static final String TYPE_BUG = "BUG";
    private static final int[] STAR_IDS = {R.id.star1, R.id.star2, R.id.star3, R.id.star4, R.id.star5};

    private String type = TYPE_RATING;
    private int rating = 0;

    private EditText etTitle;
    private EditText etContent;
    private TextView segRating;
    private TextView segBug;
    private TextView tvRatingLabel;
    private LinearLayout llStars;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_feedback);
        if (!requireSession()) return;
        setScreenTitle("Phản hồi & báo lỗi");

        etTitle = findViewById(R.id.etFeedbackTitle);
        etContent = findViewById(R.id.etFeedbackContent);
        segRating = findViewById(R.id.tvSegRating);
        segBug = findViewById(R.id.tvSegBug);
        tvRatingLabel = findViewById(R.id.tvRatingLabel);
        llStars = findViewById(R.id.llStars);

        segRating.setOnClickListener(v -> selectType(TYPE_RATING));
        segBug.setOnClickListener(v -> selectType(TYPE_BUG));
        for (int i = 0; i < STAR_IDS.length; i++) {
            final int value = i + 1;
            findViewById(STAR_IDS[i]).setOnClickListener(v -> setRating(value));
        }

        ((TextView) findViewById(R.id.tvContactNote))
                .setText("Hoặc gửi email trực tiếp tới " + CONTACT_EMAIL);

        addAction("Gửi phản hồi", v -> submit());
        addAction("Liên hệ qua Gmail", v -> contactByEmail());
        selectType(TYPE_RATING);
        setRating(5);
    }

    /** Chọn loại phản hồi: ô đang chọn tô màu nhấn, số sao chỉ hiện khi là đánh giá. */
    private void selectType(String newType) {
        type = newType;
        boolean isRating = TYPE_RATING.equals(newType);

        segRating.setBackgroundResource(isRating ? R.drawable.bg_segment_selected : 0);
        segBug.setBackgroundResource(isRating ? 0 : R.drawable.bg_segment_selected);
        segRating.setTextColor(ContextCompat.getColor(this, isRating ? R.color.text_on_accent : R.color.text_secondary));
        segBug.setTextColor(ContextCompat.getColor(this, isRating ? R.color.text_secondary : R.color.text_on_accent));
        segRating.setTypeface(null, isRating ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        segBug.setTypeface(null, isRating ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);

        int visibility = isRating ? View.VISIBLE : View.GONE;
        tvRatingLabel.setVisibility(visibility);
        llStars.setVisibility(visibility);
        etContent.setHint(isRating
                ? "Bạn hài lòng ở điểm nào, cần cải thiện điều gì?"
                : "Mô tả lỗi: bạn làm gì, thấy gì, mong đợi điều gì?");
    }

    /** Chấm số sao: các sao tới vị trí vừa chạm sáng màu cảnh báo, phần còn lại màu mờ. */
    private void setRating(int value) {
        rating = value;
        int on = ContextCompat.getColor(this, R.color.warning);
        int off = ContextCompat.getColor(this, R.color.text_muted);
        for (int i = 0; i < STAR_IDS.length; i++) {
            ImageView star = findViewById(STAR_IDS[i]);
            star.setImageTintList(android.content.res.ColorStateList.valueOf(i < value ? on : off));
        }
    }

    private void submit() {
        String content = etContent.getText().toString().trim();
        if (content.length() < 3) {
            toast("Vui lòng nhập nội dung phản hồi");
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("type", type);
        body.put("content", content);
        if (TYPE_RATING.equals(type) && rating > 0) body.put("rating", rating);
        String title = etTitle.getText().toString().trim();
        if (!title.isEmpty()) body.put("title", title);
        body.put("app_version", appVersion());
        body.put("device_info", Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE);

        setLoading(true);
        api.sendFeedback(bearerToken, body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (handleUnauthorized(response)) return;
                if (!response.isSuccessful()) {
                    showApiError("Không gửi được phản hồi", response);
                    return;
                }
                toast("Cảm ơn bạn đã gửi phản hồi");
                etTitle.setText("");
                etContent.setText("");
                setSummary("Đã gửi lúc " + UiUtils.dateTime(java.time.Instant.now().toString())
                        + " · " + (TYPE_RATING.equals(type) ? "Đánh giá " + rating + " sao" : "Báo lỗi"));
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Không gửi được phản hồi", t);
            }
        });
    }

    /** Mở ứng dụng email với thư soạn sẵn nội dung đang viết; không có app email thì sao chép địa chỉ. */
    private void contactByEmail() {
        boolean isRating = TYPE_RATING.equals(type);
        Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + CONTACT_EMAIL));
        intent.putExtra(Intent.EXTRA_SUBJECT, "[" + (isRating ? "Đánh giá" : "Báo lỗi") + "] Sổ Thu Chi");
        intent.putExtra(Intent.EXTRA_TEXT, mailBody(isRating));

        try {
            startActivity(Intent.createChooser(intent, "Chọn ứng dụng gửi email"));
        } catch (ActivityNotFoundException e) {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Email liên hệ", CONTACT_EMAIL));
            }
            toast("Không có ứng dụng email · đã sao chép " + CONTACT_EMAIL);
        }
    }

    /** Nội dung thư: những gì người dùng đã viết, kèm số sao và thông tin thiết bị để dễ đối chiếu. */
    private String mailBody(boolean isRating) {
        StringBuilder text = new StringBuilder();
        if (isRating && rating > 0) text.append("Số sao: ").append(rating).append("/5\n");
        String title = etTitle.getText().toString().trim();
        if (!title.isEmpty()) text.append("Tiêu đề: ").append(title).append("\n");
        String content = etContent.getText().toString().trim();
        if (!content.isEmpty()) text.append("\n").append(content).append("\n");
        text.append("\n---\n").append(appVersion()).append("\n")
                .append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE).append("\n");
        return text.toString();
    }

    /** Phiên bản ứng dụng kèm theo phản hồi để biết lỗi thuộc bản nào. */
    private String appVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return "Sổ Thu Chi " + info.versionName + " (" + info.versionCode + ")";
        } catch (Exception e) {
            return "Sổ Thu Chi";
        }
    }
}
