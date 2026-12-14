package com.chaibank.statement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 日终对账文件：一个法人一天一份，给收单方（ChaiPay）落盘勾对。
 *
 * <p>对账单是「人看的汇总」，对账文件是「机器对的文件」，两者不能互相替代：
 * 对账单只有期初期末与合计，勾对时无法定位到具体哪一笔没对上。
 */
@TableName("bank_recon_file")
@Getter
@Setter
@NoArgsConstructor
public class BankReconFile {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 文件号，RFC 前缀。 */
    private String fileNo;

    /** 法人号。 */
    private String orgNo;

    /** 业务日期。 */
    private LocalDate bizDate;

    /** 文件名，带日期与法人，便于按名归档。 */
    private String fileName;

    /** 明细笔数。 */
    private Integer lineCount = 0;

    /** 贷记合计（分）。 */
    private Long creditMinor = 0L;

    /** 借记合计（分）。 */
    private Long debitMinor = 0L;

    /** 文件校验值，明细合计与笔数参与计算，平台侧按同算法复核。 */
    private String checksum;

    /** 状态：GENERATED 已生成。 */
    private String status = "GENERATED";

    /** 生成时间。 */
    private LocalDateTime createdAt = LocalDateTime.now();
}