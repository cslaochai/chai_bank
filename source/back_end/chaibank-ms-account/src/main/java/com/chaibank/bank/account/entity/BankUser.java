package com.chaibank.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 网银用户。 */
@TableName("bank_user")
@Getter
@Setter
@NoArgsConstructor
public class BankUser {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 登录名。 */
    private String username;

    /** 姓名。 */
    private String realName;

    /** 部门。 */
    private String dept;

    /** 口令散列（SHA-256）。 */
    private String passwordHash;

    /** 角色：ADMIN / OPERATOR / AUDITOR。 */
    private String role;

    /** 状态：ACTIVE / DISABLED。 */
    private String status;

    /** 最近登录时间。 */
    private LocalDateTime lastLoginAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}