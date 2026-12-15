package com.chaibank.account.service;

import com.chaibank.account.dto.FreezeDTO;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankAccountFreeze;
import com.chaibank.account.mapper.BankAccountMapper;
import com.chaibank.account.repository.BankAccountFreezeRepository;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 账户冻结与止付。
 *
 * <p>三种冻结走三条不同的路：
 * 全额冻结把账户状态压成 FROZEN，动账 SQL 都带 status='ACTIVE'，只收不付；
 * 部分冻结账面余额不动、只减可用余额，解冻再加回；
 * 止付余额与可用都不动，只在出款入口按登记拦一道。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountFreezeService {

    private final BankAccountFreezeRepository freezes;
    private final BankAccountRepository accounts;
    private final BankAccountMapper accountMapper;

    /** 冻结列表。 */
    public List<BankAccountFreeze> list(String accountNo, String status, String freezeType) {
        return freezes.list(accountNo, status, freezeType);
    }

    /** 按编号取登记。 */
    public BankAccountFreeze require(String freezeNo) {
        return freezes.findByNo(freezeNo)
                .orElseThrow(() -> new BizException("冻结记录不存在：" + freezeNo));
    }

    /**
     * 冻结：按类型落到账户上。
     *
     * @param dto 入参
     * @return 冻结登记
     */
    @Transactional
    public BankAccountFreeze freeze(FreezeDTO dto) {
        BankAccount account = accounts.findByAccountNo(dto.accountNo())
                .orElseThrow(() -> new BizException("账户不存在：" + dto.accountNo()));
        if (Enums.AccountStatus.CLOSED.name().equals(account.getStatus())) {
            throw new BizException("账户已销户，不能冻结：" + dto.accountNo());
        }
        Enums.FreezeType type = Enums.FreezeType.of(dto.freezeType());
        Enums.FreezeReason reason = Enums.FreezeReason.of(dto.reasonCode());
        long amount = dto.amountMinor() == null ? 0L : dto.amountMinor();

        if (type == Enums.FreezeType.PARTIAL) {
            if (amount <= 0) {
                throw new BizException("部分冻结必须填写冻结金额");
            }
            if (accountMapper.freeze(account.getAccountNo(), amount) == 0) {
                throw new BizException("可用余额不足，冻不住这么多：可用 "
                        + account.getAvailableMinor() / 100.0 + " 元");
            }
        } else if (type == Enums.FreezeType.FULL) {
            if (Enums.AccountStatus.FROZEN.name().equals(account.getStatus())) {
                throw new BizException("账户已处于全额冻结状态：" + dto.accountNo());
            }
            BankAccount patch = new BankAccount();
            patch.setId(account.getId());
            patch.setStatus(Enums.AccountStatus.FROZEN.name());
            patch.setUpdatedAt(LocalDateTime.now());
            accounts.updateById(patch);
        } else if (hasActiveStopPay(account.getAccountNo())) {
            throw new BizException("账户已止付，无需重复登记：" + dto.accountNo());
        }

        BankAccountFreeze row = new BankAccountFreeze();
        row.setFreezeNo(IdGen.next("FRZ"));
        row.setAccountNo(account.getAccountNo());
        row.setFreezeType(type.name());
        row.setReasonCode(reason.name());
        row.setReason(dto.reason());
        row.setAmountMinor(amount);
        row.setStatus(Enums.FreezeStatus.ACTIVE.name());
        row.setOperator(dto.operator());
        if (dto.expireDays() != null && dto.expireDays() > 0) {
            row.setExpireAt(LocalDateTime.now().plusDays(dto.expireDays()));
        }
        row.setCreatedAt(LocalDateTime.now());
        row.setUpdatedAt(LocalDateTime.now());
        freezes.save(row);
        log.info("账户冻结 {} 类型 {} 原因 {} 金额 {} 经办 {}",
                row.getFreezeNo(), type.name(), reason.name(), amount, dto.operator());
        return row;
    }

    /**
     * 解冻：部分冻结加回可用，全额冻结把账户放回 ACTIVE，止付只改登记。
     *
     * @param freezeNo 冻结编号
     * @param operator 经办人
     * @param reason   解冻原因
     * @return 更新后的登记
     */
    @Transactional
    public BankAccountFreeze release(String freezeNo, String operator, String reason) {
        BankAccountFreeze row = require(freezeNo);
        if (!Enums.FreezeStatus.ACTIVE.name().equals(row.getStatus())) {
            throw new BizException("该冻结记录不是冻结中，不能解冻：" + freezeNo);
        }
        BankAccount account = accounts.findByAccountNo(row.getAccountNo())
                .orElseThrow(() -> new BizException("账户不存在：" + row.getAccountNo()));
        if (Enums.FreezeType.PARTIAL.name().equals(row.getFreezeType())) {
            accountMapper.unfreeze(account.getAccountNo(), row.getAmountMinor() == null ? 0L : row.getAmountMinor());
        } else if (Enums.FreezeType.FULL.name().equals(row.getFreezeType())) {
            if (hasOtherActiveFreeze(row.getAccountNo(), freezeNo, Enums.FreezeType.FULL.name())) {
                throw new BizException("该账户还有别的全额冻结未解，先解其他登记");
            }
            BankAccount patch = new BankAccount();
            patch.setId(account.getId());
            patch.setStatus(Enums.AccountStatus.ACTIVE.name());
            patch.setUpdatedAt(LocalDateTime.now());
            accounts.updateById(patch);
        }
        row.setStatus(Enums.FreezeStatus.RELEASED.name());
        row.setReleasedBy(operator);
        row.setReleasedAt(LocalDateTime.now());
        row.setReleaseReason(reason);
        row.setUpdatedAt(LocalDateTime.now());
        freezes.updateById(row);
        log.info("账户解冻 {} 经办 {} 原因 {}", freezeNo, operator, reason);
        return row;
    }

    /** 到期自动解冻，返回处理条数。 */
    @Transactional
    public int expireDue() {
        List<BankAccountFreeze> due = freezes.listDue(LocalDateTime.now());
        int n = 0;
        for (BankAccountFreeze row : due) {
            try {
                release(row.getFreezeNo(), "SYSTEM", "到期自动解冻");
                BankAccountFreeze after = require(row.getFreezeNo());
                after.setStatus(Enums.FreezeStatus.EXPIRED.name());
                after.setUpdatedAt(LocalDateTime.now());
                freezes.updateById(after);
                n++;
            } catch (BizException e) {
                log.warn("到期解冻跳过 {}：{}", row.getFreezeNo(), e.getMessage());
            }
        }
        return n;
    }

    /**
     * 出款前校验：销户、全额冻结、止付都拦。
     *
     * <p>部分冻结已经在可用余额上体现，不用再判断。
     *
     * @param accountNo 付款账号
     */
    public void assertPayable(String accountNo) {
        BankAccount account = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        if (Enums.AccountStatus.CLOSED.name().equals(account.getStatus())) {
            throw new BizException("账户已销户，不能出款：" + accountNo);
        }
        if (Enums.AccountStatus.FROZEN.name().equals(account.getStatus())) {
            throw new BizException("账户已被全额冻结，不能出款：" + accountNo);
        }
        if (hasActiveStopPay(accountNo)) {
            throw new BizException("账户已止付，不能出款：" + accountNo);
        }
    }

    /** 概览：在冻笔数、冻结金额、止付笔数、本月解冻笔数。 */
    public Map<String, Object> summary() {
        List<BankAccountFreeze> all = freezes.list(null, null, null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", all.size());
        result.put("activeCount", all.stream()
                .filter(f -> Enums.FreezeStatus.ACTIVE.name().equals(f.getStatus())).count());
        result.put("frozenAmountMinor", all.stream()
                .filter(f -> Enums.FreezeStatus.ACTIVE.name().equals(f.getStatus()))
                .filter(f -> Enums.FreezeType.PARTIAL.name().equals(f.getFreezeType()))
                .mapToLong(f -> f.getAmountMinor() == null ? 0L : f.getAmountMinor()).sum());
        result.put("stopPayCount", all.stream()
                .filter(f -> Enums.FreezeStatus.ACTIVE.name().equals(f.getStatus()))
                .filter(f -> Enums.FreezeType.STOP_PAY.name().equals(f.getFreezeType())).count());
        result.put("releasedCount", all.stream()
                .filter(f -> !Enums.FreezeStatus.ACTIVE.name().equals(f.getStatus())).count());
        return result;
    }

    /** 是否有生效中的止付。 */
    private boolean hasActiveStopPay(String accountNo) {
        return freezes.listActive(accountNo).stream()
                .anyMatch(f -> Enums.FreezeType.STOP_PAY.name().equals(f.getFreezeType()));
    }

    /** 除指定登记外，同账户同类型还有没有在冻的。 */
    private boolean hasOtherActiveFreeze(String accountNo, String freezeNo, String type) {
        return freezes.listActive(accountNo).stream()
                .anyMatch(f -> type.equals(f.getFreezeType()) && !freezeNo.equals(f.getFreezeNo()));
    }
}