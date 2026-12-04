package com.uit.nt118.expenseapp;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Unit test cho các hàm thuần Java trong UiUtils: đọc số, đọc ngày, bóc dữ liệu JSON.
 * Đây là chỗ hay sinh lỗi âm thầm (nhập "1.234.567" mà không báo lỗi, ngày 30/02 vẫn nhận).
 */
public class UiUtilsTest {

    // ---------------------------------------------------------------- parseAmount

    @Test
    public void parseAmount_null_traVeKhong() {
        assertEquals(0d, UiUtils.parseAmount(null), 1e-9);
    }

    @Test
    public void parseAmount_chuoiSoVaSo_deuDocDuoc() {
        assertEquals(1234.5, UiUtils.parseAmount("1234.5"), 1e-9);
        assertEquals(15000d, UiUtils.parseAmount(15000), 1e-9);
        assertEquals(-2500d, UiUtils.parseAmount("-2500"), 1e-9);
        assertEquals(42d, UiUtils.parseAmount("  42  "), 1e-9);
    }

    @Test
    public void parseAmount_chuoiKhongPhaiSo_traVeKhong() {
        assertEquals(0d, UiUtils.parseAmount(""), 1e-9);
        assertEquals(0d, UiUtils.parseAmount("mười nghìn"), 1e-9);
        // "1.234.567" / "1,5" là cách viết kiểu Việt Nam, không phải số của Double.parseDouble
        assertEquals(0d, UiUtils.parseAmount("1.234.567"), 1e-9);
        assertEquals(0d, UiUtils.parseAmount("1,5"), 1e-9);
    }

    // ------------------------------------------------------------------ parseInt

    @Test
    public void parseInt_nullHoacSai_dungGiaTriMacDinh() {
        assertEquals(7, UiUtils.parseInt(null, 7));
        assertEquals(7, UiUtils.parseInt("abc", 7));
        assertEquals(7, UiUtils.parseInt("5.9", 7));
        assertEquals(5, UiUtils.parseInt("5", 0));
        assertEquals(3, UiUtils.parseInt(3.9, 0));
    }

    // ----------------------------------------------------------------- parseDate

    @Test
    public void parseDate_ngayHopLe_docDung() {
        Date parsed = UiUtils.parseDate("2026-12-04");
        assertNotNull(parsed);
        assertEquals("2026-12-04", new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed));
    }

    @Test
    public void parseDate_ngayKhongTonTai_traVeNull() {
        assertNull(UiUtils.parseDate("2026-02-30"));
        assertNull(UiUtils.parseDate("2026-13-01"));
    }

    @Test
    public void parseDate_rongHoacSaiDinhDang_traVeNull() {
        assertNull(UiUtils.parseDate(null));
        assertNull(UiUtils.parseDate(""));
        assertNull(UiUtils.parseDate("   "));
        assertNull(UiUtils.parseDate("04/12/2026"));
    }

    // -------------------------------------------------------------- today / month

    @Test
    public void today_va_month_dungDinhDang() {
        assertTrue("today phải là yyyy-MM-dd", UiUtils.today().matches("\\d{4}-\\d{2}-\\d{2}"));
        assertEquals(UiUtils.today().substring(0, 7), UiUtils.month());
    }

    // --------------------------------------------------------------- collectList

    @Test
    public void collectList_chiLayPhanTuDangMap() {
        List<Object> raw = new ArrayList<>();
        Map<String, Object> first = new HashMap<>();
        first.put("transaction_id", 11);
        raw.add(first);
        raw.add("rác");
        raw.add(null);

        Map<String, Object> body = new HashMap<>();
        body.put("transactions", raw);

        List<Map<String, Object>> target = new ArrayList<>();
        UiUtils.collectList(body, "transactions", target);

        assertEquals(1, target.size());
        assertEquals(11, target.get(0).get("transaction_id"));
    }

    @Test
    public void collectList_keyKhongPhaiMang_thiXoaDanhSachDich() {
        List<Map<String, Object>> target = new ArrayList<>();
        target.add(new HashMap<>());

        // Dạng syncPull: "changed" là một object chứ không phải mảng -> không có phần tử nào
        Map<String, Object> changedLaDoiTuong = new HashMap<>();
        changedLaDoiTuong.put("transactions", new ArrayList<>());
        UiUtils.collectList(changedLaDoiTuong, "changed", target);
        assertTrue(target.isEmpty());

        target.add(new HashMap<>());
        UiUtils.collectList(null, "changed", target);
        assertTrue(target.isEmpty());
    }

    // -------------------------------------------------------------------- asMap

    @Test
    public void asMap_khongPhaiMap_traVeMapRong() {
        Map<String, Object> source = new HashMap<>();
        source.put("a", 1);

        assertSame(source, UiUtils.asMap(source));
        assertTrue(UiUtils.asMap(null).isEmpty());
        assertTrue(UiUtils.asMap("chuỗi").isEmpty());
    }
}
