package com.chaibank.loan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 授信额度：一个客户一条，提款占额度、还款释放。 */
@TableName("bank_credit")
@Getter
@Setter
@NoArgsConstructor
public class BankCredit {

    /** 主键。 */
    @TableId(value = "credit_id", type = IdType.ASSIGN_ID)
    private Long creditId;

    /** 授信编号。 */
    private String creditNo;

    /** 客户名称。 */
    private String customerName;

    /** 客户号。 */
    private String customerNo;

    /** 归属法人。 */
    private String orgNo;

    /** 币种。 */
    private String currency;

    /** 授信总额（分）。 */
    private Long totalMinor;

    /** 已占用额度（分）。 */
    private Long usedMinor;

    /** 执行年化利率。 */
    private BigDecimal annualRate;

    /** 额度到期日。 */
    private LocalDate expireDate;

    /** 状态：ACTIVE / FROZEN / CLOSED。 */
    private String status;

    /** 开立经办。 */
    private String operator;

    /** 备注。 */
    private String remark;

    /** 开立时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
