package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 卡组织清算文件（VSS 口径）：一天一批，按币种各一份。
 *
 * <p>与对账文件的分工：清算文件由卡组织下发、决定「该给收单行多少钱」；对账文件由银行自己出、
 * 用来核对「钱到底到没到」。清算文件的合计进备付金，对账文件用来查差异。
 */
@TableName("bank_settle_file")
@Getter
@Setter
@NoArgsConstructor
public class BankSettleFile {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 文件号，VSS 前缀。 */
    private String fileNo;

    /** 法人号。 */
    private String orgNo;

    /** 业务日期。 */
    private LocalDate bizDate;

    /** 卡品牌：VISA / UNIONPAY。 */
    private String cardBrand;

    /** 批次号。 */
    private String batchNo;

    /** 币种。 */
    private String currency;

    /** 明细笔数。 */
    private Integer recordCount = 0;

    /** 贷记合计（分）。 */
    private Long creditMinor = 0L;

    /** 借记合计（分），退款与冲正记为借记。 */
    private Long debitMinor = 0L;

    /** 净额（分）= 贷记 - 借记。 */
    private Long netMinor = 0L;

    /** 文件校验值，头尾与明细参与计算。 */
    private String checksum;

    /** 文件全文，定长顺序文件。 */
    private String content;

    /** 文件版本：1 原始，2 及以上为当日更正重出。 */
    private Integer revision = 1;

    /** 状态：GENERATED 已生成 / CREDITED 已入账 / SUPERSEDED 被后出更正版取代。 */
    private String status = "GENERATED";

    /** 生成时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}