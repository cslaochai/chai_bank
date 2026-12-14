package com.csb.bank.portal.vo;

import com.csb.bank.account.entity.BankAccount;

import java.util.List;

/**
 * 登录返回：令牌 + 用户信息 + 可见账户，前端登录后直接渲染首页。
 *
 * @param token     访问令牌
 * @param expiresIn 有效期（秒）
 * @param user      用户信息
 * @param accounts  账户列表
 */
public record LoginVO(String token, long expiresIn, UserVO user, List<BankAccount> accounts) {

    /** 网银用户视图。 */
    public record UserVO(String username, String realName, String dept, String role) {
    }
}