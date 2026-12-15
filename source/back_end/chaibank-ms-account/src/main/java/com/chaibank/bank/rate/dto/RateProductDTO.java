package com.chaibank.rate.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 利率档位入参。
 *
 * @param productCode     档位代码，不可改
 * @param productName     档位名称
 * @param accountType     适用账户类型，空为不限
 * @param currency        币种，空为不限
 * @param annualRate      年化利率（%）
 * @param minBalanceMinor 起存金额（分）
 * @param operator        维护人
 * @param remark          备注
 */
public record RateProductDTO(
        @NotBlank(message = "请填写档位代码") String productCode,
        @NotBlank(message = "请填写档位名称") String productName,
        String accountType,
        String currency,
        @NotNull(message = "请填写年化利率")
        @DecimalMin(value = "0.0000", message = "年化利率不能为负")
        @DecimalMax(value = "20.0000", message = "年化利率不能高于 20%") BigDecimal annualRate,
        Long minBalanceMinor,
        String operator,
        String remark) {
}