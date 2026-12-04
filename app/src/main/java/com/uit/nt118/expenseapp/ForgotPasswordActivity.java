package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Quên mật khẩu: gửi OTP qua email rồi đặt lại mật khẩu mới. */
public class ForgotPasswordActivity extends BaseActivity {

    private EditText etEmail, etOtp, etNewPassword;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_forgot_password);
        setScreenTitle("Quên mật khẩu");

        etEmail = findViewById(R.id.etEmail);
        etOtp = findViewById(R.id.etOtp);
        etNewPassword = findViewById(R.id.etNewPassword);

        ((Button) findViewById(R.id.btnSendOtp)).setOnClickListener(v -> sendOtp());
        ((Button) findViewById(R.id.btnResetPassword)).setOnClickListener(v -> resetPassword());
    }

    private void sendOtp() {
        String email = etEmail.getText().toString().trim().toLowerCase();
        if (email.isEmpty() || !email.contains("@")) {
            toast("Nhập email hợp lệ");
            return;
        }

        setLoading(true);
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);

        api.forgotPassword(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (response.isSuccessful() && response.body() != null) {
                    setSummary(String.valueOf(response.body().get("message")));
                    toast("Đã yêu cầu mã OTP");
                } else {
                    showApiError("Không gửi được OTP", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    private void resetPassword() {
        String email = etEmail.getText().toString().trim().toLowerCase();
        String code = etOtp.getText().toString().trim();
        String newPassword = etNewPassword.getText().toString();

        if (email.isEmpty() || code.isEmpty() || newPassword.length() < 4) {
            toast("Nhập email, mã OTP và mật khẩu mới (>= 4 ký tự)");
            return;
        }

        setLoading(true);
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("code", code);
        body.put("new_password", newPassword);

        api.resetPassword(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                setLoading(false);
                if (response.isSuccessful() && response.body() != null) {
                    toast(String.valueOf(response.body().get("message")));
                    startActivity(new Intent(ForgotPasswordActivity.this, LoginActivity.class));
                    finish();
                } else {
                    showApiError("Không đặt lại được mật khẩu", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                setLoading(false);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }
}
