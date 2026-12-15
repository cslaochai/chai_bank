package com.chaibank.acquiring.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 清算文件投递记录：文件生成了不代表送到，投递与回执分开记。
 *
 * <p>状态 PENDING（待投）→ SENT（已投）→ ACKED（对方回执）；失败置 FAILED，重投回 SENT 并累加次数。
 */
@Data
@TableName("bank_file_delivery")
public class BankFileDelivery {

    /** 雪花主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 投递编号。 */
    private String deliveryNo;

    /** 来源清算文件号。 */
    private String fileNo;

    /** VSS_CLEARING / STATEMENT / NETTING。 */
    private String fileType;

    /** 业务日期。 */
    private LocalDate bizDate;

    /** 法人。 */
    private String orgNo;

    /** 币种。 */
    private String currency;

    /** 文件名。 */
    private String fileName;

    /** 字节数。 */
    private Integer fileSize;

    /** 校验值。 */
    private String checksum;

    /** 投递通道，演示固定 SFTP。 */
    private String channel;

    /** PENDING / SENT / ACKED / FAILED。 */
    private String status;

    /** 重投次数。 */
    private Integer retryCount;

    /** 发送时间。 */
    private LocalDateTime sentAt;

    /** 回执时间。 */
    private LocalDateTime ackedAt;

    /** 备注或失败原因。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}