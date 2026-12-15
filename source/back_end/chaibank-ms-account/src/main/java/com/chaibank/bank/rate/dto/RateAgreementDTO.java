package com.chaibank.rate.dto;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 账户利率协议入参。
 *
 * @param accountNo     账号
 * @param productCode   利率档位代码
 * @param annualRate    签约年化利率（%），空则取档位挂牌价
 * @param effectiveFrom 生效日，空为今天
 * @param operator      经办人
 * @param remark        备注
 */
public record RateAgreementDTO(
        @NotBlank(message = "请指定账号") String accountNo,
        @NotBlank(message = "请选择利率档位") String productCode,
        BigDecimal annualRate,
        LocalDate effectiveFrom,
        String operator,
        String remark) {
}