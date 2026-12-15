package com.chaibank.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 账户冻结登记：司法、风控、异常、客户申请、欠费止付统一挂这里。 */
@TableName("bank_account_freeze")
@Getter
@Setter
@NoArgsConstructor
public class BankAccountFreeze {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 冻结编号。 */
    private String freezeNo;

    /** 账号。 */
    private String accountNo;

    /** 类型：FULL 全额 / PARTIAL 部分 / STOP_PAY 止付。 */
    private String freezeType;

    /** 原因码：JUDICIAL / RISK / ANOMALY / CUSTOMER / ARREAR。 */
    private String reasonCode;

    /** 冻结说明。 */
    private String reason;

    /** 部分冻结金额（分），全额与止付为 0。 */
    private Long amountMinor;

    /** 状态：ACTIVE / RELEASED / EXPIRED。 */
    private String status;

    /** 经办人。 */
    private String operator;

    /** 到期时间，空为长期。 */
    private LocalDateTime expireAt;

    /** 解冻经办人。 */
    private String releasedBy;

    /** 解冻时间。 */
    private LocalDateTime releasedAt;

    /** 解冻原因。 */
    private String releaseReason;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}