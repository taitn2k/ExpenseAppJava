package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class DetailReportActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail_report);
        setScreenTitle("Báo cáo chi tiết");

        // Get report data from intent
        String reportText = getIntent().getStringExtra("report_text");
        String reportPeriod = getIntent().getStringExtra("report_period");

        if (reportText == null) {
            Toast.makeText(this, "Không có dữ liệu báo cáo", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Initialize views
        TextView tvPeriod = findViewById(R.id.tvReportPeriod);
        TextView tvReportContent = findViewById(R.id.tvReportContent);

        if (tvPeriod != null && reportPeriod != null) {
            tvPeriod.setText(reportPeriod);
        }

        if (tvReportContent != null) {
            tvReportContent.setText(reportText);
        }
    }
}