package com.chaibank.acquiring.dto;

import com.chaibank.acquiring.entity.BankCard;
import jakarta.validation.constraints.NotBlank;

/**
 * 开卡入参；卡号由系统按 BIN 生成。
 *
 * @param bin               卡 BIN
 * @param holderName        持卡人
 * @param holderIdNo        持卡人证件号（可脱敏）
 * @param cardType          卡类型，空取 BIN 默认
 * @param currency          币种，空按 CNY
 * @param balanceMinor      借记卡初始余额（分）
 * @param creditLimitMinor  贷记卡额度（分）
 */
public record CardOpenDTO(
        @NotBlank(message = "请选择卡 BIN") String bin,
        @NotBlank(message = "请填写持卡人") String holderName,
        String holderIdNo,
        String cardType,
        String currency,
        Long balanceMinor,
        Long creditLimitMinor) {

    /**
     * 开卡结果：卡片信息 + 一次性明文卡号。
     *
     * @param card 卡片
     * @param pan  明文卡号，仅本次返回
     */
    public record Opened(BankCard card, String pan) {
    }
}