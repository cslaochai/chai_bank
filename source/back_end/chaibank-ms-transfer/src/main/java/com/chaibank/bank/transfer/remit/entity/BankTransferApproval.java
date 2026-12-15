package com.chaibank.transfer.remit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 复核留痕：谁提交、谁复核、谁退回，一条动作一条记录，事后可查。 */
@TableName("bank_transfer_approval")
@Getter
@Setter
@NoArgsConstructor
public class BankTransferApproval {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 复核流水号。 */
    private String approvalNo;

    /** 转账指令号。 */
    private String transferNo;

    /** 动作：SUBMIT / APPROVE / REJECT / CANCEL / AUTO_PASS。 */
    private String action;

    /** 操作人。 */
    private String operator;

    /** 意见。 */
    private String comment;

    /** 发生时间。 */
    private LocalDateTime createdAt;
}