package com.csb.bank.transfer.netting.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 轧差成员净额：应收减应付，正数为净收、负数为净付，实际结算只走这一笔。 */
@TableName("bank_netting_item")
@Getter
@Setter
@NoArgsConstructor
public class BankNettingItem {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 轧差批次号。 */
    private String batchNo;

    /** 成员机构号。 */
    private String participantNo;

    /** 机构名称。 */
    private String participantName;

    /** 币种。 */
    private String currency;

    /** 应收（分）。 */
    private Long creditMinor;

    /** 应付（分）。 */
    private Long debitMinor;

    /** 净额（分，正为收负为付）。 */
    private Long netMinor;

    /** RECEIVE 净收 / PAY 净付 / FLAT 平。 */
    private String direction;

    /** 清算账户。 */
    private String settleAccountNo;

    /** PENDING / SETTLED。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}