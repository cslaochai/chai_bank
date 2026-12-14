package com.csb.bank.common;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 全局异常处理：业务异常 400，参数与报文错误 400，其余 500。 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 业务校验失败。 */
    @ExceptionHandler(BizException.class)
    public ApiResult<Void> onBiz(BizException e) {
        return ApiResult.fail(400, e.getMessage());
    }

    /** 字段校验失败，取第一条提示。 */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ApiResult<Void> onValid(Exception e) {
        String msg = e instanceof MethodArgumentNotValidException m
                ? m.getBindingResult().getAllErrors().getFirst().getDefaultMessage()
                : ((BindException) e).getBindingResult().getAllErrors().getFirst().getDefaultMessage();
        return ApiResult.fail(400, msg);
    }

    /** 请求体无法解析。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResult<Void> onBody(HttpMessageNotReadableException e) {
        return ApiResult.fail(400, "请求体格式不正确，请检查 JSON 结构与字段类型");
    }

    /** 兜底。 */
    @ExceptionHandler(Exception.class)
    public ApiResult<Void> onOther(Exception e, HttpServletRequest request) {
        log.error("unhandled error at {}", request.getRequestURI(), e);
        return ApiResult.fail(500, "系统繁忙，请稍后再试");
    }
}