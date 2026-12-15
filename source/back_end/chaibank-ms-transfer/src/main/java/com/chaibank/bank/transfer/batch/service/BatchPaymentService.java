package com.chaibank.transfer.batch.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.transfer.batch.dto.BatchItemDTO;
import com.chaibank.transfer.batch.dto.BatchParseDTO;
import com.chaibank.transfer.batch.dto.BatchParseRow;
import com.chaibank.transfer.batch.dto.BatchPaymentDTO;
import com.chaibank.transfer.batch.entity.BankBatchPayment;
import com.chaibank.transfer.batch.entity.BankBatchPaymentItem;
import com.chaibank.transfer.batch.repository.BankBatchPaymentItemRepository;
import com.chaibank.transfer.batch.repository.BankBatchPaymentRepository;
import com.chaibank.transfer.remit.dto.TransferDTO;
import com.chaibank.transfer.remit.entity.BankTransferOrder;
import com.chaibank.transfer.remit.service.TransferPolicy;
import com.chaibank.transfer.remit.service.TransferService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 批量代发：一批明细只审一次，审完逐笔执行、逐笔回写结果。
 *
 * <p>每笔明细落的还是转账指令，所以记账、报文、限额口径与单笔转账完全一致，
 * 只是复核动作提到批次层——批内金额小、笔数多，逐笔复核不现实。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BatchPaymentService {

    private final BankBatchPaymentRepository batches;
    private final BankBatchPaymentItemRepository items;
    private final BankAccountRepository accounts;
    private final TransferService transfers;
    private final BatchItemExecutor itemExecutor;
    private final TransferPolicy transferPolicy;
    private final BatchPolicy policy;
    private final com.chaibank.operator.service.OperatorService operatorService;
    private final com.chaibank.account.service.AccountFreezeService freezeService;
    private final com.chaibank.account.service.AccountLimitService accountLimits;

    /**
     * 录入批次：校验明细、算合计，达阈值转待复核。
     *
     * @param dto 入参
     * @return 批次
     */
    @Transactional
    public BankBatchPayment create(BatchPaymentDTO dto) {
        if (dto.batchNo() != null && !dto.batchNo().isBlank()) {
            var existing = batches.findByNo(dto.batchNo());
            if (existing.isPresent()) {
                log.info("批次重复提交，按幂等返回：{}", dto.batchNo());
                return existing.get();
            }
        }
        Enums.BatchType type = Enums.BatchType.of(dto.batchType());
        BankAccount payer = accounts.findByAccountNo(dto.payerAccountNo())
                .orElseThrow(() -> new BizException("付款账户不存在：" + dto.payerAccountNo()));
        if (!"ACTIVE".equals(payer.getStatus())) {
            throw new BizException("付款账户状态不可代发：" + payer.getStatus());
        }
        freezeService.assertPayable(payer.getAccountNo());
        // 账户限额：逐笔看单笔上限，整批合计看当日剩余
        accountLimits.checkBatch(payer.getAccountNo(),
                dto.items().stream().map(BatchItemDTO::amountMinor).toList());
        // 录入人权限与账户授权先过一遍，再谈明细
        com.chaibank.operator.entity.BankOperator maker =
                operatorService.assertMaker(dto.maker(), payer.getAccountNo());
        List<BatchItemDTO> rows = dto.items();
        if (rows.size() > policy.maxItems()) {
            throw new BizException("单批明细不能超过 " + policy.maxItems() + " 条，当前 " + rows.size() + " 条");
        }
        long total = 0;
        int seq = 0;
        List<BankBatchPaymentItem> toSave = new ArrayList<>();
        for (BatchItemDTO row : rows) {
            seq++;
            if (row.amountMinor() <= 0) {
                throw new BizException("第 " + seq + " 行金额必须大于 0");
            }
            if (row.amountMinor() > policy.singleItemLimit()) {
                throw new BizException("第 " + seq + " 行超过单笔上限 " + policy.singleItemLimit() / 100.0 + " 元");
            }
            total += row.amountMinor();
            BankBatchPaymentItem item = new BankBatchPaymentItem();
            item.setSeqNo(seq);
            item.setPayeeName(row.payeeName());
            item.setPayeeAccountNo(row.payeeAccountNo());
            item.setPayeeBank(row.payeeBank());
            item.setPayeeBankCode(row.payeeBankCode());
            item.setAmountMinor(row.amountMinor());
            item.setStatus(Enums.BatchItemStatus.PENDING.name());
            item.setCreatedAt(LocalDateTime.now());
            toSave.add(item);
        }
        if (total > policy.totalLimit()) {
            throw new BizException("整批合计超过上限 " + policy.totalLimit() / 100.0 + " 元");
        }
        operatorService.assertWithinLimit(maker, total,
                batches.sumAcceptedByMakerOfDay(dto.maker(), LocalDate.now().atStartOfDay()));

        BankBatchPayment batch = new BankBatchPayment();
        batch.setBatchNo(dto.batchNo() == null || dto.batchNo().isBlank() ? IdGen.next("BAT") : dto.batchNo());
        batch.setOrgNo(payer.getOrgNo());
        batch.setPayerAccountNo(payer.getAccountNo());
        batch.setBatchType(type.name());
        batch.setTotalCount(rows.size());
        batch.setSuccessCount(0);
        batch.setFailCount(0);
        batch.setTotalAmountMinor(total);
        batch.setCurrency(payer.getCurrency());
        batch.setMaker(dto.maker());
        batch.setPurpose(dto.purpose());
        batch.setRemark(dto.remark());
        batch.setCreatedAt(LocalDateTime.now());
        batch.setUpdatedAt(LocalDateTime.now());
        boolean needApproval = total >= transferPolicy.approvalThreshold();
        batch.setStatus(needApproval
                ? Enums.BatchStatus.PENDING_APPROVAL.name() : Enums.BatchStatus.VALIDATED.name());
        batches.save(batch);

        for (BankBatchPaymentItem item : toSave) {
            item.setBatchNo(batch.getBatchNo());
            items.save(item);
        }
        log.info("批量代发录入 {} {} 共 {} 笔 {} 元，状态 {}", batch.getBatchNo(), type,
                rows.size(), total / 100.0, batch.getStatus());

        if (!needApproval) {
            execute(batch, dto.maker());
        }
        return batch;
    }

    /** 复核通过并执行，复核人不能是录入人。 */
    @Transactional
    public BankBatchPayment approve(String batchNo, String checker, String comment) {
        BankBatchPayment batch = require(batchNo);
        if (!Enums.BatchStatus.PENDING_APPROVAL.name().equals(batch.getStatus())) {
            throw new BizException("该批次不是待复核状态：" + batch.getStatus());
        }
        if (checker == null || checker.isBlank()) {
            throw new BizException("请提供复核人");
        }
        if (checker.equals(batch.getMaker())) {
            throw new BizException("复核人不能与录入人相同，请换人复核");
        }
        operatorService.assertChecker(checker, batch.getMaker());
        batch.setChecker(checker);
        batch.setCheckedAt(LocalDateTime.now());
        batch.setUpdatedAt(LocalDateTime.now());
        batches.updateById(batch);
        execute(batch, checker);
        return batch;
    }

    /** 退回整批，一笔都不执行。 */
    @Transactional
    public BankBatchPayment reject(String batchNo, String checker, String reason) {
        BankBatchPayment batch = require(batchNo);
        if (!Enums.BatchStatus.PENDING_APPROVAL.name().equals(batch.getStatus())) {
            throw new BizException("该批次不是待复核状态：" + batch.getStatus());
        }
        if (checker == null || checker.isBlank()) {
            throw new BizException("请提供复核人");
        }
        if (checker.equals(batch.getMaker())) {
            throw new BizException("复核人不能与录入人相同，请换人复核");
        }
        if (reason == null || reason.isBlank()) {
            throw new BizException("退回必须写原因");
        }
        operatorService.assertChecker(checker, batch.getMaker());
        batch.setStatus(Enums.BatchStatus.REJECTED.name());
        batch.setChecker(checker);
        batch.setCheckedAt(LocalDateTime.now());
        batch.setRejectReason(reason);
        batch.setUpdatedAt(LocalDateTime.now());
        batches.updateById(batch);
        return batch;
    }

    /** 撤销：只有录入人能撤，且批次还没执行。 */
    @Transactional
    public BankBatchPayment cancel(String batchNo, String operator, String reason) {
        BankBatchPayment batch = require(batchNo);
        if (!Enums.BatchStatus.PENDING_APPROVAL.name().equals(batch.getStatus())
                && !Enums.BatchStatus.VALIDATED.name().equals(batch.getStatus())) {
            throw new BizException("该批次已执行，不能撤销：" + batch.getStatus());
        }
        if (!operator.equals(batch.getMaker())) {
            throw new BizException("只有录入人可以撤销，录入人 " + batch.getMaker());
        }
        batch.setStatus(Enums.BatchStatus.CANCELLED.name());
        batch.setRejectReason(reason);
        batch.setUpdatedAt(LocalDateTime.now());
        batches.updateById(batch);
        return batch;
    }

    /** 分页。 */
    public IPage<BankBatchPayment> page(String status, String batchType, int page, int size) {
        return batches.page(status, batchType, page, size);
    }

    /** 按批次号取。 */
    public BankBatchPayment require(String batchNo) {
        return batches.findByNo(batchNo).orElseThrow(() -> new BizException("批次不存在：" + batchNo));
    }

    /** 明细列表。 */
    public List<BankBatchPaymentItem> items(String batchNo) {
        return items.listByBatch(batchNo);
    }

    /** 待复核批次。 */
    public List<BankBatchPayment> pending(int limit) {
        return batches.listPending(limit);
    }

    /** 概览。 */
    public Map<String, Object> summary() {
        LocalDateTime from = LocalDate.now().atStartOfDay();
        List<BankBatchPayment> today = batches.list(Wrappers.<BankBatchPayment>lambdaQuery()
                .ge(BankBatchPayment::getCreatedAt, from));
        long todayAmount = today.stream()
                .filter(b -> !Enums.BatchStatus.REJECTED.name().equals(b.getStatus())
                        && !Enums.BatchStatus.CANCELLED.name().equals(b.getStatus()))
                .mapToLong(b -> b.getTotalAmountMinor() == null ? 0L : b.getTotalAmountMinor()).sum();
        long todayItems = today.stream().mapToLong(b -> b.getTotalCount() == null ? 0 : b.getTotalCount()).sum();
        long failedItems = batches.list(Wrappers.<BankBatchPayment>lambdaQuery()
                        .ge(BankBatchPayment::getCreatedAt, from)).stream()
                .mapToLong(b -> b.getFailCount() == null ? 0 : b.getFailCount()).sum();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("todayBatchCount", today.size());
        result.put("todayItemCount", todayItems);
        result.put("todayAmountMinor", todayAmount);
        result.put("todayFailItemCount", failedItems);
        result.put("pendingCount", batches.listPending(500).size());
        result.put("statusCount", batches.list(Wrappers.<BankBatchPayment>lambdaQuery()).stream()
                .collect(java.util.stream.Collectors.groupingBy(BankBatchPayment::getStatus,
                        java.util.stream.Collectors.counting())));
        return result;
    }

    /**
     * 解析粘贴的明细文本：每行「户名,账号,开户行,金额」，逗号/制表符/空格都认，金额按元。
     *
     * @param dto 文本
     * @return 逐行结果，含校验结论
     */
    public List<BatchParseRow> parse(BatchParseDTO dto) {
        List<BatchParseRow> rows = new ArrayList<>();
        if (dto == null || dto.text() == null || dto.text().isBlank()) {
            return rows;
        }
        String[] lines = dto.text().split("\\r?\\n");
        int rowNo = 0;
        for (String line : lines) {
            String raw = line.trim();
            if (raw.isEmpty()) {
                continue;
            }
            rowNo++;
            String[] cells = raw.split("[,，\\t]+");
            if (cells.length == 1) {
                cells = raw.split("\\s{1,}");
            }
            if (rowNo == 1 && raw.contains("户名") && raw.contains("账号")) {
                rowNo--;
                continue;
            }
            if (cells.length < 3) {
                rows.add(new BatchParseRow(rowNo, raw, null, null, null, 0L, false,
                        "字段不足，至少要有户名、账号、金额"));
                continue;
            }
            String name = cells[0].trim();
            String account = cells[1].trim();
            String bank = cells.length >= 4 ? cells[2].trim() : null;
            String amountText = cells[cells.length - 1].trim();
            long amount;
            try {
                amount = new BigDecimal(amountText.replace(",", "")).movePointRight(2).longValueExact();
            } catch (RuntimeException e) {
                rows.add(new BatchParseRow(rowNo, raw, name, account, bank, 0L, false,
                        "金额不是合法数字：" + amountText));
                continue;
            }
            String reason = null;
            if (name.isEmpty()) {
                reason = "收款户名为空";
            } else if (!account.matches("\\d{8,32}")) {
                reason = "收款账号必须是 8~32 位数字";
            } else if (amount <= 0) {
                reason = "金额必须大于 0";
            } else if (amount > policy.singleItemLimit()) {
                reason = "超过单笔上限 " + policy.singleItemLimit() / 100.0 + " 元";
            }
            rows.add(new BatchParseRow(rowNo, raw, name, account, bank, amount, reason == null, reason));
        }
        if (rows.size() > policy.maxItems()) {
            throw new BizException("单批明细不能超过 " + policy.maxItems() + " 条");
        }
        return rows;
    }

    /** 回执 CSV：批次头 + 每笔明细，失败笔带原因。 */
    public String receiptCsv(String batchNo) {
        BankBatchPayment batch = require(batchNo);
        List<BankBatchPaymentItem> rows = items.listByBatch(batchNo);
        StringBuilder sb = new StringBuilder();
        sb.append("批次号,").append(batch.getBatchNo())
                .append(",类型,").append(Enums.BatchType.of(batch.getBatchType()).label())
                .append(",状态,").append(batch.getStatus()).append('\n');
        sb.append("付款账号,").append(batch.getPayerAccountNo())
                .append(",币种,").append(batch.getCurrency())
                .append(",合计,").append(batch.getTotalAmountMinor() / 100.0)
                .append(",成功,").append(batch.getSuccessCount())
                .append(",失败,").append(batch.getFailCount()).append('\n');
        sb.append("序号,收款户名,收款账号,收款行,金额,状态,转账指令号,失败原因\n");
        for (BankBatchPaymentItem row : rows) {
            sb.append(row.getSeqNo()).append(',')
                    .append(csv(row.getPayeeName())).append(',')
                    .append(row.getPayeeAccountNo()).append(',')
                    .append(csv(row.getPayeeBank())).append(',')
                    .append(row.getAmountMinor() / 100.0).append(',')
                    .append(row.getStatus()).append(',')
                    .append(row.getTransferNo() == null ? "" : row.getTransferNo()).append(',')
                    .append(csv(row.getFailReason())).append('\n');
        }
        return sb.toString();
    }

    // ---------- 内部 ----------

    /** 逐笔执行：每笔都走转账域，失败只影响这一行，不整批回滚。 */
    private void execute(BankBatchPayment batch, String checker) {
        batch.setStatus(Enums.BatchStatus.PROCESSING.name());
        batch.setUpdatedAt(LocalDateTime.now());
        batches.updateById(batch);

        List<BankBatchPaymentItem> rows = items.listByBatch(batch.getBatchNo());
        int ok = 0;
        int fail = 0;
        for (BankBatchPaymentItem row : rows) {
            try {
                Enums.TransferType type = typeOf(row, batch.getCurrency());
                TransferDTO dto = new TransferDTO(null, batch.getPayerAccountNo(), type.name(),
                        row.getPayeeName(), row.getPayeeAccountNo(), row.getPayeeBank(),
                        row.getPayeeBankCode(), row.getAmountMinor(), batch.getCurrency(),
                        batch.getPurpose() == null ? "批量代发" : batch.getPurpose(),
                        batch.getMaker(), "批次 " + batch.getBatchNo() + " 第 " + row.getSeqNo() + " 笔");
                BankTransferOrder order = itemExecutor.run(dto, checker);
                row.setTransferNo(order.getTransferNo());
                if (Enums.TransferStatus.SUCCESS.name().equals(order.getStatus())) {
                    row.setStatus(Enums.BatchItemStatus.SUCCESS.name());
                    ok++;
                } else {
                    row.setStatus(Enums.BatchItemStatus.FAILED.name());
                    row.setFailReason("指令状态 " + order.getStatus());
                    fail++;
                }
            } catch (Exception e) {
                row.setStatus(Enums.BatchItemStatus.FAILED.name());
                row.setFailReason(e.getMessage());
                fail++;
            }
            items.updateById(row);
        }
        batch.setSuccessCount(ok);
        batch.setFailCount(fail);
        batch.setStatus(fail == 0 ? Enums.BatchStatus.DONE.name()
                : ok == 0 ? Enums.BatchStatus.FAILED.name() : Enums.BatchStatus.PARTIAL_FAILED.name());
        batch.setUpdatedAt(LocalDateTime.now());
        batches.updateById(batch);
        log.info("批量代发执行完成 {} 成功 {} 失败 {}，状态 {}", batch.getBatchNo(), ok, fail, batch.getStatus());
    }

    /** 收款账户在本行且币种一致算行内，其余按币种分跨行或跨境。 */
    private Enums.TransferType typeOf(BankBatchPaymentItem row, String currency) {
        BankAccount payee = accounts.findByAccountNo(row.getPayeeAccountNo()).orElse(null);
        if (payee != null && currency.equals(payee.getCurrency())) {
            return Enums.TransferType.INTERNAL;
        }
        return "CNY".equals(currency) ? Enums.TransferType.DOMESTIC : Enums.TransferType.OVERSEAS;
    }

    /** CSV 字段转义。 */
    private String csv(String value) {
        if (value == null) {
            return "";
        }
        return value.contains(",") ? "\"" + value.replace("\"", "\"\"") + "\"" : value;
    }
}