package com.csb.bank.transfer.netting.service;

import com.csb.bank.common.BizException;
import com.csb.bank.common.IdGen;
import com.csb.bank.transfer.clearing.entity.BankClearingMessage;
import com.csb.bank.transfer.clearing.entity.BankParticipant;
import com.csb.bank.transfer.clearing.repository.BankClearingMessageRepository;
import com.csb.bank.transfer.clearing.repository.BankParticipantRepository;
import com.csb.bank.transfer.netting.entity.BankNettingBatch;
import com.csb.bank.transfer.netting.entity.BankNettingItem;
import com.csb.bank.transfer.netting.repository.BankNettingBatchRepository;
import com.csb.bank.transfer.netting.repository.BankNettingItemRepository;
import com.csb.bank.transfer.netting.vo.NettingRunVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 多边净额轧差：把当日已清算的 pacs.008 按成员机构拆成应付/应收，再压成一个净额。
 *
 * <p>真实清算所日终就是这么做的：日间逐笔全额记账，日终按成员轧差，只对差额做实际资金结算。
 * 这里保留了三个必须成立的性质：逐笔入池、成员净额可复核、全体净额之和为零。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NettingService {

    private final BankClearingMessageRepository messages;
    private final BankParticipantRepository participants;
    private final BankNettingBatchRepository batches;
    private final BankNettingItemRepository items;

    /** 最近批次。 */
    public List<BankNettingBatch> latest(int limit) {
        return batches.latest(Math.min(Math.max(limit, 1), 100));
    }

    /** 批次详情。 */
    public BankNettingBatch require(String batchNo) {
        return batches.findByNo(batchNo).orElseThrow(() -> new BizException("轧差批次不存在：" + batchNo));
    }

    /** 批次下的成员净额。 */
    public List<BankNettingItem> itemsOf(String batchNo) {
        return items.listByBatch(batchNo);
    }

    /**
     * 跑一次日终轧差。
     *
     * @param currency 币种
     * @param bizDate  清算日，为空取当天
     * @return 批次、成员净额与平衡校验结果
     */
    @Transactional
    public NettingRunVO run(String currency, LocalDate bizDate) {
        String ccy = currency == null || currency.isBlank() ? "CNY" : currency.toUpperCase();
        LocalDate date = bizDate == null ? LocalDate.now() : bizDate;
        List<BankClearingMessage> pool = messages.listCleared(date, ccy);
        if (pool.isEmpty()) {
            throw new BizException(date + " " + ccy + " 没有已清算的跨境报文，无法轧差");
        }

        // 成员 → [应收, 应付]，用 LinkedHashMap 保证输出顺序稳定便于核对
        Map<String, long[]> acc = new LinkedHashMap<>();
        for (BankClearingMessage m : pool) {
            acc.computeIfAbsent(m.getSenderNo(), k -> new long[2])[1] += m.getAmountMinor();
            acc.computeIfAbsent(m.getReceiverNo(), k -> new long[2])[0] += m.getAmountMinor();
        }
        Map<String, BankParticipant> dict = participants.listAll().stream()
                .collect(Collectors.toMap(BankParticipant::getParticipantNo, p -> p, (a, b) -> a));

        String batchNo = IdGen.next("NTB");
        long grossCredit = 0;
        long grossDebit = 0;
        long netAbs = 0;
        List<BankNettingItem> rows = new ArrayList<>();
        for (Map.Entry<String, long[]> e : acc.entrySet()) {
            long credit = e.getValue()[0];
            long debit = e.getValue()[1];
            long net = credit - debit;
            BankParticipant p = dict.get(e.getKey());
            BankNettingItem item = new BankNettingItem();
            item.setBatchNo(batchNo);
            item.setParticipantNo(e.getKey());
            item.setParticipantName(p == null ? e.getKey() : p.getName());
            item.setCurrency(ccy);
            item.setCreditMinor(credit);
            item.setDebitMinor(debit);
            item.setNetMinor(net);
            item.setDirection(net > 0 ? "RECEIVE" : net < 0 ? "PAY" : "FLAT");
            item.setSettleAccountNo(p == null ? null : p.getSettleAccountNo());
            item.setStatus("PENDING");
            item.setCreatedAt(LocalDateTime.now());
            rows.add(item);
            grossCredit += credit;
            grossDebit += debit;
            netAbs += Math.abs(net);
        }
        long netSum = rows.stream().mapToLong(BankNettingItem::getNetMinor).sum();
        if (netSum != 0) {
            // 多边轧差必须平衡，不平衡说明池子里的报文有单边缺腿
            throw new BizException("多边轧差不平衡，净额之和 = " + netSum + " 分");
        }

        BankNettingBatch batch = new BankNettingBatch();
        batch.setBatchNo(batchNo);
        batch.setBizDate(date);
        batch.setCurrency(ccy);
        batch.setParticipantCount(rows.size());
        batch.setTxnCount(pool.size());
        batch.setGrossCreditMinor(grossCredit);
        batch.setGrossDebitMinor(grossDebit);
        batch.setNetAmountMinor(netAbs);
        batch.setStatus("CALCULATED");
        batch.setCreatedAt(LocalDateTime.now());
        batches.save(batch);
        items.saveBatch(rows);

        log.info("轧差完成 {} {} {}：{} 笔 / {} 家成员 / 净额合计 {}", batchNo, date, ccy,
                pool.size(), rows.size(), netAbs);
        return new NettingRunVO(batch, items.listByBatch(batchNo), netSum, true, pool.size());
    }

    /**
     * 确认结算：批次置为已结算，成员净额明细同步落定（实际资金由大额支付系统划拨，此处只做状态与凭证口径）。
     *
     * @param batchNo 批次号
     * @return 结算后的批次
     */
    @Transactional
    public BankNettingBatch settle(String batchNo) {
        BankNettingBatch batch = require(batchNo);
        if ("SETTLED".equals(batch.getStatus())) {
            throw new BizException("批次已结算：" + batchNo);
        }
        batch.setStatus("SETTLED");
        batch.setSettledAt(LocalDateTime.now());
        batches.updateById(batch);
        items.markSettled(batchNo);
        log.info("轧差批次结算 {} 净额 {}", batchNo, batch.getNetAmountMinor());
        return batch;
    }
}