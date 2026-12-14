package com.chaibank.statement.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.statement.entity.BankStatement;
import com.chaibank.statement.repository.BankStatementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 对账单域：按日聚合流水，期初 + 收入 - 支出 = 期末，可导出 CSV。 */
@Service
@RequiredArgsConstructor
public class StatementService {

    private final BankAccountService accountService;
    private final BankStatementRepository statements;
    private final com.chaibank.account.repository.BankTxnRepository txnRepository;

    /**
     * 生成（或重算）某账户某日的对账单：重复调用覆盖，方便对账日重跑。
     *
     * @param accountNo 账号
     * @param date      日期，空取昨天
     * @return 对账单
     */
    @Transactional
    public BankStatement generate(String accountNo, LocalDate date) {
        BankAccount account = accountService.require(accountNo);
        LocalDate day = date == null ? LocalDate.now().minusDays(1) : date;
        if (day.isAfter(LocalDate.now())) {
            throw new BizException("不能生成未来日期的对账单");
        }
        long opening = txnRepository.lastBalanceBefore(accountNo, day);
        List<BankTxn> rows = txnRepository.listOfDay(accountNo, day);
        long credit = rows.stream().filter(t -> Enums.Direction.CREDIT.name().equals(t.getDirection()))
                .mapToLong(BankTxn::getAmountMinor).sum();
        long debit = rows.stream().filter(t -> Enums.Direction.DEBIT.name().equals(t.getDirection()))
                .mapToLong(BankTxn::getAmountMinor).sum();
        long closing = opening + credit - debit;

        BankStatement statement = statements.findByAccountAndDate(accountNo, day).orElseGet(BankStatement::new);
        if (statement.getStatementNo() == null) {
            statement.setStatementNo(IdGen.next("STM"));
        }
        statement.setAccountNo(account.getAccountNo());
        statement.setStatementDate(day);
        statement.setOpeningMinor(opening);
        statement.setCreditMinor(credit);
        statement.setDebitMinor(debit);
        statement.setClosingMinor(closing);
        statement.setTxnCount(rows.size());
        statement.setStatus("GENERATED");
        statement.setCreatedAt(LocalDateTime.now());
        if (statement.getId() == null) {
            statements.save(statement);
        } else {
            statements.updateById(statement);
        }
        return statement;
    }

    /** 列表。 */
    public List<BankStatement> list(String accountNo, int limit) {
        return statements.listByAccount(accountNo, Math.min(Math.max(limit, 1), 100));
    }

    /** 按单号取。 */
    public BankStatement require(String statementNo) {
        return statements.findByNo(statementNo)
                .orElseThrow(() -> new BizException("对账单不存在：" + statementNo));
    }

    /**
     * 导出 CSV：表头 + 当日逐笔，金额按元保留两位。
     *
     * @param statementNo 对账单号
     * @return CSV 文本
     */
    public String csv(String statementNo) {
        BankStatement statement = require(statementNo);
        List<BankTxn> rows = txnRepository.listOfDay(statement.getAccountNo(), statement.getStatementDate());
        StringBuilder sb = new StringBuilder();
        sb.append("流水号,发生时间,方向,金额,币种,业务类型,对方户名,对方账号,关联业务号,记账后余额,摘要\n");
        for (BankTxn t : rows) {
            sb.append(t.getTxnNo()).append(',')
                    .append(t.getOccurredAt()).append(',')
                    .append(Enums.Direction.CREDIT.name().equals(t.getDirection()) ? "收入" : "支出").append(',')
                    .append(yuan(t.getAmountMinor())).append(',')
                    .append(t.getCurrency()).append(',')
                    .append(t.getBizType()).append(',')
                    .append(nvl(t.getCounterpartyName())).append(',')
                    .append(nvl(t.getCounterpartyAccount())).append(',')
                    .append(nvl(t.getRefNo())).append(',')
                    .append(yuan(t.getBalanceAfterMinor())).append(',')
                    .append(nvl(t.getRemark())).append('\n');
        }
        sb.append("合计,,,收入 ").append(yuan(statement.getCreditMinor()))
                .append(" / 支出 ").append(yuan(statement.getDebitMinor()))
                .append(" / 期末 ").append(yuan(statement.getClosingMinor())).append('\n');
        return sb.toString();
    }

    /** 分转元，两位小数。 */
    private String yuan(long minor) {
        return BigDecimal.valueOf(minor).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP).toPlainString();
    }

    private String nvl(String v) {
        return v == null ? "" : v.replace(',', ' ');
    }
}