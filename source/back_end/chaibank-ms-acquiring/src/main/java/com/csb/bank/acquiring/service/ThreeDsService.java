package com.csb.bank.acquiring.service;

import com.csb.bank.acquiring.entity.CardAuth;
import com.csb.bank.acquiring.entity.ThreeDsSession;
import com.csb.bank.acquiring.repository.CardAuthRepository;
import com.csb.bank.acquiring.repository.ThreeDsSessionRepository;
import com.csb.bank.common.BizException;
import com.csb.bank.common.IdGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 3DS2 认证：AReq 进来先做风险判断（frictionless 还是 challenge），
 * 需要挑战的再走 CReq / CRes，最后回填 ECI 与 CAVV 并推进授权结果。
 *
 * <p>挑战码固定 123456，演示环境不接短信；真实环境由 ACS 下发 OTP。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ThreeDsService {

    /** 触发挑战的金额门槛（分）：1000 元。 */
    private static final long CHALLENGE_THRESHOLD_MINOR = 100_000;
    /** 演示用挑战码。 */
    private static final String DEMO_OTP = "123456";

    private final ThreeDsSessionRepository sessions;
    private final CardAuthRepository auths;
    private final CardAuthService cardAuths;

    /**
     * 发起 3DS 认证（AReq）。
     *
     * @param authNo        授权流水号
     * @param deviceChannel 01 App / 02 Browser / 03 3RI
     * @return 会话；frictionless 时已直接认证通过
     */
    public ThreeDsSession start(String authNo, String deviceChannel) {
        CardAuth auth = auths.findByAuthNo(authNo)
                .orElseThrow(() -> new BizException("授权流水不存在：" + authNo));
        // 已直接通过的电商授权也算一次 frictionless 认证，补 ECI/CAVV 便于商户侧留痕
        boolean preApproved = "APPROVED".equals(auth.getResult()) && "ECOM".equalsIgnoreCase(auth.getChannel());
        if (!"THREE_DS".equals(auth.getResult()) && !preApproved) {
            throw new BizException("该笔授权不需要 3DS 认证，当前结果：" + auth.getResult());
        }
        var existing = sessions.findLatestByAuth(authNo);
        if (existing.isPresent() && !"FAILED".equals(existing.get().getStatus())) {
            return existing.get();
        }
        boolean needChallenge = auth.getAmountMinor() >= CHALLENGE_THRESHOLD_MINOR;
        ThreeDsSession s = new ThreeDsSession();
        s.setTransId(IdGen.next("3DS"));
        s.setAuthNo(authNo);
        s.setDeviceChannel(deviceChannel == null || deviceChannel.isBlank() ? "02" : deviceChannel);
        s.setDsTransId(IdGen.next("DS"));
        s.setChallengeRequired(needChallenge ? 1 : 0);
        s.setCreatedAt(LocalDateTime.now());
        if (needChallenge) {
            s.setStatus("CHALLENGED");
            sessions.save(s);
            log.info("3ds challenge required auth={} trans={} amount={}", authNo, s.getTransId(), auth.getAmountMinor());
            return s;
        }
        // 低风险直接放行：frictionless，回 ECI=05 与 CAVV
        s.setStatus("AUTHENTICATED");
        s.setChallengeResult("AUTHENTICATED");
        s.setEci("05");
        s.setCavv(cavv());
        s.setCompletedAt(LocalDateTime.now());
        sessions.save(s);
        if (!preApproved) {
            cardAuths.resolveChallenge(authNo, true);
        }
        log.info("3ds frictionless pass auth={} trans={}", authNo, s.getTransId());
        return s;
    }

    /**
     * 提交挑战码（CReq / CRes）。
     *
     * @param transId 3DSServerTransID
     * @param otp     挑战码，演示固定 123456
     * @return 会话
     */
    public ThreeDsSession challenge(String transId, String otp) {
        ThreeDsSession s = sessions.findByTransId(transId)
                .orElseThrow(() -> new BizException("3DS 会话不存在：" + transId));
        if (!"CHALLENGED".equals(s.getStatus())) {
            throw new BizException("该会话当前状态不能提交挑战：" + s.getStatus());
        }
        boolean ok = DEMO_OTP.equals(otp);
        s.setChallengeResult(ok ? "AUTHENTICATED" : "FAILED");
        s.setStatus(ok ? "AUTHENTICATED" : "FAILED");
        s.setEci(ok ? "05" : "07");
        s.setCavv(ok ? cavv() : null);
        s.setCompletedAt(LocalDateTime.now());
        sessions.updateById(s);
        cardAuths.resolveChallenge(s.getAuthNo(), ok);
        log.info("3ds challenge trans={} result={}", transId, s.getChallengeResult());
        return s;
    }

    /** 查会话。 */
    public ThreeDsSession get(String transId) {
        return sessions.findByTransId(transId)
                .orElseThrow(() -> new BizException("3DS 会话不存在：" + transId));
    }

    /** 按授权号取最近会话，前端列表里展示认证状态用。 */
    public ThreeDsSession latestOf(String authNo) {
        return sessions.findLatestByAuth(authNo).orElse(null);
    }

    /** 认证记录，按时间倒序。 */
    public java.util.List<ThreeDsSession> recent(int limit) {
        return sessions.recent(limit);
    }

    /** 生成 28 位 CAVV，真实环境由 ACS 用发卡行密钥签名。 */
    private String cavv() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 28; i++) {
            sb.append(Integer.toHexString(ThreadLocalRandom.current().nextInt(16)).toUpperCase());
        }
        return sb.toString();
    }
}