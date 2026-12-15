package com.chaibank.transfer.clearing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 清算排队：付款成员余额与日间透支额度都不够时，报文挂在队里等入账后释放。
 *
 * <p>真实大额清算系统也是这么处理的：不直接拒绝，先排队，日间有资金进来再逐笔放行。
 */
@TableName("bank_clearing_queue")
@Getter
@Setter
@NoArgsConstructor
public class BankClearingQueue {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** pacs.008 报文号。 */
    private String msgId;

    /** 付款成员。 */
    private String senderNo;

    /** 收款成员。 */
    private String receiverNo;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 状态：QUEUED / RELEASED / DROPPED。 */
    private String status;

    /** 入队原因。 */
    private String reason;

    /** 入队时间。 */
    private LocalDateTime createdAt;

    /** 释放时间。 */
    private LocalDateTime releasedAt;
}