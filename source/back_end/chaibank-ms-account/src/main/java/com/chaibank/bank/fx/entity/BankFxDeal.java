package com.chaibank.fx.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 结售汇成交：一笔一价，外币腿与人民币腿同事务落账。 */
@TableName("bank_fx_deal")
@Getter
@Setter
@NoArgsConstructor
public class BankFxDeal {

    /** 主键。 */
    @TableId(value = "deal_id", type = IdType.ASSIGN_ID)
    private Long dealId;

    /** 成交编号。 */
    private String dealNo;

    /** 方向：SETTLE 结汇 / PURCHASE 购汇。 */
    private String dealType;

    /** 币对。 */
    private String pairCode;

    /** 外币账户。 */
    private String fxAccountNo;

    /** 人民币账户。 */
    private String cnyAccountNo;

    /** 外币金额（分）。 */
    private Long fxAmountMinor;

    /** 成交价：1 单位外币兑人民币。 */
    private BigDecimal rate;

    /** 折算人民币金额（分）。 */
    private Long cnyAmountMinor;

    /** 手续费（分）。 */
    private Long feeMinor;

    /** 客户实际收付人民币（分）：结汇为到手金额，购汇为付出金额。 */
    private Long settleMinor;

    /** 经办人。 */
    private String operator;

    /** 成交状态。 */
    private String status;

    /** 备注。 */
    private String remark;

    /** 成交时间。 */
    private LocalDateTime createdAt;
}