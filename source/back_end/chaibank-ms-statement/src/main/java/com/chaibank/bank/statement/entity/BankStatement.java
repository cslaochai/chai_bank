package com.chaibank.statement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 日终对账单：期初 + 收入 - 支出 = 期末，与流水逐笔可核。 */
@TableName("bank_statement")
@Getter
@Setter
@NoArgsConstructor
public class BankStatement {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 对账单号。 */
    private String statementNo;

    /** 账号。 */
    private String accountNo;

    /** 对账日期。 */
    private LocalDate statementDate;

    /** 期初余额（分）。 */
    private Long openingMinor;

    /** 当日收入合计（分）。 */
    private Long creditMinor;

    /** 当日支出合计（分）。 */
    private Long debitMinor;

    /** 期末余额（分）。 */
    private Long closingMinor;

    /** 笔数。 */
    private Integer txnCount;

    /** 状态：GENERATED / CONFIRMED。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}