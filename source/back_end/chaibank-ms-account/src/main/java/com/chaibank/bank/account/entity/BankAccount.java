package com.chaibank.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 银行账户：备付金户、结算资金池、营运户、商户结算户。 */
@TableName("bank_account")
@Getter
@Setter
@NoArgsConstructor
public class BankAccount {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 账号。 */
    private String accountNo;

    /** 户名。 */
    private String accountName;

    /** 所属法人：CHB-CN 境内 / CHB-SG 境外。 */
    private String orgNo;

    /** 类型：PIA_CNY / PIA_FX / SETTLE_POOL / OPERATING / MERCHANT_SETTLE。 */
    private String accountType;

    /** 币种。 */
    private String currency;

    /** 账面余额（分）。 */
    private Long balanceMinor;

    /** 可用余额（分）。 */
    private Long availableMinor;

    /** 单笔限额（分），为空不限。 */
    private Long singleLimitMinor;

    /** 日累计限额（分），为空不限。 */
    private Long dailyLimitMinor;

    /** 归属方：平台主体号或商户号。 */
    private String ownerRef;

    /** 所属客户号，只有对客结算户才有值。 */
    private String customerNo;

    /** 状态：ACTIVE / FROZEN / CLOSED。 */
    private String status;

    /** 关户原因。 */
    private String closeReason;

    /** 关户时间。 */
    private LocalDateTime closedAt;

    /** 开户时间。 */
    private LocalDateTime openedAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}