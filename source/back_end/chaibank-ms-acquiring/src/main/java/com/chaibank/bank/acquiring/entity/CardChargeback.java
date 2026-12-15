package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 卡组织拒付单：发卡行发起，收单行可接受或申驳，申驳后进仲裁。
 *
 * <p>一条拒付单只对应一笔原授权，金额不超过原授权金额；
 * 阶段 {@code FIRST → REPRESENTMENT → ARBITRATION}，状态随阶段推进。
 */
@TableName("card_chargeback")
@Getter
@Setter
@NoArgsConstructor
public class CardChargeback {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 拒付单号。 */
    private String chargebackNo;

    /** 原授权流水号。 */
    private String authNo;

    /** 卡号掩码。 */
    private String cardNoMasked;

    /** 商户名称。 */
    private String merchantName;

    /** 拒付金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 发卡法人。 */
    private String orgNo;

    /** 拒付原因码。 */
    private String reasonCode;

    /** 原因说明。 */
    private String reasonText;

    /** 阶段：FIRST / REPRESENTMENT / ARBITRATION。 */
    private String stage;

    /** 状态：INITIATED / ACCEPTED / REJECTED / ARBITRATED / CLOSED。 */
    private String status;

    /** 收单行答复截止日。 */
    private LocalDate dueDate;

    /** 拒付报文（ISO 8583 域映射 JSON）。 */
    private String payload;

    /** 报文鉴别码。 */
    private String mac;

    /** 账务流水号。 */
    private String settleRef;

    /** 发起时冻结的资金（分）。 */
    private Long holdMinor;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}