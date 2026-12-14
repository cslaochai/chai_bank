package com.csb.bank.security;

/** 当前登录人：由令牌过滤器写入，业务层取操作人用。 */
public final class CurrentUser {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private CurrentUser() {
    }

    public static void set(String username) {
        HOLDER.set(username);
    }

    public static String username() {
        return HOLDER.get() == null ? "system" : HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}