package com.csb.bank.common;

/** 业务异常：由全局处理器转成 400 + 可读文案。 */
public class BizException extends RuntimeException {

    public BizException(String message) {
        super(message);
    }
}