package com.joel.iaimpbackend.common.exception;

import com.joel.iaimpbackend.common.result.ApiResult;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.web.servlet.NoHandlerFoundException;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 未匹配路径 404 与兜底 500 的映射回归（纯单测，不启动 Spring 上下文）。
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(50);

    @Test
    void noHandlerFoundReturns404() {
        ResponseEntity<ApiResult<Void>> response = handler.handleNoHandlerFound(
                new NoHandlerFoundException("GET", "/no-such-page", new HttpHeaders()));

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        ApiResult<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(404, body.getCode());
        assertEquals("Not found", body.getMessage());
        assertNull(body.getData());
    }

    @Test
    void unknownExceptionStillReturns500() {
        ResponseEntity<ApiResult<Void>> response = handler.handleUnknown(new IllegalStateException("boom"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        ApiResult<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(500, body.getCode());
    }

    @Test
    void checkConstraintViolationReturns400WithoutSqlDetails() {
        SQLException sqlException = new SQLException(
                "Check constraint 'ck_wex_type' is violated.", "HY000", 3819);
        ResponseEntity<ApiResult<Void>> response = handler.handleUncategorized(
                new UncategorizedSQLException("insert", "INSERT INTO workOrderExecutions ...", sqlException));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        ApiResult<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.getCode());
        assertEquals("数据不满足约束条件，请检查输入", body.getMessage());
        assertFalse(body.getMessage().contains("ck_wex_type"));
        assertFalse(body.getMessage().contains("workOrderExecutions"));
        assertFalse(body.getMessage().contains("INSERT"));
    }

    @Test
    void checkConstraintMessageDetectedWithoutErrorCode() {
        SQLException sqlException = new SQLException(
                "Check constraint 'ck_wex_type' is violated.", "HY000");
        ResponseEntity<ApiResult<Void>> response = handler.handleUncategorized(
                new UncategorizedSQLException("insert", "INSERT ...", sqlException));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getCode());
    }

    @Test
    void unknownUncategorizedSqlExceptionReturns500() {
        SQLException sqlException = new SQLException("Communications link failure", "08S01", 0);
        ResponseEntity<ApiResult<Void>> response = handler.handleUncategorized(
                new UncategorizedSQLException("query", "SELECT 1", sqlException));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        ApiResult<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(500, body.getCode());
        assertFalse(body.getMessage().contains("Communications"));
    }

    @Test
    void foreignKeyViolationReturns400() {
        DataIntegrityViolationException exception = new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException("Cannot add or update a child row: a foreign key constraint fails "
                        + "(`db`.`workOrders`, CONSTRAINT `fk_wo_plot`)", "23000", 1452));
        ResponseEntity<ApiResult<Void>> response = handler.handleIntegrity(exception);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        ApiResult<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.getCode());
        assertEquals("存在关联数据，无法执行该操作", body.getMessage());
        assertFalse(body.getMessage().contains("fk_wo_plot"));
    }

    @Test
    void missingDefaultValueReturnsMissingFieldMessage() {
        // MySQL 1364：NOT NULL 且无默认值的列没有出现在 INSERT 语句里（前端漏传必填字段）
        DataIntegrityViolationException exception = new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException("Field 'status' doesn't have a default value", "HY000", 1364));
        ResponseEntity<ApiResult<Void>> response = handler.handleIntegrity(exception);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        ApiResult<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.getCode());
        assertEquals("缺少必填字段，请补全后重试", body.getMessage());
        assertFalse(body.getMessage().contains("status"));
    }

    @Test
    void duplicateKeyReturns409() {
        ResponseEntity<ApiResult<Void>> response = handler.handleDuplicate(
                new DuplicateKeyException("Duplicate entry 'WO-1' for key 'uk_wo_no'"));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        ApiResult<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(409, body.getCode());
        assertFalse(body.getMessage().contains("Duplicate entry"));
    }
}
