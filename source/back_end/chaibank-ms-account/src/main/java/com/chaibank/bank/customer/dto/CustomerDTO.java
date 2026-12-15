package com.chaibank.customer.dto;

/**
 * 客户建档 / 维护入参。
 *
 * @param customerNo    客户号，不传自动生成
 * @param customerName  客户名称
 * @param shortName     简称
 * @param customerType  对公 / 对私
 * @param certType      证件类型
 * @param certNo        证件号码
 * @param country       国别
 * @param industry      行业
 * @param legalPerson   法定代表人
 * @param contactName   联系人
 * @param contactPhone  联系电话
 * @param address       注册地址
 * @param riskLevel     风险等级
 * @param kycStatus     KYC 状态
 * @param kycExpireDate 尽调有效期至，yyyy-MM-dd
 * @param orgNo         归属法人
 * @param operator      经办
 * @param remark        备注
 */
public record CustomerDTO(
        String customerNo,
        String customerName,
        String shortName,
        String customerType,
        String certType,
        String certNo,
        String country,
        String industry,
        String legalPerson,
        String contactName,
        String contactPhone,
        String address,
        String riskLevel,
        String kycStatus,
        String kycExpireDate,
        String orgNo,
        String operator,
        String remark) {
}