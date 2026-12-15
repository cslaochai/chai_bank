package com.chaibank.rate.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 存款利率档位：产品口径，按账户类型与币种挂不同价格。 */
@TableName("bank_rate_product")
@Getter
@Setter
@NoArgsConstructor
public class BankRateProduct {

    /** 主键。 */
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    /** 档位代码。 */
    private String productCode;

    /** 档位名称。 */
    private String productName;

    /** 适用账户类型，NULL 不限。 */
    private String accountType;

    /** 币种，NULL 不限。 */
    private String currency;

    /** 年化利率（%）。 */
    private BigDecimal annualRate;

    /** 起存金额（分）。 */
    private Long minBalanceMinor;

    /** 状态：ACTIVE / CLOSED。 */
    private String status;

    /** 维护人。 */
    private String operator;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}