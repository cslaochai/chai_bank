package com.csb.bank.statement.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.csb.bank.statement.entity.BankStatement;
import com.csb.bank.statement.mapper.BankStatementMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 对账单仓储。 */
@Repository
public class BankStatementRepository extends ServiceImpl<BankStatementMapper, BankStatement> {

    /** 按账号 + 日期取，重复生成时覆盖。 */
    public Optional<BankStatement> findByAccountAndDate(String accountNo, LocalDate date) {
        return Optional.ofNullable(getOne(Wrappers.<BankStatement>lambdaQuery()
                .eq(BankStatement::getAccountNo, accountNo)
                .eq(BankStatement::getStatementDate, date)));
    }

    /** 按单号取。 */
    public Optional<BankStatement> findByNo(String statementNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankStatement>lambdaQuery()
                .eq(BankStatement::getStatementNo, statementNo)));
    }

    /** 列表，最新在前。 */
    public List<BankStatement> listByAccount(String accountNo, int limit) {
        return list(Wrappers.<BankStatement>lambdaQuery()
                .eq(accountNo != null && !accountNo.isBlank(), BankStatement::getAccountNo, accountNo)
                .orderByDesc(BankStatement::getStatementDate)
                .last("limit " + limit));
    }
}