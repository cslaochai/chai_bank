package com.csb.bank.transfer.netting.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 多边净额轧差批次：一个清算日、一个币种一个批次，全成员净额之和必须为零。 */
@TableName("bank_netting_batch")
@Getter
@Setter
@NoArgsConstructor
public class BankNettingBatch {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 轧差批次号。 */
    private String batchNo;

    /** 清算日。 */
    private LocalDate bizDate;

    /** 币种。 */
    private String currency;

    /** 参与机构数。 */
    private Integer participantCount;

    /** 纳入笔数。 */
    private Integer txnCount;

    /** 贷记总额（分）。 */
    private Long grossCreditMinor;

    /** 借记总额（分）。 */
    private Long grossDebitMinor;

    /** 净额绝对值合计（分）。 */
    private Long netAmountMinor;

    /** CALCULATED 已轧差 / SETTLED 已结算。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 结算时间。 */
    private LocalDateTime settledAt;
}