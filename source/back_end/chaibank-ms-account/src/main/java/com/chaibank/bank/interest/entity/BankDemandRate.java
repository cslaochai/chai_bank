package com.chaibank.interest.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 活期存款挂牌利率，按币种维护，可换版本。 */
@TableName("bank_demand_rate")
@Getter
@Setter
@NoArgsConstructor
public class BankDemandRate {

    /** 主键。 */
    @TableId(value = "rate_id", type = IdType.ASSIGN_ID)
    private Long rateId;

    /** 币种。 */
    private String currency;

    /** 年化利率（%）。 */
    private BigDecimal annualRate;

    /** 生效日。 */
    private LocalDate effectiveFrom;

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