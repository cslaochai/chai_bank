package com.chaibank.deposit.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.deposit.entity.BankTimeDeposit;
import com.chaibank.deposit.mapper.BankTimeDepositMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 定期存单仓储。 */
@Repository
@RequiredArgsConstructor
public class BankTimeDepositRepository {

    private final BankTimeDepositMapper mapper;

    /** 存单列表，可按状态、账户过滤。 */
    public List<BankTimeDeposit> list(String status, String accountNo, int limit) {
        return mapper.selectList(Wrappers.<BankTimeDeposit>lambdaQuery()
                .eq(status != null && !status.isBlank(), BankTimeDeposit::getStatus, status)
                .eq(accountNo != null && !accountNo.isBlank(), BankTimeDeposit::getAccountNo, accountNo)
                .orderByDesc(BankTimeDeposit::getDepositId)
                .last("LIMIT " + Math.min(Math.max(limit, 1), 500)));
    }

    /** 按编号取。 */
    public BankTimeDeposit findByNo(String depositNo) {
        return mapper.selectOne(Wrappers.<BankTimeDeposit>lambdaQuery()
                .eq(BankTimeDeposit::getDepositNo, depositNo).last("LIMIT 1"));
    }

    /** 到期未处理的存单：状态 ACTIVE 且到期日不晚于今天。 */
    public List<BankTimeDeposit> listDue(LocalDate today) {
        return mapper.selectList(Wrappers.<BankTimeDeposit>lambdaQuery()
                .eq(BankTimeDeposit::getStatus, "ACTIVE")
                .le(BankTimeDeposit::getMaturityDate, today));
    }

    /** 保存。 */
    public void save(BankTimeDeposit d) {
        mapper.insert(d);
    }

    /** 更新。 */
    public void update(BankTimeDeposit d) {
        mapper.updateById(d);
    }

    /** 概览：存续笔数与本金、按状态计数。 */
    public Map<String, Object> summary() {
        List<BankTimeDeposit> active = list("ACTIVE", null, 500);
        List<BankTimeDeposit> matured = list("MATURED", null, 500);
        long principal = active.stream().mapToLong(d -> d.getAmountMinor() == null ? 0 : d.getAmountMinor()).sum();
        long maturing = matured.stream().mapToLong(d -> d.getAmountMinor() == null ? 0 : d.getAmountMinor()).sum();
        return Map.of(
                "activeCount", active.size(),
                "activePrincipalMinor", principal,
                "maturedCount", matured.size(),
                "maturedPrincipalMinor", maturing);
    }
}