package com.joel.iaimpbackend.common.exception;

import com.joel.iaimpbackend.common.result.ApiResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.Locale;

/**
 * 全局异常处理：统一返回 {@link ApiResult}（{@code code} 与 HTTP 状态码同值），
 * 绝不泄露堆栈与内部细节。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final int MYSQL_CHECK_CONSTRAINT_VIOLATED = 3819;

    private final long maxFileMb;

    public GlobalExceptionHandler(@Value("${app.storage.max-file-mb:50}") long maxFileMb) {
        this.maxFileMb = maxFileMb;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResult<Void>> handleApi(ApiException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(ApiResult.fail(ex.getStatus().value(), ex.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<ApiResult<Void>> handleValidation(Exception ex) {
        String message = "请求参数不合法";
        if (ex instanceof MethodArgumentNotValidException e && e.getBindingResult().getFieldError() != null) {
            message = e.getBindingResult().getFieldError().getDefaultMessage();
        } else if (ex instanceof BindException e && e.getBindingResult().getFieldError() != null) {
            message = e.getBindingResult().getFieldError().getDefaultMessage();
        }
        return ResponseEntity.badRequest().body(ApiResult.fail(400, message));
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ApiResult<Void>> handleNoHandlerFound(NoHandlerFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResult.fail(404, "Not found"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResult<Void>> handleNotFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResult.fail(404, "Not found"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResult<Void>> handleMethod(HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(ApiResult.fail(405, "请求方法不支持"));
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
    })
    public ResponseEntity<ApiResult<Void>> handleBadRequest(Exception ex) {
        return ResponseEntity.badRequest().body(ApiResult.fail(400, "请求参数不合法"));
    }

    /** 超过 multipart 限额：必须可读提示，不能落到兜底 500。 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResult<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        log.warn("上传文件超过大小上限（{}MB）：{}", maxFileMb, ex.getMessage());
        return ResponseEntity.badRequest()
                .body(ApiResult.fail(400, "上传文件超过大小上限（" + maxFileMb + "MB）"));
    }

    /** 其它 multipart 解析失败（缺字段 / 报文损坏）。 */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiResult<Void>> handleMultipart(MultipartException ex) {
        log.warn("上传请求解析失败：{}", ex.getMessage());
        return ResponseEntity.badRequest().body(ApiResult.fail(400, "上传请求不合法"));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiResult<Void>> handleDuplicate(DuplicateKeyException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResult.fail(409, "记录已存在（主键或唯一键重复），请刷新后重试"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResult<Void>> handleIntegrity(DataIntegrityViolationException ex) {
        log.warn("数据约束冲突：{}", ex.getMostSpecificCause().getMessage());
        String raw = ex.getMostSpecificCause().getMessage();
        String message = "数据不完整或违反约束";
        if (raw != null && raw.contains("Duplicate entry")) {
            return handleDuplicate(new DuplicateKeyException(raw, ex));
        } else if (raw != null && (raw.contains("cannot be null")
                || raw.contains("doesn't have a default value"))) {
            // 1048 = 显式 NULL；1364 = 列无默认值且未出现在 INSERT 里（如漏传 NOT NULL 字段）
            message = "缺少必填字段，请补全后重试";
        } else if (raw != null && raw.contains("foreign key")) {
            message = "存在关联数据，无法执行该操作";
        }
        return ResponseEntity.badRequest().body(ApiResult.fail(400, message));
    }

    @ExceptionHandler(UncategorizedSQLException.class)
    public ResponseEntity<ApiResult<Void>> handleUncategorized(UncategorizedSQLException ex) {
        String raw = ex.getMostSpecificCause().getMessage();
        if (raw != null && raw.contains("Duplicate entry")) {
            return handleDuplicate(new DuplicateKeyException(raw, ex));
        }
        if (raw != null && raw.contains("foreign key")) {
            log.warn("数据约束冲突：{}", raw);
            return ResponseEntity.badRequest().body(ApiResult.fail(400, "存在关联数据，无法执行该操作"));
        }
        if (isCheckConstraintViolation(ex)) {
            log.warn("数据约束冲突：{}", raw);
            return ResponseEntity.badRequest().body(ApiResult.fail(400, "数据不满足约束条件，请检查输入"));
        }
        log.error("Uncategorized database exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResult.fail(500, "服务器内部错误"));
    }

    private static boolean isCheckConstraintViolation(UncategorizedSQLException ex) {
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof SQLException sqlException) {
            if (sqlException.getErrorCode() == MYSQL_CHECK_CONSTRAINT_VIOLATED) {
                return true;
            }
            String message = sqlException.getMessage();
            return message != null && message.toLowerCase(Locale.ROOT).contains("check constraint");
        }
        return false;
    }

    /** SSE / 异步响应在客户端断开后已不可写，不能再尝试输出 JSON（否则会抛出二次异常）。 */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncNotUsable(AsyncRequestNotUsableException ex) {
        log.debug("异步响应已不可用（客户端可能已断开）：{}", ex.getMessage());
    }

    /** 客户端断开时 Tomcat 抛出的 IOException：响应已提交则静默，其余仍按 500 处理。 */
    @ExceptionHandler(java.io.IOException.class)
    public ResponseEntity<ApiResult<Void>> handleIo(java.io.IOException ex, jakarta.servlet.http.HttpServletResponse response) {
        if (response.isCommitted() || String.valueOf(response.getContentType()).contains("text/event-stream")) {
            log.debug("响应已不可写（客户端可能已断开）：{}", ex.getMessage());
            return null;
        }
        log.error("IO exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResult.fail(500, "服务器内部错误"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> handleUnknown(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResult.fail(500, "服务器内部错误"));
    }
}
