package com.chaibank.common;

/**
 * 统一返回结构：code 200 成功，其余为业务或校验失败。
 *
 * @param code    状态码
 * @param message 说明
 * @param data    数据
 */
public record ApiResult<T>(int code, String message, T data) {

    public static <T> ApiResult<T> ok(T data) {
        return new ApiResult<>(200, "操作成功", data);
    }

    public static <T> ApiResult<T> ok() {
        return new ApiResult<>(200, "操作成功", null);
    }

    public static <T> ApiResult<T> fail(int code, String message) {
        return new ApiResult<>(code, message, null);
    }
}