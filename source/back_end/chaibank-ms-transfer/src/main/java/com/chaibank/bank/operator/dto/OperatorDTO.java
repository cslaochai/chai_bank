package com.chaibank.operator.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;

/**
 * 操作员维护入参。
 *
 * @param loginName        登录名，唯一，转账单上就是录入人
 * @param opName           姓名
 * @param role             MAKER / CHECKER / ADMIN
 * @param orgNo            归属法人，空取配置默认
 * @param dept             部门
 * @param phone            手机号
 * @param singleLimitMinor 单笔限额（分），空取默认
 * @param dailyLimitMinor  单日限额（分），空取默认
 * @param status           ACTIVE / DISABLED / LOCKED，空取 ACTIVE
 * @param remark           备注
 * @param accountNos       授权账户，逗号分隔或数组
 */
public record OperatorDTO(
        @NotBlank(message = "请填写登录名") String loginName,
        @NotBlank(message = "请填写姓名") String opName,
        @NotBlank(message = "请选择角色") String role,
        String orgNo,
        String dept,
        String phone,
        @Min(value = 1, message = "单笔限额必须大于 0") Long singleLimitMinor,
        @Min(value = 1, message = "单日限额必须大于 0") Long dailyLimitMinor,
        String status,
        String remark,
        java.util.List<String> accountNos) {
}