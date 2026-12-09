package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.ExportRecord;
import com.joel.iaimpbackend.mapper.ExportRecordMapper;
import com.joel.iaimpbackend.support.PdfReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 通用「数据集 → PDF 报表」导出（C6）。
 *
 * <p>取数/聚合在前端（各报表页的 previewHeaders/previewRows），本端点只做
 * OpenPDF 渲染与导出留痕（同事务登记 exportRecords），不在后端重写报表查询。
 * 权限复用 REPORT / SUP_REPORT（消费方只有综合报表与监管报表两页）。
 */
@RestController
@RequestMapping("/api/v1/system/export-pdf")
@Tag(name = "PDF 报表导出")
public class ExportPdfController {

    static final int MAX_ROWS = 2000;
    static final int MAX_COLUMNS = 20;

    private final PdfReportService renderer;
    private final ExportRecordMapper exportMapper;

    public ExportPdfController(PdfReportService renderer, ExportRecordMapper exportMapper) {
        this.renderer = renderer;
        this.exportMapper = exportMapper;
    }

    public record ExportPdfRequest(String title, String subtitle, List<String> headers,
                                   List<List<String>> rows, String filename) {
    }

    @PostMapping
    @Operation(summary = "渲染并下载 PDF 报表（数据集由前端聚合，服务端留痕）")
    @Transactional
    public ResponseEntity<byte[]> export(@RequestBody ExportPdfRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw ApiException.badRequest("缺少报表标题");
        }
        List<String> headers = request.headers();
        if (headers == null || headers.isEmpty()) {
            throw ApiException.badRequest("缺少表头");
        }
        List<List<String>> rows = request.rows() == null ? List.of() : request.rows();
        if (rows.size() > MAX_ROWS) {
            throw ApiException.badRequest("数据量过大（" + rows.size() + " 行），请改用 Excel 导出");
        }
        byte[] pdf = renderer.render(request.title(), request.subtitle(), headers, rows);

        String filename = request.filename() == null || request.filename().isBlank()
                ? request.title() + ".pdf"
                : request.filename();
        ExportRecord record = new ExportRecord();
        record.setName(filename);
        record.setFormat("PDF");
        record.setRows(rows.size());
        record.setOperator(currentOperator());
        record.setStatus("已完成");
        record.setTime(LocalDateTime.now());
        exportMapper.insert(record);

        ContentDisposition disposition = ContentDisposition.builder("attachment")
                .filename(sanitizeFilename(filename), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentLength(pdf.length)
                .body(pdf);
    }

    /** 登记行操作人取当前登录用户，不接受请求体伪造。 */
    private static String currentOperator() {
        CurrentUser.User user = CurrentUser.get();
        return user != null && user.name() != null && !user.name().isBlank() ? user.name() : "系统";
    }

    /** 复用文件下载的文件名净化口径（过滤控制字符，避免响应头注入）。 */
    private static String sanitizeFilename(String name) {
        return FileItemController.sanitizeFilename(name);
    }
}
