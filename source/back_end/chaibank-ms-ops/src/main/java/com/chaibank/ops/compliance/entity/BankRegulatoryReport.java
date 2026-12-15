package com.chaibank.ops.compliance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 监管报送：大额按阈值自动生成，可疑人工登记。
 *
 * <p>状态 PENDING（待报）→ SUBMITTED（已报）→ ACCEPTED（监管受理），不做回退。
 */
@Data
@TableName("bank_regulatory_report")
public class BankRegulatoryReport {

    /** 雪花主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 报送编号。 */
    private String reportNo;

    /** LARGE 大额 / SUSPICIOUS 可疑。 */
    private String reportType;

    /** 营业日。 */
    private LocalDate bizDate;

    /** 来源类型 CLEARING / CARD_AUTH / MANUAL。 */
    private String refType;

    /** 来源单号。 */
    private String refNo;

    /** 本方账号。 */
    private String accountNo;

    /** 对手方。 */
    private String counterparty;

    /** 金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 触发阈值（分）。 */
    private Long thresholdMinor;

    /** PENDING / SUBMITTED / ACCEPTED。 */
    private String status;

    /** 报送时间。 */
    private LocalDateTime submittedAt;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}