package com.chaibank.common;

/** 银行侧枚举：账户类型、借贷方向、业务类型、出款状态、授权结果。 */
public final class Enums {

    private Enums() {
    }

    /** 账户类型。 */
    public enum AccountType {
        /** 人民币备付金户。 */
        PIA_CNY,
        /** 外汇备付金户。 */
        PIA_FX,
        /** 结算资金池。 */
        SETTLE_POOL,
        /** 自有营运户。 */
        OPERATING,
        /** 商户结算户。 */
        MERCHANT_SETTLE
    }

    /** 借贷方向。 */
    public enum Direction {
        CREDIT, DEBIT
    }

    /** 流水业务类型。 */
    public enum BizType {
        /** 开户期初。 */
        OPENING,
        /** 收单清算入账。 */
        ACQUIRING_SETTLE,
        /** 出款扣账。 */
        PAYOUT,
        /** 出款退汇入账。 */
        PAYOUT_RETURN,
        /** 内部划转。 */
        TRANSFER,
        /** 手续费。 */
        FEE,
        /** 柜面入金。 */
        DEPOSIT
    }

    /** 出款状态。 */
    public enum PayoutStatus {
        ACCEPTED, PROCESSING, SUCCESS, RETURNED
    }
}