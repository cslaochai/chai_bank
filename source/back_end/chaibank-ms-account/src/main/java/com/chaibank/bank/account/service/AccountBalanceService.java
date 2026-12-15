package com.chaibank.account.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankAccountFreeze;
import com.chaibank.account.repository.BankAccountFreezeRepository;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 余额构成：把账面余额拆成可用、部分冻结、全额冻结与止付四块，供账户页展示与出款前对账。
 *
 * <p>可用余额是账户上真实落库的值，部分冻解冻都直接改它；
 * 这里只做拆解与校验，不改账。
 */
@Service
@RequiredArgsConstructor
public class AccountBalanceService {

    private final BankAccountRepository accounts;
    private final BankAccountFreezeRepository freezes;
    private final AccountLimitService limits;

    /**
     * 余额构成。
     *
     * @param accountNo 账号
     * @return 构成明细
     */
    public Map<String, Object> composition(String accountNo) {
        BankAccount a = accounts.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException("账户不存在：" + accountNo));
        long balance = a.getBalanceMinor() == null ? 0L : a.getBalanceMinor();
        long available = a.getAvailableMinor() == null ? 0L : a.getAvailableMinor();
        long frozen = Math.max(0L, balance - available);

        List<BankAccountFreeze> active = freezes.listActive(accountNo);
        long partialFrozen = 0L;
        int partialCount = 0;
        int stopPayCount = 0;
        int fullCount = 0;
        List<Map<String, Object>> details = new ArrayList<>();
        for (BankAccountFreeze f : active) {
            long amt = f.getAmountMinor() == null ? 0L : f.getAmountMinor();
            if (Enums.FreezeType.PARTIAL.name().equals(f.getFreezeType())) {
                partialFrozen += amt;
                partialCount++;
            } else if (Enums.FreezeType.STOP_PAY.name().equals(f.getFreezeType())) {
                stopPayCount++;
            } else if (Enums.FreezeType.FULL.name().equals(f.getFreezeType())) {
                fullCount++;
            }
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("freezeNo", f.getFreezeNo());
            d.put("freezeType", f.getFreezeType());
            d.put("freezeTypeLabel", label(f.getFreezeType()));
            d.put("reasonCode", f.getReasonCode());
            d.put("reason", f.getReason());
            d.put("amountMinor", amt);
            d.put("expireAt", f.getExpireAt());
            d.put("operator", f.getOperator());
            d.put("createdAt", f.getCreatedAt());
            details.add(d);
        }

        Long dailyRemaining = limits.dailyRemaining(accountNo);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("accountNo", a.getAccountNo());
        r.put("accountName", a.getAccountName());
        r.put("currency", a.getCurrency());
        r.put("status", a.getStatus());
        r.put("balanceMinor", balance);
        r.put("availableMinor", available);
        r.put("frozenMinor", frozen);
        r.put("partialFrozenMinor", partialFrozen);
        r.put("unexplainedFrozenMinor", frozen - partialFrozen);
        r.put("partialCount", partialCount);
        r.put("stopPayCount", stopPayCount);
        r.put("fullFreezeCount", fullCount);
        r.put("singleLimitMinor", a.getSingleLimitMinor());
        r.put("dailyLimitMinor", a.getDailyLimitMinor());
        r.put("todayDebitMinor", limits.dailyDebitMinor(accountNo));
        r.put("dailyRemainingMinor", dailyRemaining);
        r.put("payable", payable(a, stopPayCount));
        r.put("details", details);
        return r;
    }

    /** 能不能出款：销户、全额冻结、止付任一命中都不行。 */
    private boolean payable(BankAccount a, int stopPayCount) {
        return !Enums.AccountStatus.CLOSED.name().equals(a.getStatus())
                && !Enums.AccountStatus.FROZEN.name().equals(a.getStatus())
                && stopPayCount == 0;
    }

    /** 冻结类型中文名。 */
    private String label(String type) {
        try {
            return Enums.FreezeType.valueOf(type).label();
        } catch (Exception e) {
            return type;
        }
    }
}