package com.chaibank.transfer.batch.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 批量代发录入入参。
 *
 * @param batchNo        批次号，可空，空则系统生成
 * @param payerAccountNo 付款账号
 * @param batchType      PAYROLL / PAYOUT / REFUND
 * @param purpose        用途，会带到每笔明细
 * @param remark         备注
 * @param maker          录入人
 * @param items          明细
 */
public record BatchPaymentDTO(
        String batchNo,
        @NotBlank(message = "请指定付款账号") String payerAccountNo,
        @NotBlank(message = "请选择批次类型") String batchType,
        String purpose,
        String remark,
        @NotBlank(message = "请提供录入人") String maker,
        @NotEmpty(message = "明细不能为空") List<BatchItemDTO> items) {
}