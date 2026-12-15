package com.chaibank.operator.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 操作员账户授权：能看哪些户、能不能从这个户付钱。 */
@TableName("bank_operator_account")
@Getter
@Setter
@NoArgsConstructor
public class BankOperatorAccount {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 操作员编号。 */
    private String opNo;

    /** 授权账户。 */
    private String accountNo;

    /** 是否可发起支付：1 可付 / 0 只读。 */
    private Integer canPay;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}