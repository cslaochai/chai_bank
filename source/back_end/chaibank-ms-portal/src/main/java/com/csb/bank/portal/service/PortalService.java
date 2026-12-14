package com.csb.bank.portal.service;

import com.csb.bank.account.entity.BankAccount;
import com.csb.bank.account.entity.BankUser;
import com.csb.bank.account.repository.BankUserRepository;
import com.csb.bank.account.service.BankAccountService;
import com.csb.bank.acquiring.service.CardAuthService;
import com.csb.bank.common.BizException;
import com.csb.bank.portal.dto.LoginDTO;
import com.csb.bank.portal.vo.LoginVO;
import com.csb.bank.portal.vo.OverviewVO;
import com.csb.bank.security.TokenService;
import com.csb.bank.transfer.service.PayoutService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;

/** 网银门户：登录与首页总览。 */
@Service
@RequiredArgsConstructor
public class PortalService {

    private final BankUserRepository users;
    private final BankAccountService accountService;
    private final PayoutService payoutService;
    private final CardAuthService cardAuthService;
    private final TokenService tokens;

    /**
     * 登录：校验口令散列，更新最近登录时间，返回令牌与可见账户。
     *
     * @param dto 入参
     * @return 登录结果
     */
    public LoginVO login(LoginDTO dto) {
        BankUser user = users.findByUsername(dto.username().trim())
                .orElseThrow(() -> new BizException("登录名或口令不正确"));
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new BizException("账号已停用，请联系管理员");
        }
        if (!sha256(dto.password()).equals(user.getPasswordHash())) {
            throw new BizException("登录名或口令不正确");
        }
        user.setLastLoginAt(LocalDateTime.now());
        users.updateById(user);
        return new LoginVO(tokens.issue(user.getUsername()), tokens.expiresInSeconds(),
                new LoginVO.UserVO(user.getUsername(), user.getRealName(), user.getDept(), user.getRole()),
                accountService.listAccounts());
    }

    /** 当前登录人信息。 */
    public LoginVO.UserVO me(String username) {
        BankUser user = users.findByUsername(username)
                .orElseThrow(() -> new BizException("用户不存在"));
        return new LoginVO.UserVO(user.getUsername(), user.getRealName(), user.getDept(), user.getRole());
    }

    /** 首页总览：余额、当日出入金、待处理出款、当日授权质量。 */
    public OverviewVO overview() {
        LocalDate today = LocalDate.now();
        List<BankAccount> accounts = accountService.listAccounts();
        long credit = 0;
        long debit = 0;
        for (BankAccount a : accounts) {
            credit += accountService.sumCredit(a.getAccountNo(), today);
            debit += accountService.sumDebit(a.getAccountNo(), today);
        }
        long[] stats = cardAuthService.todayStats();
        return new OverviewVO(accounts, credit, debit, payoutService.pendingCount(),
                stats[0], stats[1], stats[2]);
    }

    /** SHA-256 小写十六进制。 */
    private String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("口令散列失败", e);
        }
    }
}