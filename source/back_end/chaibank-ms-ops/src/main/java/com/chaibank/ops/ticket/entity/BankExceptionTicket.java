package com.chaibank.ops.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 差错工单：清算失败、退汇、拒付、对账不平这类需要人跟的单子。 */
@TableName("bank_exception_ticket")
@Getter
@Setter
@NoArgsConstructor
public class BankExceptionTicket {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 工单号。 */
    private String ticketNo;

    /** CLEARING / RETURN / CHARGEBACK / RECON / CARD / OTHER。 */
    private String category;

    /** 来源单据号。 */
    private String sourceRef;

    /** 标题。 */
    private String title;

    /** 描述。 */
    private String detail;

    /** 涉及金额（分）。 */
    private Long amountMinor;

    /** 币种。 */
    private String currency;

    /** 所属法人。 */
    private String orgNo;

    /** P1 / P2 / P3。 */
    private String priority;

    /** 答复时限（按优先级给）。 */
    private LocalDateTime dueAt;

    /** OPEN / PROCESSING / RESOLVED / CLOSED。 */
    private String status;

    /** 1 表示已超期升级。 */
    private Integer escalated;

    /** 处理人。 */
    private String assignee;

    /** 处理结论。 */
    private String resolution;

    /** 所属营业日。 */
    private LocalDate bizDate;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;

    /** 关闭时间。 */
    private LocalDateTime closedAt;
}