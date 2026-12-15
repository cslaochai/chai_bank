package com.chaibank.account.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.account.dto.TxnQuery;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.mapper.BankTxnMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** 带筛选取条件的条件构造器，分页、汇总、导出三处共用。 */
    private QueryWrapper<BankTxn> cond(TxnQuery q) {
        QueryWrapper<BankTxn> w = new QueryWrapper<>();
        w.eq("account_no", q.accountNo());
        if (q.from() != null) {
            w.ge("occurred_at", q.from().atStartOfDay());
        }
        if (q.to() != null) {
            w.lt("occurred_at", q.to().plusDays(1).atStartOfDay());
        }
        if (q.direction() != null && !q.direction().isBlank()) {
            w.eq("direction", q.direction());
        }
        if (q.bizType() != null && !q.bizType().isBlank()) {
            w.eq("biz_type", q.bizType());
        }
        if (q.minAmountMinor() != null) {
            w.ge("amount_minor", q.minAmountMinor());
        }
        if (q.maxAmountMinor() != null) {
            w.le("amount_minor", q.maxAmountMinor());
        }
        if (q.keyword() != null && !q.keyword().isBlank()) {
            String kw = q.keyword().trim();
            w.and(x -> x.like("counterparty_name", kw).or().like("remark", kw)
                    .or().like("ref_no", kw).or().like("txn_no", kw)
                    .or().like("counterparty_account", kw));
        }
        return w;
    }

    /** 按筛选条件分页，时间倒序。 */
    public IPage<BankTxn> page(TxnQuery q, int page, int size) {
        return page(new Page<>(page, size), cond(q).orderByDesc("occurred_at", "id"));
    }

    /** 筛选结果合计：笔数、收入、支出。 */
    public Map<String, Object> summary(TxnQuery q) {
        QueryWrapper<BankTxn> w = cond(q);
        w.select("count(*) as cnt",
                "coalesce(sum(case when direction = 'CREDIT' then amount_minor else 0 end), 0) as credit_minor",
                "coalesce(sum(case when direction = 'DEBIT' then amount_minor else 0 end), 0) as debit_minor");
        Map<String, Object> row = getMap(w);
        Long cnt = row == null ? 0L : toLong(row.get("cnt"));
        Long credit = row == null ? 0L : toLong(row.get("credit_minor"));
        Long debit = row == null ? 0L : toLong(row.get("debit_minor"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", cnt);
        out.put("creditMinor", credit);
        out.put("debitMinor", debit);
        out.put("netMinor", credit - debit);
        return out;
    }

    /** 导出用：按筛选条件取最近若干条，时间正序，便于照着账单核。 */
    public List<BankTxn> listForExport(TxnQuery q, int limit) {
        QueryWrapper<BankTxn> w = cond(q);
        w.orderByAsc("occurred_at", "id").last("limit " + Math.max(1, limit));
        return list(w);
    }

    /** 数据库返回的数值可能是 Long / BigDecimal / BigInteger，统一转 long。 */
    private long toLong(Object v) {
        if (v == null) {
            return 0L;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        return Long.parseLong(v.toString());
    }

    /** 某账户某日的全部流水，按时间正序，供对账单与 CSV 使用。 */
    public List<BankTxn> listOfDay(String accountNo, LocalDate date) {
        return list(Wrappers.<BankTxn>lambdaQuery()
                .eq(BankTxn::getAccountNo, accountNo)
                .ge(BankTxn::getOccurredAt, date.atStartOfDay())
                .lt(BankTxn::getOccurredAt, date.plusDays(1).atStartOfDay())
                .orderByAsc(BankTxn::getOccurredAt));
    }

    /** 指定日期区间内的全部流水，按时间正序，供余额走势按日取末笔。 */
    public List<BankTxn> listBetween(String accountNo, LocalDate from, LocalDate to) {
        return list(Wrappers.<BankTxn>lambdaQuery()
                .eq(BankTxn::getAccountNo, accountNo)
                .ge(BankTxn::getOccurredAt, from.atStartOfDay())
                .lt(BankTxn::getOccurredAt, to.plusDays(1).atStartOfDay())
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