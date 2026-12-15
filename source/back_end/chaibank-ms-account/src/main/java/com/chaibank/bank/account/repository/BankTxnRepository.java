package com.chaibank.account.repository;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankTxnMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 流水仓储。 */
@Repository
public class BankTxnRepository extends ServiceImpl<BankTxnMapper, BankTxn> {

    /** 分页查流水，可按账号与日期区间过滤。 */
    public IPage<BankTxn> page(String accountNo, LocalDate from, LocalDate to, int page, int size) {
        return page(new Page<>(page, size), Wrappers.<BankTxn>lambdaQuery()
                .eq(accountNo != null && !accountNo.isBlank(), BankTxn::getAccountNo, accountNo)
                .ge(from != null, BankTxn::getOccurredAt, from == null ? null : from.atStartOfDay())
                .lt(to != null, BankTxn::getOccurredAt, to == null ? null : to.plusDays(1).atStartOfDay())
                .orderByDesc(BankTxn::getOccurredAt));
    }

    /** 某账户某日的全部流水，按时间正序，供对账单与 CSV 使用。 */
    public List<BankTxn> listOfDay(String accountNo, LocalDate date) {
        return list(Wrappers.<BankTxn>lambdaQuery()
                .eq(BankTxn::getAccountNo, accountNo)
                .ge(BankTxn::getOccurredAt, date.atStartOfDay())
                .lt(BankTxn::getOccurredAt, date.plusDays(1).atStartOfDay())
                .orderByAsc(BankTxn::getOccurredAt));
    }

    /** 指定日期之前最后一笔流水的记账后余额，作为对账单期初。 */
    public Long lastBalanceBefore(String accountNo, LocalDate date) {
        BankTxn last = getOne(Wrappers.<BankTxn>lambdaQuery()
                .eq(BankTxn::getAccountNo, accountNo)
                .lt(BankTxn::getOccurredAt, date.atStartOfDay())
                .orderByDesc(BankTxn::getOccurredAt)
                .last("limit 1"));
        return last == null ? 0L : last.getBalanceAfterMinor();
    }

    /** 按流水号取。 */
    public BankTxn findByTxnNo(String txnNo) {
        return getOne(Wrappers.<BankTxn>lambdaQuery().eq(BankTxn::getTxnNo, txnNo));
    }

    /** 是否已有同账号、同业务类型、同关联号的流水，用于入账幂等。 */
    public boolean existsByRef(String accountNo, String bizType, String refNo) {
        return count(Wrappers.<BankTxn>lambdaQuery()
                .eq(BankTxn::getAccountNo, accountNo)
                .eq(BankTxn::getBizType, bizType)
                .eq(BankTxn::getRefNo, refNo)) > 0;
    }

    /** 当日入账/出账金额与笔数，供总览卡片使用。 */
    public long countOfDay(String accountNo, LocalDate date) {
        return getBaseMapper().countOfDay(accountNo, date.toString());
    }
}