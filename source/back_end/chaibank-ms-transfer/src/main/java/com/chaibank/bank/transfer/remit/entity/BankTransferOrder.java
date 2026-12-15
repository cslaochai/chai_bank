package com.chaibank.transfer.remit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 转账指令：录入 → 待复核 → 复核通过执行 → 成功 / 退回 / 撤销。 */
@TableName("bank_transfer_order")
@Getter
@Setter
@NoArgsConstructor
public class BankTransferOrder {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 转账指令号，录入方生成，幂等键。 */
    private String transferNo;

    /** 发起法人。 */
    private String orgNo;

    /** 类型：INTERNAL / DOMESTIC / OVERSEAS。 */
    private String transferType;

    /** 付款账号。 */
    private String payerAccountNo;

    /** 收款户名。 */
    private String payeeName;

    /** 收款账号。 */
    private String payeeAccountNo;

    /** 收款开户行。 */
    private String payeeBank;

    /** 收款行清算成员号或联行号。 */
    private String payeeBankCode;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 手续费（分）。 */
    private Long feeMinor;

    /** 币种。 */
    private String currency;

    /** 附言/用途。 */
    private String purpose;

    /** 状态：PENDING_APPROVAL / APPROVED / PROCESSING / SUCCESS / REJECTED / CANCELLED。 */
    private String status;

    /** 录入人。 */
    private String maker;

    /** 复核人，必须与录入人不同。 */
    private String checker;

    /** 复核时间。 */
    private LocalDateTime checkedAt;

    /** 退回原因。 */
    private String rejectReason;

    /** 跨行/跨境的清算报文号。 */
    private String clearingMsgId;

    /** 行内转账的对方流水号。 */
    private String settleTxnNo;

    /** 录入时间。 */
    private LocalDateTime submittedAt;

    /** 终态时间。 */
    private LocalDateTime completedAt;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}