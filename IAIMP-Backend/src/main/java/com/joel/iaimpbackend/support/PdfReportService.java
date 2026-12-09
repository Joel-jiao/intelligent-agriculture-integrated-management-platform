package com.joel.iaimpbackend.support;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 通用「数据集 → PDF 报表」渲染（C6）。
 *
 * <p>取数/聚合在前端（两页各自的 previewHeaders/previewRows），本服务只负责
 * A4 横向排版：标题 + 副标题/生成时间页眉 + 中文表格 + 页脚页码。
 * 不在后端重写任何报表查询。
 */
@Service
public class PdfReportService {

    private static final DateTimeFormatter GENERATED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Color HEADER_BG = new Color(21, 122, 140);
    private static final Color ZEBRA_BG = new Color(240, 246, 248);
    private static final Color LINE_GRAY = new Color(203, 213, 224);
    private static final int MAX_COLUMNS = 20;

    private final PdfFontService fonts;

    public PdfReportService(PdfFontService fonts) {
        this.fonts = fonts;
    }

    /**
     * 渲染报表 PDF。
     *
     * @param title    报表标题（页眉主标题，必填）
     * @param subtitle 副标题（筛选范围等，可空）
     * @param headers  表头（列数上限 {@value MAX_COLUMNS}）
     * @param rows     数据行；列数与表头不一致时按表头截断/补空
     */
    public byte[] render(String title, String subtitle, List<String> headers, List<List<String>> rows) {
        BaseFont base = fonts.baseFont();
        Font titleFont = new Font(base, 18, Font.BOLD, Color.BLACK);
        Font subFont = new Font(base, 10, Font.NORMAL, Color.DARK_GRAY);
        Font headFont = new Font(base, 10, Font.BOLD, Color.WHITE);
        Font cellFont = new Font(base, 9, Font.NORMAL, Color.BLACK);

        Document document = new Document(PageSize.A4.rotate(), 28, 28, 30, 34);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new FooterHandler(base));
            document.open();

            Paragraph heading = new Paragraph(nullSafe(title, "数据报表"), titleFont);
            heading.setSpacingAfter(2);
            document.add(heading);
            Paragraph meta = new Paragraph(
                    (subtitle == null || subtitle.isBlank() ? "" : subtitle + " · ")
                            + "生成时间 " + LocalDateTime.now().format(GENERATED_AT),
                    subFont);
            meta.setSpacingAfter(10);
            document.add(meta);

            int columnCount = Math.min(Math.max(headers == null ? 0 : headers.size(), 1), MAX_COLUMNS);
            PdfPTable table = new PdfPTable(columnCount);
            table.setWidthPercentage(100);
            table.setSpacingBefore(4);

            for (int i = 0; i < columnCount; i++) {
                PdfPCell cell = new PdfPCell(new Phrase(nullSafe(headerAt(headers, i), "列" + (i + 1)), headFont));
                cell.setBackgroundColor(HEADER_BG);
                cell.setBorderColor(LINE_GRAY);
                cell.setPadding(6);
                cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                table.addCell(cell);
            }

            if (rows == null || rows.isEmpty()) {
                PdfPCell empty = new PdfPCell(new Phrase("无数据", cellFont));
                empty.setColspan(columnCount);
                empty.setPadding(8);
                empty.setHorizontalAlignment(Element.ALIGN_CENTER);
                table.addCell(empty);
            } else {
                int index = 0;
                for (List<String> row : rows) {
                    boolean zebra = index % 2 == 1;
                    for (int i = 0; i < columnCount; i++) {
                        PdfPCell cell = new PdfPCell(new Phrase(nullSafe(cellAt(row, i), ""), cellFont));
                        cell.setBorderColor(LINE_GRAY);
                        cell.setPadding(5);
                        if (zebra) {
                            cell.setBackgroundColor(ZEBRA_BG);
                        }
                        table.addCell(cell);
                    }
                    index++;
                }
            }
            document.add(table);
            document.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new IllegalStateException("PDF 渲染失败：" + e.getMessage(), e);
        }
    }

    private static String nullSafe(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String headerAt(List<String> headers, int index) {
        return headers != null && index < headers.size() ? headers.get(index) : null;
    }

    private static String cellAt(List<String> row, int index) {
        return row != null && index < row.size() ? row.get(index) : "";
    }

    /** 页脚：第 x/共 y 页（中文，随包字体）。 */
    private static class FooterHandler extends PdfPageEventHelper {
        private final BaseFont base;

        FooterHandler(BaseFont base) {
            this.base = base;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            Phrase text = new Phrase("第 " + writer.getPageNumber() + " 页", new Font(base, 8, Font.NORMAL, Color.GRAY));
            com.lowagie.text.pdf.ColumnText.showTextAligned(
                    writer.getDirectContent(), Element.ALIGN_CENTER, text,
                    (document.left() + document.right()) / 2, document.bottom() - 18, 0);
        }
    }
}
