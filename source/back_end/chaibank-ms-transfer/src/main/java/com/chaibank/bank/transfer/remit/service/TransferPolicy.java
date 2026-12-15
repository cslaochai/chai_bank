package com.chaibank.transfer.remit.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 转账策略：限额、免复核阈值、手续费与默认收款成员，全部可配。
 *
 * <p>金额单位一律为最小币种单位（分）。
 */
@Component
public class TransferPolicy {

    @Value("${chaibank.transfer.single-limit-minor:500000000}")
    private long singleLimitMinor;

    @Value("${chaibank.transfer.daily-limit-minor:2000000000}")
    private long dailyLimitMinor;

    @Value("${chaibank.transfer.approval-threshold-minor:5000000}")
    private long approvalThresholdMinor;

    @Value("${chaibank.transfer.fee-internal-minor:0}")
    private long feeInternalMinor;

    @Value("${chaibank.transfer.fee-domestic-minor:200}")
    private long feeDomesticMinor;

    @Value("${chaibank.transfer.fee-overseas-minor:5000}")
    private long feeOverseasMinor;

    @Value("${chaibank.transfer.default-receiver-domestic:BK_ICBC}")
    private String defaultReceiverDomestic;

    @Value("${chaibank.transfer.default-receiver-overseas:BK_HSBC}")
    private String defaultReceiverOverseas;

    @Value("${chaibank.transfer.sender-cny:CHAI_CN}")
    private String senderCny;

    @Value("${chaibank.transfer.sender-usd:CHAI_OS}")
    private String senderUsd;

    @Value("${chaibank.transfer.default-org:CHB-CN}")
    private String defaultOrg;

    /** 单笔上限（分）。 */
    public long singleLimit() {
        return singleLimitMinor;
    }

    /** 单日累计上限（分）。 */
    public long dailyLimit() {
        return dailyLimitMinor;
    }

    /** 免复核阈值（分）：达到即强制复核。 */
    public long approvalThreshold() {
        return approvalThresholdMinor;
    }

    /** 按类型取手续费。 */
    public long feeOf(com.chaibank.common.Enums.TransferType type) {
        return switch (type) {
            case INTERNAL -> feeInternalMinor;
            case DOMESTIC -> feeDomesticMinor;
            case OVERSEAS -> feeOverseasMinor;
        };
    }

    /** 跨行默认收款成员号。 */
    public String defaultReceiverDomestic() {
        return defaultReceiverDomestic;
    }

    /** 跨境默认收款成员号。 */
    public String defaultReceiverOverseas() {
        return defaultReceiverOverseas;
    }

    /** 人民币清算成员号（本行境内法人）。 */
    public String senderCny() {
        return senderCny;
    }

    /** 外币清算成员号（本行境外法人）。 */
    public String senderUsd() {
        return senderUsd;
    }

    /** 归口法人：收款人簿、账户归属未指定时用它。 */
    public String defaultOrg() {
        return defaultOrg;
    }

    /** 归口法人，空值回落到配置。 */
    public String orgOf(String orgNo) {
        return orgNo == null || orgNo.isBlank() ? defaultOrg : orgNo;
    }
}