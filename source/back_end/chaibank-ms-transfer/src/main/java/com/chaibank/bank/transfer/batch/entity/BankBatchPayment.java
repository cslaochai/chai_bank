package com.chaibank.transfer.batch.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 批量代发批次：一次录入一批明细，整批审批，逐笔执行。 */
@TableName("bank_batch_payment")
@Getter
@Setter
@NoArgsConstructor
public class BankBatchPayment {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 批次号。 */
    private String batchNo;

    /** 发起法人。 */
    private String orgNo;

    /** 付款账号。 */
    private String payerAccountNo;

    /** 批次类型：PAYROLL / PAYOUT / REFUND。 */
    private String batchType;

    /** 明细笔数。 */
    private Integer totalCount;

    /** 成功笔数。 */
    private Integer successCount;

    /** 失败笔数。 */
    private Integer failCount;

    /** 明细合计（分）。 */
    private Long totalAmountMinor;

    /** 币种。 */
    private String currency;

    /** 状态：VALIDATED / PENDING_APPROVAL / PROCESSING / DONE / PARTIAL_FAILED / FAILED / REJECTED / CANCELLED。 */
    private String status;

    /** 录入人。 */
    private String maker;

    /** 复核人。 */
    private String checker;

    /** 复核时间。 */
    private LocalDateTime checkedAt;

    /** 退回或撤销原因。 */
    private String rejectReason;

    /** 用途。 */
    private String purpose;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}