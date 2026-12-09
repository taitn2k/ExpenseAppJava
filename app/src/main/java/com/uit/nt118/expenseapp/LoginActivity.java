package com.uit.nt118.expenseapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class LoginActivity extends AppCompatActivity {

    private EditText etEmail, etPassword, etFullName, etOtp;
    private Button btnLogin, btnRegister, btnVerifyOtp, btnForgotPassword;
    private ApiService apiService;
    private SessionManager session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        UiUtils.applySystemBarInsets(findViewById(android.R.id.content), true);
        OfflineBanner.attach(this);

        session = new SessionManager(this);
        // Giữ đăng nhập sau khi người dùng đóng rồi mở lại ứng dụng.
        if (session.hasSession()) {
            startActivity(new Intent(LoginActivity.this, MainActivity.class));
            finish();
            return;
        }

        etFullName = findViewById(R.id.etFullName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etOtp = findViewById(R.id.etOtp);

        btnLogin = findViewById(R.id.btnLogin);
        btnRegister = findViewById(R.id.btnRegister);
        btnVerifyOtp = findViewById(R.id.btnVerifyOtp);
        btnForgotPassword = findViewById(R.id.btnForgotPassword);

        apiService = ApiClient.getClient().create(ApiService.class);

        btnLogin.setOnClickListener(v -> handleLogin());
        btnRegister.setOnClickListener(v -> handleRegister());
        btnVerifyOtp.setOnClickListener(v -> handleVerifyOtp());
        btnForgotPassword.setOnClickListener(v ->
                startActivity(new Intent(LoginActivity.this, ForgotPasswordActivity.class)));
    }

    private void handleLogin() {
        String email = etEmail.getText().toString().trim().toLowerCase();
        String password = etPassword.getText().toString();

        if (email.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập email và mật khẩu", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("password", password);

        apiService.login(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    Object tokenObj = response.body().get("token");
                    if (tokenObj != null) {
                        String token = tokenObj.toString();
                        Object refreshObj = response.body().get("refresh_token");
                        String refreshToken = refreshObj == null ? null : refreshObj.toString();
                        String fullName = "";
                        String email = "";
                        String currency = "VND";
                        int userId = 0;
                        Object userObj = response.body().get("user");
                        if (userObj instanceof Map) {
                            Map<?, ?> user = (Map<?, ?>) userObj;
                            if (user.get("full_name") != null) {
                                fullName = user.get("full_name").toString();
                            }
                            if (user.get("email") != null) {
                                email = user.get("email").toString();
                            }
                            if (user.get("default_currency") != null) {
                                currency = user.get("default_currency").toString();
                            }
                            if (user.get("user_id") instanceof Number) {
                                userId = ((Number) user.get("user_id")).intValue();
                            }
                        }

                        // Lưu cả refresh token để tầng mạng tự làm mới khi access token hết hạn
                        session.saveSession(token, refreshToken, userId, fullName, email, currency);
                        // Có phiên rồi thì bật kiểm tra chạy nền cho nhắc định kỳ / cảnh báo ngân sách
                        NotificationScheduler.schedule(LoginActivity.this);

                        Toast.makeText(LoginActivity.this, "Đăng nhập thành công", Toast.LENGTH_SHORT).show();
                        startActivity(new Intent(LoginActivity.this, MainActivity.class));
                        finish();
                    } else {
                        Toast.makeText(LoginActivity.this, "Không nhận được token từ máy chủ", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    showErrorResponse(response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                Toast.makeText(LoginActivity.this, "Lỗi kết nối: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void handleRegister() {
        String fullName = etFullName.getText().toString().trim();
        String email = etEmail.getText().toString().trim().toLowerCase();
        String password = etPassword.getText().toString();

        if (fullName.isEmpty() || email.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập đủ họ tên, email và mật khẩu", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("full_name", fullName);
        body.put("email", email);
        body.put("password", password);

        apiService.register(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (response.isSuccessful()) {
                    String msg = "Đã gửi mã OTP về email";
                    if (response.body() != null && response.body().get("message") != null) {
                        msg = response.body().get("message").toString();
                    }
                    Toast.makeText(LoginActivity.this, msg, Toast.LENGTH_LONG).show();
                } else {
                    showErrorResponse(response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                Toast.makeText(LoginActivity.this, "Lỗi kết nối: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void handleVerifyOtp() {
        String email = etEmail.getText().toString().trim().toLowerCase();
        String code = etOtp.getText().toString().trim();

        if (email.isEmpty() || code.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập email và mã OTP", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("code", code);

        apiService.verifyRegister(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(Call<Map<String, Object>> call, Response<Map<String, Object>> response) {
                if (response.isSuccessful()) {
                    String msg = "Xác nhận OTP thành công, hãy đăng nhập";
                    if (response.body() != null && response.body().get("message") != null) {
                        msg = response.body().get("message").toString();
                    }
                    Toast.makeText(LoginActivity.this, msg, Toast.LENGTH_LONG).show();
                } else {
                    showErrorResponse(response);
                }
            }

            @Override
            public void onFailure(Call<Map<String, Object>> call, Throwable t) {
                Toast.makeText(LoginActivity.this, "Lỗi kết nối: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showErrorResponse(Response<Map<String, Object>> response) {
        Toast.makeText(this, ApiClient.errorMessage(response), Toast.LENGTH_LONG).show();
    }
}
