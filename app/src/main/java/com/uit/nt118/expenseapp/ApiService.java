package com.uit.nt118.expenseapp;

import java.util.List;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;
import retrofit2.http.QueryMap;

/** Toàn bộ endpoint của backend "Sổ Thu Chi NT118" mà app Android dùng. */
public interface ApiService {

    /** Gọi /health để đánh thức service trên Render (gói Free ngủ sau ~15 phút không có request). */
    @GET("health")
    Call<Map<String, Object>> health();

    // ---------- Xác thực và tài khoản ----------
    @POST("api/auth/login")
    Call<Map<String, Object>> login(@Body Map<String, Object> body);

    @POST("api/auth/register")
    Call<Map<String, Object>> register(@Body Map<String, Object> body);

    @POST("api/auth/verify-register")
    Call<Map<String, Object>> verifyRegister(@Body Map<String, Object> body);

    @POST("api/auth/refresh")
    Call<Map<String, Object>> refreshToken(@Body Map<String, Object> body);

    @POST("api/auth/logout")
    Call<Map<String, Object>> logout(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @POST("api/auth/forgot-password")
    Call<Map<String, Object>> forgotPassword(@Body Map<String, Object> body);

    @POST("api/auth/reset-password")
    Call<Map<String, Object>> resetPassword(@Body Map<String, Object> body);

    @POST("api/auth/change-password")
    Call<Map<String, Object>> changePassword(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @GET("api/auth/me")
    Call<Map<String, Object>> getProfile(@Header("Authorization") String bearerToken);

    @PUT("api/auth/profile")
    Call<Map<String, Object>> updateProfile(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @GET("api/auth/sessions")
    Call<Map<String, Object>> getSessions(@Header("Authorization") String bearerToken);

    // ---------- Danh mục ----------
    @GET("api/categories")
    Call<List<Map<String, Object>>> getCategories(@Header("Authorization") String bearerToken);

    @POST("api/categories")
    Call<Map<String, Object>> createCategory(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    // ---------- Giao dịch (lọc - tìm kiếm - phân trang phía server) ----------
    @GET("api/transactions")
    Call<Map<String, Object>> getTransactions(
            @Header("Authorization") String bearerToken,
            @QueryMap Map<String, String> filters
    );

    @GET("api/transactions/{id}")
    Call<Map<String, Object>> getTransaction(@Header("Authorization") String bearerToken, @Path("id") int transactionId);

    @POST("api/transactions")
    Call<Map<String, Object>> createTransaction(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @PUT("api/transactions/{id}")
    Call<Map<String, Object>> updateTransaction(
            @Header("Authorization") String bearerToken,
            @Path("id") int transactionId,
            @Body Map<String, Object> body
    );

    @DELETE("api/transactions/{id}")
    Call<Map<String, Object>> deleteTransaction(@Header("Authorization") String bearerToken, @Path("id") int transactionId);

    // ---------- Ví và tài khoản ----------
    @GET("api/wallets")
    Call<Map<String, Object>> getWallets(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @POST("api/wallets")
    Call<Map<String, Object>> createWallet(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @PUT("api/wallets/{id}")
    Call<Map<String, Object>> updateWallet(
            @Header("Authorization") String bearerToken,
            @Path("id") int walletId,
            @Body Map<String, Object> body
    );

    @DELETE("api/wallets/{id}")
    Call<Map<String, Object>> archiveWallet(@Header("Authorization") String bearerToken, @Path("id") int walletId);

    @DELETE("api/wallets/{id}/history")
    Call<Map<String, Object>> deleteWalletAndHistory(@Header("Authorization") String bearerToken, @Path("id") int walletId);

    @POST("api/wallets/transfer")
    Call<Map<String, Object>> transferBetweenWallets(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @GET("api/wallets/transfers")
    Call<Map<String, Object>> getTransfers(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/wallets/{id}/ledger")
    Call<Map<String, Object>> getWalletLedger(@Header("Authorization") String bearerToken, @Path("id") int walletId);

    @GET("api/wallets/{id}/activity")
    Call<Map<String, Object>> getWalletActivity(@Header("Authorization") String bearerToken, @Path("id") int walletId);

    @GET("api/wallets/{id}/approvals")
    Call<Map<String, Object>> getWalletApprovals(@Header("Authorization") String bearerToken, @Path("id") int walletId);

    /** Khoản chi đã bị chủ ví từ chối: thành viên đọc được yêu cầu của chính mình. */
    @GET("api/wallets/{id}/approvals/rejected")
    Call<Map<String, Object>> getRejectedApprovals(@Header("Authorization") String bearerToken, @Path("id") int walletId);

    @PUT("api/wallets/{id}/approval-threshold")
    Call<Map<String, Object>> setWalletApprovalThreshold(
            @Header("Authorization") String bearerToken,
            @Path("id") int walletId,
            @Body Map<String, Object> body
    );

    @POST("api/wallets/approvals/{approvalId}/review")
    Call<Map<String, Object>> reviewExpenseApproval(
            @Header("Authorization") String bearerToken,
            @Path("approvalId") int approvalId,
            @Body Map<String, Object> body
    );

    @POST("api/wallets/{id}/reconcile")
    Call<Map<String, Object>> reconcileWallet(
            @Header("Authorization") String bearerToken,
            @Path("id") int walletId,
            @Body Map<String, Object> body
    );

    @GET("api/wallets/{id}/members")
    Call<Map<String, Object>> getWalletMembers(@Header("Authorization") String bearerToken, @Path("id") int walletId);

    @POST("api/wallets/{id}/members")
    Call<Map<String, Object>> addWalletMember(
            @Header("Authorization") String bearerToken,
            @Path("id") int walletId,
            @Body Map<String, Object> body
    );

    @DELETE("api/wallets/{id}/members/{memberId}")
    Call<Map<String, Object>> removeWalletMember(
            @Header("Authorization") String bearerToken,
            @Path("id") int walletId,
            @Path("memberId") int memberId
    );

    // ---------- Ngân sách ----------
    @GET("api/budgets")
    Call<Map<String, Object>> getBudgets(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/budgets/alerts")
    Call<Map<String, Object>> getBudgetAlerts(@Header("Authorization") String bearerToken);

    @GET("api/budgets/envelopes")
    Call<Map<String, Object>> getBudgetEnvelopes(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @POST("api/budgets")
    Call<Map<String, Object>> createBudget(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @PUT("api/budgets/{id}")
    Call<Map<String, Object>> updateBudget(
            @Header("Authorization") String bearerToken,
            @Path("id") int budgetId,
            @Body Map<String, Object> body
    );

    @DELETE("api/budgets/{id}")
    Call<Map<String, Object>> deleteBudget(@Header("Authorization") String bearerToken, @Path("id") int budgetId);

    // ---------- Giao dịch định kỳ ----------
    @GET("api/recurring")
    Call<Map<String, Object>> getRecurring(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @POST("api/recurring")
    Call<Map<String, Object>> createRecurring(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @PUT("api/recurring/{id}")
    Call<Map<String, Object>> updateRecurring(
            @Header("Authorization") String bearerToken,
            @Path("id") int recurringId,
            @Body Map<String, Object> body
    );

    @DELETE("api/recurring/{id}")
    Call<Map<String, Object>> deleteRecurring(@Header("Authorization") String bearerToken, @Path("id") int recurringId);

    @POST("api/recurring/run")
    Call<Map<String, Object>> runRecurring(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @GET("api/recurring/{id}/runs")
    Call<Map<String, Object>> getRecurringRuns(@Header("Authorization") String bearerToken, @Path("id") int recurringId);

    // ---------- Nợ - cho vay ----------
    @GET("api/debts")
    Call<Map<String, Object>> getDebts(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @POST("api/debts")
    Call<Map<String, Object>> createDebt(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @POST("api/debts/split-bill")
    Call<Map<String, Object>> createBillSplit(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @GET("api/debts/{id}")
    Call<Map<String, Object>> getDebt(@Header("Authorization") String bearerToken, @Path("id") int debtId);

    @GET("api/debts/{id}/schedule")
    Call<Map<String, Object>> getDebtSchedule(@Header("Authorization") String bearerToken, @Path("id") int debtId);

    @GET("api/debts/payoff-plan")
    Call<Map<String, Object>> getDebtPayoffPlan(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @POST("api/debts/{id}/payments")
    Call<Map<String, Object>> payDebt(
            @Header("Authorization") String bearerToken,
            @Path("id") int debtId,
            @Body Map<String, Object> body
    );

    @DELETE("api/debts/{id}")
    Call<Map<String, Object>> deleteDebt(@Header("Authorization") String bearerToken, @Path("id") int debtId);

    // ---------- Mục tiêu tiết kiệm ----------
    @GET("api/goals")
    Call<Map<String, Object>> getGoals(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @POST("api/goals")
    Call<Map<String, Object>> createGoal(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @PUT("api/goals/{id}")
    Call<Map<String, Object>> updateGoal(
            @Header("Authorization") String bearerToken,
            @Path("id") int goalId,
            @Body Map<String, Object> body
    );

    @DELETE("api/goals/{id}")
    Call<Map<String, Object>> deleteGoal(@Header("Authorization") String bearerToken, @Path("id") int goalId);

    @POST("api/goals/{id}/contributions")
    Call<Map<String, Object>> contributeGoal(
            @Header("Authorization") String bearerToken,
            @Path("id") int goalId,
            @Body Map<String, Object> body
    );

    // ---------- Thống kê - báo cáo ----------
    @GET("api/stats/overview")
    Call<Map<String, Object>> getStatsOverview(@Header("Authorization") String bearerToken);

    @GET("api/reports/dashboard")
    Call<Map<String, Object>> getDashboard(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/reports/categories")
    Call<Map<String, Object>> getReportCategories(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/reports/monthly")
    Call<Map<String, Object>> getReportMonthly(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/reports/compare")
    Call<Map<String, Object>> getReportCompare(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/reports/top-expenses")
    Call<Map<String, Object>> getReportTopExpenses(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/reports/forecast")
    Call<Map<String, Object>> getReportForecast(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/reports/cashflow")
    Call<Map<String, Object>> getReportCashflow(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    // ---------- Gợi ý tài chính theo luật ----------
    @GET("api/insights")
    Call<Map<String, Object>> getInsights(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    // ---------- Xuất dữ liệu - sao lưu - đồng bộ - tiền tệ ----------
    @GET("api/exports/transactions.csv")
    Call<ResponseBody> exportTransactionsCsv(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/exports/categories.csv")
    Call<ResponseBody> exportCategoriesCsv(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/exports/monthly.pdf")
    Call<ResponseBody> exportMonthlyPdf(@Header("Authorization") String bearerToken, @QueryMap Map<String, String> query);

    @GET("api/backup/export")
    Call<ResponseBody> exportBackup(@Header("Authorization") String bearerToken);

    @POST("api/backup/restore")
    Call<Map<String, Object>> restoreBackup(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @GET("api/sync/pull")
    Call<Map<String, Object>> syncPull(@Header("Authorization") String bearerToken, @Query("since") String since);

    @POST("api/sync/push")
    Call<Map<String, Object>> syncPush(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);

    @GET("api/currencies")
    Call<Map<String, Object>> getCurrencies(@Header("Authorization") String bearerToken);

    @PUT("api/currencies/{code}")
    Call<Map<String, Object>> updateCurrencyRate(
            @Header("Authorization") String bearerToken,
            @Path("code") String code,
            @Body Map<String, Object> body
    );

    // ---------- Phản hồi & báo lỗi ----------
    /** Gửi đánh giá ứng dụng hoặc báo lỗi lên server. */
    @POST("api/feedback")
    Call<Map<String, Object>> sendFeedback(@Header("Authorization") String bearerToken, @Body Map<String, Object> body);
}
