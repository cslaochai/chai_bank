package com.chaibank.account.dto;

/**
 * 对客开户请求。
 *
 * @param customerNo     客户号（必填，必须是已建档且状态正常的客户）
 * @param accountType    账户类型，只接受对公 / 对私结算户
 * @param currency       币种，默认 CNY
 * @param accountName    户名，不填按「客户名称+类型+币种」自动拼
 * @param orgNo          归属法人，不填取客户档案上的法人
 * @param operator       经办人
 * @param remark         备注
 */
public record AccountOpenDTO(
        String customerNo,
        String accountType,
        String currency,
        String accountName,
        String orgNo,
        String operator,
        String remark
) {
}