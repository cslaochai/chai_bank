package com.chaibank.transfer.clearing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 跨境清算报文：pacs.008 客户汇款、pacs.002 状态回执、camt.056 退汇申请。 */
@TableName("bank_clearing_message")
@Getter
@Setter
@NoArgsConstructor
public class BankClearingMessage {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 报文标识号。 */
    private String msgId;

    /** 业务标识号（端到端）。 */
    private String bizMsgId;

    /** 报文类型：pacs.008 / pacs.002 / camt.056。 */
    private String msgType;

    /** 所属清算场次。 */
    private String sessionNo;

    /** 发起成员机构号。 */
    private String senderNo;

    /** 发起方 BIC。 */
    private String senderBic;

    /** 接收成员机构号。 */
    private String receiverNo;

    /** 接收方 BIC。 */
    private String receiverBic;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 付款人。 */
    private String debtorName;

    /** 付款账号。 */
    private String debtorAccount;

    /** 收款人。 */
    private String creditorName;

    /** 收款账号。 */
    private String creditorAccount;

    /** 起息日。 */
    private LocalDate valueDate;

    /** 费用承担方式。 */
    private String chargeBearer;

    /** PDNG 处理中 / ACSC 已清算 / RJCT 已拒绝。 */
    private String status;

    /** 关联的原报文标识号。 */
    private String refMsgId;

    /** 拒绝或退汇原因码。 */
    private String rejectCode;

    /** 拒绝原因描述。 */
    private String rejectReason;

    /** 报文全文（ISO 20022 XML）。 */
    private String payload;

    /** 报文鉴别码。 */
    private String mac;

    /** EC 私钥签名（Base64），与 HMAC 并存。 */
    private String signature;

    /** 签名密钥版本，轮换后按版本找回历史公钥。 */
    private Integer signKeyVersion;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}