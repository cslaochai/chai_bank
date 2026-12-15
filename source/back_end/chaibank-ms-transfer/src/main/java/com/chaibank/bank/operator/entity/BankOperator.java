package com.chaibank.operator.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 网银操作员：一人一个角色，限额按人设。 */
@TableName("bank_operator")
@Getter
@Setter
@NoArgsConstructor
public class BankOperator {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 操作员编号。 */
    private String opNo;

    /** 登录名，也是转账单上的录入人/复核人口径。 */
    private String loginName;

    /** 姓名。 */
    private String opName;

    /** 角色：MAKER / CHECKER / ADMIN。 */
    private String role;

    /** 归属法人。 */
    private String orgNo;

    /** 部门。 */
    private String dept;

    /** 手机号。 */
    private String phone;

    /** 口令散列（SHA-256），网银登录用。 */
    private String passwordHash;

    /** 本人单笔限额（分）。 */
    private Long singleLimitMinor;

    /** 本人单日限额（分）。 */
    private Long dailyLimitMinor;

    /** 状态：ACTIVE / DISABLED / LOCKED。 */
    private String status;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}