package com.chaibank.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.account.entity.BankLedgerEntry;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankLedgerMapper;
import com.chaibank.common.Enums;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 记账域：把流水翻译成借贷分录，并出科目余额与试算平衡。
 *
 * <p>科目只有两层：存放同业（资产）与单位活期存款（负债）。
 * 客户账户进钱 = 资产增、负债增；出钱 = 负债减、资产减，恒等式天然成立。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerService {

    /** 资产科目：存放同业款项。 */
    private static final String ASSET_CODE = "1001";
    private static final String ASSET_NAME = "存放同业款项";
    /** 负债科目：单位活期存款。 */
    private static final String LIABILITY_CODE = "2001";
    private static final String LIABILITY_NAME = "单位活期存款";

    private final BankLedgerMapper mapper;

    /**
     * 补记所有还没分录的流水，按主键顺序，单批最多 limit 条。
     *
     * @param limit 单批条数
     * @return 本次补记的流水分录数
     */
    @Transactional
    public int postPending(int limit) {
        List<BankTxn> list = mapper.pendingTxns(limit);
        for (BankTxn txn : list) {
            post(txn);
        }
        if (!list.isEmpty()) {
            log.info("ledger posted {} txns", list.size());
        }
        return list.size();
    }

    /** 单笔流水生成借贷两腿。 */
    private void post(BankTxn txn) {
        boolean credit = Enums.Direction.CREDIT.name().equals(txn.getDirection());
        String voucherNo = "V" + txn.getTxnNo();
        // 收款：借 存放同业 / 贷 单位活期存款；付款反向
        entry(voucherNo, 1, txn, credit ? ASSET_CODE : LIABILITY_CODE,
                credit ? ASSET_NAME : LIABILITY_NAME, "D");
        entry(voucherNo, 2, txn, credit ? LIABILITY_CODE : ASSET_CODE,
                credit ? LIABILITY_NAME : ASSET_NAME, "C");
    }

    private void entry(String voucherNo, int entryNo, BankTxn txn, String code, String name, String direction) {
        BankLedgerEntry e = new BankLedgerEntry();
        e.setVoucherNo(voucherNo);
        e.setEntryNo(entryNo);
        e.setTxnNo(txn.getTxnNo());
        e.setAccountNo(txn.getAccountNo());
        e.setLedgerCode(code);
        e.setLedgerName(name);
        e.setDirection(direction);
        e.setAmountMinor(txn.getAmountMinor());
        e.setCurrency(txn.getCurrency());
        e.setBizType(txn.getBizType());
        e.setRefNo(txn.getRefNo());
        e.setOccurredAt(txn.getOccurredAt());
        mapper.insert(e);
    }

    /** 分录列表，可按账户过滤。 */
    public List<BankLedgerEntry> entries(String accountNo, int limit) {
        return mapper.selectList(Wrappers.<BankLedgerEntry>lambdaQuery()
                .eq(accountNo != null && !accountNo.isBlank(), BankLedgerEntry::getAccountNo, accountNo)
                .orderByDesc(BankLedgerEntry::getId)
                .last("LIMIT " + Math.min(Math.max(limit, 1), 500)));
    }

    /** 科目试算平衡表。 */
    public List<Map<String, Object>> trialBalance() {
        return mapper.trialBalance();
    }

    /** 借贷总额，用来验证是否平衡。 */
    public Map<String, Object> totals() {
        return mapper.totals();
    }
}