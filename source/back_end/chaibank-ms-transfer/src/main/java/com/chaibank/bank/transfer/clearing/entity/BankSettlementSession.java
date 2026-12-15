package com.chaibank.transfer.clearing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 清算场次：日间实时、日终批量、次日清算，每场有截止时间，关场时统计笔数与金额。 */
@TableName("bank_settlement_session")
@Getter
@Setter
@NoArgsConstructor
public class BankSettlementSession {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 场次号。 */
    private String sessionNo;

    /** 营业日。 */
    private LocalDate bizDate;

    /** DAYTIME / END_OF_DAY / NEXT_DAY。 */
    private String windowCode;

    /** 截止时间 HH:mm。 */
    private String cutTime;

    /** OPEN 收单中 / CLOSED 已关场。 */
    private String status;

    /** 关场时统计的报文笔数。 */
    private Integer msgCount;

    /** 关场时统计的报文金额（分）。 */
    private Long amountMinor;

    /** 开市时间。 */
    private LocalDateTime openedAt;

    /** 关市时间。 */
    private LocalDateTime closedAt;

    /** 关场操作人。 */
    private String closedBy;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}