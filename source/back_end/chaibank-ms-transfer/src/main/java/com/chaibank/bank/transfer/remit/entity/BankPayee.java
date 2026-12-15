package com.chaibank.transfer.remit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 收款人簿：按法人隔离，录入时能选、能核账号，避免手工输错。 */
@TableName("bank_payee")
@Getter
@Setter
@NoArgsConstructor
public class BankPayee {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 收款人编号。 */
    private String payeeNo;

    /** 归属法人。 */
    private String orgNo;

    /** 收款户名。 */
    private String payeeName;

    /** 收款账号。 */
    private String payeeAccountNo;

    /** 收款开户行。 */
    private String payeeBank;

    /** 收款行清算成员号或联行号。 */
    private String payeeBankCode;

    /** 类型：PERSONAL / CORPORATE / INTERNAL。 */
    private String payeeType;

    /** 币种。 */
    private String currency;

    /** 状态：ACTIVE / DISABLED。 */
    private String status;

    /** 累计使用次数。 */
    private Integer useCount;

    /** 备注。 */
    private String remark;

    /** 维护人。 */
    private String createdBy;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}