package com.csb.bank.org.vo;

/**
 * 法人视图：网银顶栏与授权页展示用。
 *
 * @param orgNo       机构号
 * @param orgName     机构名称
 * @param region      区域：DOMESTIC / OVERSEAS
 * @param country     国家代码
 * @param bic         银行识别码
 * @param baseCurrency 本位币
 * @param binPrefix   发卡 BIN 段
 * @param status      状态
 */
public record OrgVO(String orgNo, String orgName, String region, String country, String bic,
                    String baseCurrency, String binPrefix, String status) {
}