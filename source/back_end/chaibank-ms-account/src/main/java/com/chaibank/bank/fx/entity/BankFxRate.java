package com.chaibank.fx.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 外汇牌价：一个币对按时间留档，成交引用当时生效的那条。 */
@TableName("bank_fx_rate")
@Getter
@Setter
@NoArgsConstructor
public class BankFxRate {

    /** 主键。 */
    @TableId(value = "rate_id", type = IdType.ASSIGN_ID)
    private Long rateId;

    /** 币对，如 USD/CNY。 */
    private String pairCode;

    /** 基础币种（外币）。 */
    private String baseCcy;

    /** 报价币种，默认 CNY。 */
    private String quoteCcy;

    /** 中间价。 */
    private BigDecimal midRate;

    /** 现汇买入价，客户结汇用（银行买入外币）。 */
    private BigDecimal spotBuy;

    /** 现汇卖出价，客户购汇用（银行卖出外币）。 */
    private BigDecimal spotSell;

    /** 牌价来源。 */
    private String source;

    /** 生效时间。 */
    private LocalDateTime effectiveAt;

    /** 入库时间。 */
    private LocalDateTime createdAt;
}