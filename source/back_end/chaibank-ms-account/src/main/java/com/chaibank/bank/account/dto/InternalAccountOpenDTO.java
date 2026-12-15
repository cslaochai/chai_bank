package com.chaibank.account.dto;

/**
 * 内部户开户请求：备付金户、结算资金池、营运户、商户结算户。
 *
 * <p>内部户挂法人不挂客户，客户号留空；发卡备付金、卡对卡清算这类
 * 自营账户都从这里开，和 {@link AccountOpenDTO} 的对客开户分开两条口子。
 *
 * @param orgNo        归属法人（必填，如 CHB-CN）
 * @param accountType  账户类型，只接受内部账户（PIA_CNY / PIA_FX / SETTLE_POOL / OPERATING / MERCHANT_SETTLE）
 * @param currency     币种，默认 CNY
 * @param accountName  户名，不填按「法人名称-类型中文名」拼接
 * @param ownerRef     归属方，商户结算户填商户号，留空记 BANK_SELF
 * @param openingMinor 期初余额（分），大于 0 时落一笔 OPENING 入账流水
 * @param operator     经办人
 * @param remark       备注
 */
public record InternalAccountOpenDTO(
        String orgNo,
        String accountType,
        String currency,
        String accountName,
        String ownerRef,
        Long openingMinor,
        String operator,
        String remark
) {
}
