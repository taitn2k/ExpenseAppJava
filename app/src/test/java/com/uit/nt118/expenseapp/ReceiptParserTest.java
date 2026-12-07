package com.uit.nt118.expenseapp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ReceiptParserTest {

    @Test
    public void findAmount_uuTienSoTienVaBoQuaPhiVaMaGiaoDich() {
        String receipt = "18:47\nChi tiết giao dịch\nSố tiền\n400.000đ\n"
                + "Phí giao dịch\n1.100đ\nTổng số tiền\n401.100đ\n"
                + "Mã giao dịch\n261129532858142";

        assertEquals(400000d, ReceiptParser.findAmount(receipt), 0.001d);
    }

    @Test
    public void findAmount_khongCoNhanTienThiKhongLayMaGiaoDich() {
        assertNull(ReceiptParser.findAmount("18:47\nMã giao dịch\n261129532858142"));
    }

    @Test
    public void findNote_layNguoiThuHuongThayViGioTrangThai() {
        String receipt = "18:47\nTên người thụ hưởng\nTRAN NGOC TAI\nMã giao dịch\n261129532858142";

        assertEquals("TRAN NGOC TAI", ReceiptParser.findNote(receipt));
    }
}
