package com.chaibank.ops.businessdate.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 营业日：银行账务按营业日划分，日切后旧日记账封存不再受理。 */
@TableName("bank_business_date")
@Getter
@Setter
@NoArgsConstructor
public class BankBusinessDate {

    /** 主键。 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 营业日。 */
    private LocalDate bizDate;

    /** OPEN 营业中 / CUT 已日切。 */
    private String status;

    /** 上一营业日。 */
    private LocalDate prevDate;

    /** 开日时间。 */
    private LocalDateTime openedAt;

    /** 日切时间。 */
    private LocalDateTime cutAt;

    /** 日切操作人。 */
    private String cutBy;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}