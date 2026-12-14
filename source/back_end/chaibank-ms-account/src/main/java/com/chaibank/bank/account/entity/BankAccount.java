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

    /** 所属法人：CSB-CN 境内 / CSB-SG 境外。 */
    private String orgNo;

    /** 类型：PIA_CNY / PIA_FX / SETTLE_POOL / OPERATING / MERCHANT_SETTLE。 */
    private String accountType;

    /** 币种。 */
    private String currency;

    /** 账面余额（分）。 */
    private Long balanceMinor;

    /** 可用余额（分）。 */
    private Long availableMinor;

    /** 状态：ACTIVE / FROZEN / CLOSED。 */
    private String status;

    /** 归属方：平台主体号或商户号。 */
    private String ownerRef;

    /** 开户时间。 */
    private LocalDateTime openedAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}