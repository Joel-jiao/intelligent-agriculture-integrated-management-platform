package com.joel.iaimpbackend.common.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 统一响应包装：所有接口返回 {@code {code, message, data}}。
 * {@code code=200} 成功；业务/参数/权限错误时 code 与 HTTP 状态码同值。
 */
@Getter
@Setter
@Schema(description = "统一响应")
public class ApiResult<T> {

    @Schema(description = "状态码，200 表示成功")
    private int code;

    @Schema(description = "提示信息")
    private String message;

    @Schema(description = "业务数据")
    private T data;

    public ApiResult() {
    }

    public ApiResult(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> ApiResult<T> ok(T data) {
        return new ApiResult<>(200, "ok", data);
    }

    public static <T> ApiResult<T> ok() {
        return new ApiResult<>(200, "ok", null);
    }

    public static <T> ApiResult<T> fail(int code, String message) {
        return new ApiResult<>(code, message, null);
    }
}
