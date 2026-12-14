package com.chaibank.portal.dto;

import jakarta.validation.constraints.NotBlank;

/** 网银登录入参。 */
public record LoginDTO(
        @NotBlank(message = "请输入登录名") String username,
        @NotBlank(message = "请输入口令") String password) {
}