package com.uit.nt118.expenseapp;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Trang đăng ký tách khỏi trang đăng nhập: nhập họ tên, email, mật khẩu để nhận OTP rồi nhập mã
 * xác nhận. Máy chủ chỉ nhận đăng ký khi họ tên và email chưa từng được dùng.
 */
public class RegisterActivity extends BaseActivity {

    private EditText etFullName, etEmail, etPassword, etOtp;
    private Button btnSendOtp, btnVerifyOtp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        setScreenTitle("Đăng ký");

        etFullName = findViewById(R.id.etFullName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etOtp = findViewById(R.id.etOtp);
        btnSendOtp = findViewById(R.id.btnSendOtp);
        btnVerifyOtp = findViewById(R.id.btnVerifyOtp);

        btnSendOtp.setOnClickListener(v -> sendOtp());
        btnVerifyOtp.setOnClickListener(v -> verifyOtp());
    }

    /** Gửi yêu cầu đăng ký; máy chủ từ chối nếu họ tên hoặc email đã được dùng. */
    private void sendOtp() {
        String fullName = etFullName.getText().toString().trim();
        String email = etEmail.getText().toString().trim().toLowerCase();
        String password = etPassword.getText().toString();

        if (fullName.isEmpty() || email.isEmpty() || password.isEmpty()) {
            toast("Vui lòng nhập đủ họ tên, email và mật khẩu");
            return;
        }
        if (password.length() < 4) {
            toast("Mật khẩu phải có ít nhất 4 ký tự");
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("full_name", fullName);
        body.put("email", email);
        body.put("password", password);

        btnSendOtp.setEnabled(false);
        api.register(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                btnSendOtp.setEnabled(true);
                if (response.isSuccessful()) {
                    toast(response.body() != null && response.body().get("message") != null
                            ? String.valueOf(response.body().get("message"))
                            : "Đã gửi mã OTP về email");
                    etOtp.requestFocus();
                } else {
                    showApiError("Không đăng ký được", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                btnSendOtp.setEnabled(true);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }

    /** Xác nhận OTP; xong thì quay về trang đăng nhập để đăng nhập bằng tài khoản vừa tạo. */
    private void verifyOtp() {
        String email = etEmail.getText().toString().trim().toLowerCase();
        String code = etOtp.getText().toString().trim();

        if (email.isEmpty() || code.isEmpty()) {
            toast("Vui lòng nhập email và mã OTP");
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("code", code);

        btnVerifyOtp.setEnabled(false);
        api.verifyRegister(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                btnVerifyOtp.setEnabled(true);
                if (response.isSuccessful()) {
                    toast("Xác nhận OTP thành công, hãy đăng nhập");
                    finish();
                } else {
                    showApiError("Không xác nhận được", response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                btnVerifyOtp.setEnabled(true);
                showNetworkError("Lỗi kết nối", t);
            }
        });
    }
}
