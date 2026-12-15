package com.chaibank.common;

/**
 * 银行侧枚举：状态、类型、业务口径集中在这里。
 *
 * <p>库里落的是枚举名（varchar），含义只在枚举上维护一处；
 * 前端下拉与展示通过 {@code /api/bank/meta/dicts} 取，不再各页各写一份中文映射。
 */
public final class Enums {

    private Enums() {
    }

    /** 账户类型。 */
    public enum AccountType {
        /** 人民币备付金户。 */
        PIA_CNY("人民币备付金户"),
        /** 外汇备付金户。 */
        PIA_FX("外汇备付金户"),
        /** 结算资金池。 */
        SETTLE_POOL("结算资金池"),
        /** 自有营运户。 */
        OPERATING("营运户"),
        /** 商户结算户。 */
        MERCHANT_SETTLE("商户结算户"),
        /** 对公结算户。 */
        CORPORATE_SETTLE("对公结算户"),
        /** 对私结算户。 */
        PERSONAL_SETTLE("对私结算户");

        private final String label;

        AccountType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 是否对客可开账户（对公 / 对私结算户）。 */
        public boolean customerFacing() {
            return this == CORPORATE_SETTLE || this == PERSONAL_SETTLE;
        }
    }

    /** 借贷方向。 */
    public enum Direction {
        CREDIT("收入"),
        DEBIT("支出");

        private final String label;

        Direction(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 流水业务类型。 */
    public enum BizType {
        /** 开户期初。 */
        OPENING("期初余额"),
        /** 收单清算入账。 */
        ACQUIRING_SETTLE("收单清算入账"),
        /** 出款扣账。 */
        PAYOUT("出款"),
        /** 出款退汇入账。 */
        PAYOUT_RETURN("出款退汇"),
        /** 内部划转。 */
        TRANSFER("内部划转"),
        /** 手续费。 */
        FEE("手续费"),
        /** 柜面入金。 */
        DEPOSIT("柜面入金"),
        /** 清算付款腿。 */
        CLEARING_SEND("清算付款"),
        /** 清算收款腿。 */
        CLEARING_RECEIVE("清算收款"),
        /** 轧差净额结算。 */
        CLEARING_NET("轧差结算"),
        /** 退汇冲回。 */
        CLEARING_RETURN("退汇冲回"),
        /** 卡授权扣款。 */
        CARD_AUTH("卡授权扣款"),
        /** 卡请款。 */
        CARD_CAPTURE("卡请款"),
        /** 卡退款。 */
        CARD_REFUND("卡退款"),
        /** 卡充值。 */
        CARD_TOPUP("卡充值"),
        /** 拒付收单行出账。 */
        CARD_CHARGEBACK_DEBIT("拒付出账"),
        /** 拒付发卡行入账。 */
        CARD_CHARGEBACK_CREDIT("拒付入账"),
        /** 差错冲正红字。 */
        REVERSAL("冲正红字"),
        /** 结汇：外币换人民币。 */
        FX_SETTLE("结汇"),
        /** 购汇：人民币换外币。 */
        FX_PURCHASE("购汇"),
        /** 定期存入。 */
        TIME_DEPOSIT("定期存入"),
        /** 定期支取。 */
        TIME_DEPOSIT_RETURN("定期支取"),
        /** 存款利息。 */
        DEPOSIT_INTEREST("存款利息"),
        /** 贷款放款。 */
        LOAN_DRAW("贷款放款"),
        /** 贷款还本。 */
        LOAN_REPAY("贷款还本"),
        /** 贷款利息。 */
        LOAN_INTEREST("贷款利息");

        private final String label;

        BizType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 出款状态。 */
    public enum PayoutStatus {
        ACCEPTED("已受理"),
        PROCESSING("处理中"),
        SUCCESS("已成功"),
        RETURNED("已退汇");

        private final String label;

        PayoutStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** ISO 20022 报文类型。 */
    public enum MessageType {
        PACS_008("pacs.008", "客户汇款"),
        PACS_002("pacs.002", "支付状态回执"),
        CAMT_056("camt.056", "退汇申请"),
        CAMT_029("camt.029", "调查结果");

        private final String code;
        private final String label;

        MessageType(String code, String label) {
            this.code = code;
            this.label = label;
        }

        /** 报文类型码，如 pacs.008。 */
        public String code() {
            return code;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 按类型码找枚举，找不到返回 null。 */
        public static MessageType of(String code) {
            for (MessageType t : values()) {
                if (t.code.equals(code)) {
                    return t;
                }
            }
            return null;
        }
    }

    /** 清算报文状态。 */
    public enum ClearingStatus {
        PDNG("处理中"),
        ACSC("已清算"),
        RJCT("已拒绝");

        private final String label;

        ClearingStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 清算场次窗口。 */
    public enum SessionWindow {
        DAYTIME("日间实时", "16:30", "D"),
        END_OF_DAY("日终批量", "20:00", "E"),
        NEXT_DAY("次日场次", "23:59", "N");

        private final String label;
        private final String cutTime;
        private final String suffix;

        SessionWindow(String label, String cutTime, String suffix) {
            this.label = label;
            this.cutTime = cutTime;
            this.suffix = suffix;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 默认截止时间 hh:mm，可由配置覆盖。 */
        public String defaultCutTime() {
            return cutTime;
        }

        /** 场次号后缀。 */
        public String suffix() {
            return suffix;
        }

        /** 配置键后缀，如 daytime。 */
        public String configKey() {
            return name().toLowerCase();
        }
    }

    /** 清算文件投递状态。 */
    public enum DeliveryStatus {
        PENDING("待投"),
        SENT("已投"),
        ACKED("已回执"),
        FAILED("投递失败");

        private final String label;

        DeliveryStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 清算文件状态。 */
    public enum SettleFileStatus {
        GENERATED("已生成"),
        CREDITED("已入账"),
        SUPERSEDED("已被更正版取代");

        private final String label;

        SettleFileStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 卡品牌。 */
    public enum CardBrand {
        UNIONPAY("银联"),
        VISA("VISA");

        private final String label;

        CardBrand(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 监管报送类型。 */
    public enum ReportType {
        LARGE("大额交易"),
        SUSPICIOUS("可疑交易");

        private final String label;

        ReportType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 监管报送状态。 */
    public enum ReportStatus {
        PENDING("待报送"),
        SUBMITTED("已报送"),
        ACCEPTED("监管已受理");

        private final String label;

        ReportStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 拒付阶段。 */
    public enum ChargebackStage {
        FIRST("首次拒付"),
        REPRESENTMENT("收单行申驳"),
        ARBITRATION("仲裁");

        private final String label;

        ChargebackStage(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 拒付状态。 */
    public enum ChargebackStatus {
        INITIATED("待收单行答复"),
        ACCEPTED("拒付成立"),
        REJECTED("已申驳"),
        ARBITRATED("仲裁成立"),
        CLOSED("已关闭");

        private final String label;

        ChargebackStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 差错工单状态。 */
    public enum TicketStatus {
        OPEN("待处理"),
        PROCESSING("处理中"),
        RESOLVED("已解决"),
        CLOSED("已关闭");

        private final String label;

        TicketStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 工单优先级：时限由配置给，默认 P1 2h、P2 8h、P3 24h。 */
    public enum TicketPriority {
        P1("紧急", 2),
        P2("高", 8),
        P3("普通", 24);

        private final String label;
        private final int defaultSlaHours;

        TicketPriority(String label, int defaultSlaHours) {
            this.label = label;
            this.defaultSlaHours = defaultSlaHours;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 默认答复时限（小时），可被配置覆盖。 */
        public int defaultSlaHours() {
            return defaultSlaHours;
        }
    }
    /** 授权结果。 */
    public enum AuthResult {
        APPROVED("批准"),
        DECLINED("拒绝"),
        THREE_DS("转 3DS 验证"),
        VOIDED("已撤销");

        private final String label;

        AuthResult(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 卡片状态。 */
    public enum CardStatus {
        ACTIVE("正常"),
        FROZEN("冻结"),
        CLOSED("销户");

        private final String label;

        CardStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 授权类型。 */
    public enum AuthType {
        AUTH("消费授权"),
        PRE_AUTH("预授权"),
        CAPTURE("请款"),
        REFUND("退款"),
        TOPUP("充值");

        private final String label;

        AuthType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 转账类型：决定收款方落到行内账户还是走清算报文。 */
    public enum TransferType {
        /** 行内转账，两腿实时记账。 */
        INTERNAL("行内转账"),
        /** 跨行转账，走人民币清算报文。 */
        DOMESTIC("跨行转账"),
        /** 跨境汇款，走外币清算报文。 */
        OVERSEAS("跨境汇款");

        private final String label;

        TransferType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /**
         * 按名字取，取不到抛业务异常。
         *
         * @param value 类型名
         * @return 类型
         */
        public static TransferType of(String value) {
            for (TransferType t : values()) {
                if (t.name().equalsIgnoreCase(value)) {
                    return t;
                }
            }
            throw new com.chaibank.common.BizException("不支持的转账类型：" + value);
        }
    }

    /** 转账指令状态：录入即待复核，复核通过后才执行。 */
    public enum TransferStatus {
        /** 待复核。 */
        PENDING_APPROVAL("待复核"),
        /** 复核通过，执行中。 */
        APPROVED("已复核"),
        /** 已提交清算，等对方回执。 */
        PROCESSING("处理中"),
        /** 已完成。 */
        SUCCESS("已成功"),
        /** 复核退回。 */
        REJECTED("已退回"),
        /** 录入人撤销。 */
        CANCELLED("已撤销");

        private final String label;

        TransferStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 复核动作，落留痕表。 */
    public enum ApprovalAction {
        SUBMIT("提交复核"),
        APPROVE("复核通过"),
        REJECT("复核退回"),
        CANCEL("撤销"),
        AUTO_PASS("小额免复核");

        private final String label;

        ApprovalAction(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 收款人类型。 */
    public enum PayeeType {
        PERSONAL("个人"),
        CORPORATE("企业"),
        INTERNAL("行内账户");

        private final String label;

        PayeeType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 收款人状态。 */
    public enum PayeeStatus {
        ACTIVE("启用"),
        DISABLED("停用");

        private final String label;

        PayeeStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 批量代发批次类型。 */
    public enum BatchType {
        PAYROLL("代发工资"),
        PAYOUT("批量付款"),
        REFUND("批量退款");

        private final String label;

        BatchType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 按码取值，非法直接报错。 */
        public static BatchType of(String code) {
            if (code == null) {
                throw new com.chaibank.common.BizException("请选择批次类型");
            }
            for (BatchType t : values()) {
                if (t.name().equalsIgnoreCase(code)) {
                    return t;
                }
            }
            throw new com.chaibank.common.BizException("不支持的批次类型：" + code);
        }
    }

    /** 批量代发批次状态。 */
    public enum BatchStatus {
        VALIDATED("已校验"),
        PENDING_APPROVAL("待复核"),
        PROCESSING("执行中"),
        DONE("全部成功"),
        PARTIAL_FAILED("部分失败"),
        FAILED("全部失败"),
        REJECTED("已退回"),
        CANCELLED("已撤销");

        private final String label;

        BatchStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 批量代发明细状态。 */
    public enum BatchItemStatus {
        PENDING("待执行"),
        SUCCESS("成功"),
        FAILED("失败");

        private final String label;

        BatchItemStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 操作员角色：制单只管录，复核才能放款。 */
    public enum OperatorRole {
        MAKER("制单员"),
        CHECKER("复核员"),
        ADMIN("管理员");

        private final String label;

        OperatorRole(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 能不能录入单据。 */
        public boolean canSubmit() {
            return this == MAKER || this == ADMIN;
        }

        /** 能不能复核放款。 */
        public boolean canApprove() {
            return this == CHECKER || this == ADMIN;
        }

        /** 按码取值，非法直接报错。 */
        public static OperatorRole of(String code) {
            if (code == null || code.isBlank()) {
                throw new com.chaibank.common.BizException("请选择操作员角色");
            }
            for (OperatorRole r : values()) {
                if (r.name().equalsIgnoreCase(code)) {
                    return r;
                }
            }
            throw new com.chaibank.common.BizException("不支持的操作员角色：" + code);
        }
    }

    /** 操作员状态。 */
    public enum OperatorStatus {
        ACTIVE("正常"),
        DISABLED("停用"),
        LOCKED("锁定");

        private final String label;

        OperatorStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 按码取值。 */
        public static OperatorStatus of(String code) {
            if (code == null || code.isBlank()) {
                throw new com.chaibank.common.BizException("请选择操作员状态");
            }
            for (OperatorStatus s : values()) {
                if (s.name().equalsIgnoreCase(code)) {
                    return s;
                }
            }
            throw new com.chaibank.common.BizException("不支持的操作员状态：" + code);
        }
    }
    /** 账户状态。 */
    public enum AccountStatus {
        ACTIVE("正常"),
        FROZEN("冻结"),
        CLOSED("销户");

        private final String label;

        AccountStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 冻结类型。 */
    public enum FreezeType {
        FULL("全额冻结"),
        PARTIAL("部分冻结"),
        STOP_PAY("止付");

        private final String label;

        FreezeType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 按码取值，非法直接报错。 */
        public static FreezeType of(String code) {
            if (code == null || code.isBlank()) {
                throw new com.chaibank.common.BizException("请选择冻结类型");
            }
            for (FreezeType t : values()) {
                if (t.name().equalsIgnoreCase(code)) {
                    return t;
                }
            }
            throw new com.chaibank.common.BizException("不支持的冻结类型：" + code);
        }
    }

    /** 冻结登记状态。 */
    public enum FreezeStatus {
        ACTIVE("冻结中"),
        RELEASED("已解冻"),
        EXPIRED("已到期");

        private final String label;

        FreezeStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 冻结原因码。 */
    public enum FreezeReason {
        JUDICIAL("司法冻结"),
        RISK("风控冻结"),
        ANOMALY("账户异常"),
        CUSTOMER("客户申请"),
        ARREAR("欠费止付");

        private final String label;

        FreezeReason(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 按码取值，非法直接报错。 */
        public static FreezeReason of(String code) {
            if (code == null || code.isBlank()) {
                throw new com.chaibank.common.BizException("请选择冻结原因");
            }
            for (FreezeReason r : values()) {
                if (r.name().equalsIgnoreCase(code)) {
                    return r;
                }
            }
            throw new com.chaibank.common.BizException("不支持的冻结原因：" + code);
        }
    }

    /** 结售汇方向。 */
    public enum FxDealType {
        /** 客户把手里的外币卖给银行，换人民币。 */
        SETTLE("结汇", true),
        /** 客户用人民币向银行买外币。 */
        PURCHASE("购汇", false);

        private final String label;
        private final boolean fxIn;

        FxDealType(String label, boolean fxIn) {
            this.label = label;
            this.fxIn = fxIn;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }

        /** 外币是客户付出（true）还是收入（false）。 */
        public boolean fxPaidByCustomer() {
            return fxIn;
        }

        /** 按码取值，非法直接报错。 */
        public static FxDealType of(String code) {
            if (code == null || code.isBlank()) {
                throw new com.chaibank.common.BizException("请选择结汇或购汇");
            }
            for (FxDealType t : values()) {
                if (t.name().equalsIgnoreCase(code)) {
                    return t;
                }
            }
            throw new com.chaibank.common.BizException("不支持的结售汇方向：" + code);
        }
    }

    /** 结售汇成交状态。 */
    public enum FxDealStatus {
        DONE("已成交"),
        REVERSED("已冲正");

        private final String label;

        FxDealStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 牌价来源。 */
    public enum FxRateSource {
        CHB("行内挂牌"),
        SIM("行情仿真");

        private final String label;

        FxRateSource(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 定期存单状态。 */
    public enum TimeDepositStatus {
        ACTIVE("存续"),
        MATURED("已到期"),
        WITHDRAWN("已支取");

        private final String label;

        TimeDepositStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 授信状态。 */
    public enum CreditStatus {
        ACTIVE("生效"),
        FROZEN("冻结"),
        CLOSED("结清关闭");

        private final String label;

        CreditStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 还款方式。 */
    public enum RepayMethod {
        EQUAL_INSTALLMENT("等额本息"),
        EQUAL_PRINCIPAL("等额本金"),
        INTEREST_ONLY("按月付息到期还本");

        private final String label;

        RepayMethod(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 贷款借据状态。 */
    public enum LoanStatus {
        ACTIVE("在贷"),
        OVERDUE("逾期"),
        REPAID("已结清");

        private final String label;

        LoanStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 客户类型。 */
    public enum CustomerType {
        ENTERPRISE("对公"),
        INDIVIDUAL("对私");

        private final String label;

        CustomerType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 证件类型。 */
    public enum CertType {
        USCC("统一社会信用代码"),
        ID_CARD("身份证"),
        PASSPORT("护照");

        private final String label;

        CertType(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 客户风险等级。 */
    public enum RiskLevel {
        LOW("低"),
        MEDIUM("中"),
        HIGH("高");

        private final String label;

        RiskLevel(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** KYC 状态。 */
    public enum KycStatus {
        PENDING("待补"),
        PASSED("已通过"),
        EXPIRED("已过期");

        private final String label;

        KycStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 客户状态。 */
    public enum CustomerStatus {
        ACTIVE("正常"),
        FROZEN("冻结"),
        CLOSED("销户");

        private final String label;

        CustomerStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 活期计息状态。 */
    public enum AccrualStatus {
        /** 已计提，尚未入账。 */
        ACCRUED("已计提"),
        /** 已结息，利息已入账。 */
        SETTLED("已结息");

        private final String label;

        AccrualStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 利率状态。 */
    public enum RateStatus {
        ACTIVE("生效"),
        CLOSED("停用");

        private final String label;

        RateStatus(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }

    /** 利率来源：先看账户协议，没有协议才回到币种挂牌。 */
    public enum RateSource {
        AGREEMENT("账户协议"),
        LISTED("币种挂牌");

        private final String label;

        RateSource(String label) {
            this.label = label;
        }

        /** 中文名。 */
        public String label() {
            return label;
        }
    }
}