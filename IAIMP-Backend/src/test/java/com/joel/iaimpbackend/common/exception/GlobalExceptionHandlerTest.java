package com.joel.iaimpbackend.common.exception;

import com.joel.iaimpbackend.common.result.ApiResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.NoHandlerFoundException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 未匹配路径 404 与兜底 500 的映射回归（纯单测，不启动 Spring 上下文）。
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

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
}
