package com.chaibank.transfer.batch.dto;

/**
 * 粘贴明细解析入参。
 *
 * @param text  每行「户名,账号,开户行,金额」或「户名 账号 金额」，逗号、制表符、空格都认
 * @param currency 金额按此币种解读，仅用于提示
 */
public record BatchParseDTO(String text, String currency) {
}