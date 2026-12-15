package com.chaibank.transfer.batch.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 批量代发明细：一行一个收款人，执行结果逐行回写。 */
@TableName("bank_batch_payment_item")
@Getter
@Setter
@NoArgsConstructor
public class BankBatchPaymentItem {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 批次号。 */
    private String batchNo;

    /** 批内序号。 */
    private Integer seqNo;

    /** 收款户名。 */
    private String payeeName;

    /** 收款账号。 */
    private String payeeAccountNo;

    /** 收款开户行。 */
    private String payeeBank;

    /** 收款行清算成员号。 */
    private String payeeBankCode;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 状态：PENDING / SUCCESS / FAILED。 */
    private String status;

    /** 失败原因。 */
    private String failReason;

    /** 对应转账指令号。 */
    private String transferNo;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}