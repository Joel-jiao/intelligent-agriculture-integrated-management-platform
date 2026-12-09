package com.joel.iaimpbackend.support;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PdfReportServiceTest {

    private final PdfReportService service = new PdfReportService(new PdfFontService());

    @Test
    void rendersChineseTableAsPdfBytes() {
        byte[] pdf = service.render("环境数据报表", "2026-12-01 至 2026-12-08",
                List.of("地块", "温度", "湿度"),
                List.of(List.of("P-01 温室", "24.5", "60%"),
                        List.of("P-02 大田", "22.1", "58%"),
                        List.of("P-06 育苗棚", "26.0", "65%")));
        assertThat(pdf.length).isGreaterThan(1024);
        assertThat(pdfHeader(pdf)).isEqualTo("%PDF-");
    }

    @Test
    void emptyRowsProducePlaceholderAndFontServiceCaches() {
        byte[] pdf = service.render("空报表", null, List.of("列A", "列B"), List.of());
        assertThat(pdf.length).isGreaterThan(1024);
        // 列数超界的行按表头截断、缺列补空，不抛异常
        byte[] ragged = service.render("参差报表", null, List.of("A", "B", "C"),
                List.of(List.of("1", "2", "3", "4"), List.of("x")));
        assertThat(raggedHeader(ragged)).isEqualTo("%PDF-");
        PdfFontService fonts = new PdfFontService();
        assertThat(fonts.baseFont()).isSameAs(fonts.baseFont());
    }

    private static String pdfHeader(byte[] pdf) {
        return new String(pdf, 0, 5, StandardCharsets.ISO_8859_1);
    }

    private static String raggedHeader(byte[] pdf) {
        return new String(pdf, 0, 5, StandardCharsets.ISO_8859_1);
    }
}
