package com.uit.nt118.expenseapp;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Unit test cho phần bóc dữ liệu của SyncManager. Server trả hai dạng khác nhau tuỳ endpoint
 * (syncPush bọc trong "server_state", syncPull trả "changed" trực tiếp); bóc sai thì app vẫn báo
 * "đồng bộ thành công" nhưng bộ nhớ đệm rỗng, nên đây là chỗ cần test.
 */
public class SyncManagerTest {

    @Test
    public void transactionsFromResponse_dangSyncPull_layDuocGiaoDich() {
        // GET /api/sync/pull -> { server_time, changed: { transactions: [...] } }
        Map<String, Object> body = new HashMap<>();
        body.put("server_time", "2026-12-04 10:00:00");
        body.put("changed", changedWith(giaoDich(11)));

        List<Map<String, Object>> transactions = SyncManager.transactionsFromResponse(body);

        assertEquals(1, transactions.size());
        assertEquals(11, transactions.get(0).get("transaction_id"));
    }

    @Test
    public void transactionsFromResponse_dangSyncPush_bocDuocServerState() {
        // POST /api/sync/push -> { applied, server_state: { changed: { transactions: [...] } } }
        Map<String, Object> serverState = new HashMap<>();
        serverState.put("changed", changedWith(giaoDich(22), giaoDich(23)));
        Map<String, Object> body = new HashMap<>();
        body.put("applied", 2);
        body.put("server_state", serverState);

        List<Map<String, Object>> transactions = SyncManager.transactionsFromResponse(body);

        assertEquals(2, transactions.size());
        assertEquals(22, transactions.get(0).get("transaction_id"));
        assertEquals(23, transactions.get(1).get("transaction_id"));
    }

    @Test
    public void transactionsFromResponse_changedLaMang_layNhomDauTien() {
        List<Object> groups = new ArrayList<>();
        groups.add(changedWith(giaoDich(31)));
        Map<String, Object> nhomSau = new HashMap<>();
        nhomSau.put("transactions", listOf(giaoDich(99)));
        groups.add(nhomSau);

        Map<String, Object> body = new HashMap<>();
        body.put("changed", groups);

        List<Map<String, Object>> transactions = SyncManager.transactionsFromResponse(body);

        assertEquals(1, transactions.size());
        assertEquals(31, transactions.get(0).get("transaction_id"));
    }

    @Test
    public void transactionsFromResponse_khongCoDuLieu_traVeDanhSachRong() {
        assertTrue(SyncManager.transactionsFromResponse(null).isEmpty());
        assertTrue(SyncManager.transactionsFromResponse(new HashMap<>()).isEmpty());

        Map<String, Object> khongCoThayDoi = new HashMap<>();
        khongCoThayDoi.put("changed", changedWith());
        assertTrue(SyncManager.transactionsFromResponse(khongCoThayDoi).isEmpty());

        // Chỉ có xoá: server không trả giao dịch nào để lưu đệm
        Map<String, Object> chiCoXoa = new HashMap<>();
        chiCoXoa.put("deleted", new HashMap<>());
        assertTrue(SyncManager.transactionsFromResponse(chiCoXoa).isEmpty());
    }

    // ------------------------------------------------------------------ tiện ích

    private static Map<String, Object> giaoDich(int id) {
        Map<String, Object> transaction = new HashMap<>();
        transaction.put("transaction_id", id);
        return transaction;
    }

    @SafeVarargs
    private static Map<String, Object> changedWith(Map<String, Object>... transactions) {
        Map<String, Object> changed = new HashMap<>();
        changed.put("transactions", listOf(transactions));
        return changed;
    }

    @SafeVarargs
    private static List<Object> listOf(Map<String, Object>... transactions) {
        List<Object> list = new ArrayList<>();
        for (Map<String, Object> transaction : transactions) {
            list.add(transaction);
        }
        return list;
    }
}
