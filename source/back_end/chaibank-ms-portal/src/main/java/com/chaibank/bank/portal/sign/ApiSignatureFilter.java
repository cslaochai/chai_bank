package com.chaibank.portal.sign;

import com.chaibank.common.BizException;
import com.chaibank.portal.audit.ApiCallLog;
import com.chaibank.portal.audit.ApiCallLogService;
import com.chaibank.portal.pki.PkiService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

/**
 * 机机接口验签过滤器：只拦 /api/bank/**（合作方/Acquirer 面），网银面 /api/portal/** 走令牌不验签。
 *
 * <p>两条接入路径，按请求头自动分流：
 * <ul>
 *   <li><b>证书模式</b>：带 {@code X-Client-Cert} 时，先用信任锚验证书链、核对证书台账，
 *       再用证书里的公钥验报文签名。{@code X-Client-Cert-Chain} 可带中间证书，逗号分隔。</li>
 *   <li><b>公钥模式</b>：只带 {@code X-Partner-Id} 时，按 partner_key 登记的公钥验签。
 *       开了 {@code chaibank.ca.require-cert=true} 后，没带证书的请求直接 401。</li>
 * </ul>
 *
 * <p>两种模式都走同一套：时间戳 ±5 分钟、nonce 一次性、IP 白名单、按密钥配额、全量审计。
 */
@Component
@Order(-100)
public class ApiSignatureFilter extends OncePerRequestFilter {

    private final ApiSignatureService signatures;

    private final ApiCallLogService callLogs;

    private final PkiService pki;

    /** 是否强制签名，默认关闭，生产置 true。 */
    @Value("${chaibank.api-signature.enforce:false}")
    private boolean enforce;

    /** 未单独配置时的默认 QPS；<=0 表示不限。 */
    @Value("${chaibank.api-signature.qps:100}")
    private int defaultQps;

    public ApiSignatureFilter(ApiSignatureService signatures, ApiCallLogService callLogs, PkiService pki) {
        this.signatures = signatures;
        this.callLogs = callLogs;
        this.pki = pki;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/bank/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.currentTimeMillis();
        String method = request.getMethod();
        String path = request.getRequestURI()
                + (request.getQueryString() == null ? "" : "?" + request.getQueryString());
        String partner = request.getHeader("X-Partner-Id");
        String keyId = request.getHeader("X-Key-Id");
        String certPem = request.getHeader("X-Client-Cert");
        String chainPem = request.getHeader("X-Client-Cert-Chain");
        String ip = clientIp(request);

        if (partner == null || partner.isBlank()) {
            if (enforce) {
                String reason = "缺少 X-Partner-Id，接口要求签名";
                reject(response, 401, reason);
                audit(partner, keyId, null, method, path, ip, 401, "REJECT", reason, start, null);
                return;
            }
            chain.doFilter(request, response);
            audit(null, null, null, method, path, ip, response.getStatus(), "UNSIGNED", null, start, null);
            return;
        }

        boolean certMode = certPem != null && !certPem.isBlank();
        if (!certMode && pki.requireCert()) {
            String reason = "本行已启用证书接入，请求需带 X-Client-Cert";
            reject(response, 401, reason);
            audit(partner, keyId, null, method, path, ip, 401, "REJECT", reason, start, null);
            return;
        }

        byte[] body = request.getInputStream().readAllBytes();
        String digest = ApiSignatureService.sha256Hex(body);
        String timestamp = request.getHeader("X-Timestamp");
        String nonce = request.getHeader("X-Nonce");
        String signature = request.getHeader("X-Signature");
        String serial = null;
        PartnerKey key;
        try {
            if (certMode) {
                // 证书模式：链可信 + 序列号在册 + 用证书公钥验签，三步都过才算本人
                PkiService.VerifiedCert cert = pki.verifyChain(partner, keyId, certPem, chainPem);
                serial = cert.serial();
                String canonical = ApiSignatureService.canonical(method, path, timestamp, nonce, body);
                if (!ApiSignatureService.verifyWithKey(cert.publicKey(),
                        canonical.getBytes(StandardCharsets.UTF_8), signature)) {
                    throw new BizException("签名校验不通过");
                }
                // 验签过了再吃 nonce，否则谁都能用伪造签名把对方的 nonce 提前耗掉
                signatures.checkReplay(timestamp, nonce);
                try {
                    key = signatures.resolve(partner, keyId);
                } catch (BizException e) {
                    // 证书证明身份，配额与启停仍挂 partner_key 台账上，两者都要在
                    throw new BizException("证书模式还需登记合作方密钥（配额与启停）：" + partner);
                }
            } else {
                key = signatures.verify(partner, keyId, ip, timestamp, nonce, method, path, body, signature);
            }
        } catch (BizException e) {
            reject(response, 401, e.getMessage());
            audit(partner, keyId, serial, method, path, ip, 401, "REJECT", e.getMessage(), start, digest);
            return;
        }

        if (!signatures.acquire(key, defaultQps)) {
            String reason = "超过配额，合作方 " + partner + " 限 " + (key.getQps() == null ? defaultQps : key.getQps()) + " 次/秒";
            reject(response, 429, reason);
            audit(partner, key.getKeyId(), serial, method, path, ip, 429, "REJECT", reason, start, digest);
            return;
        }

        signatures.touch(key);
        chain.doFilter(new CachedBodyRequest(request, body), response);
        audit(partner, key.getKeyId(), serial, method, path, ip, response.getStatus(), "PASS", null, start, digest);
    }

    /** 取真实来源 IP：过网关时取 X-Forwarded-For 首段。 */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /** 审计落库，失败不打断业务。 */
    private void audit(String partner, String keyId, String certSerial, String method, String path, String ip,
                       int status, String result, String reason, long start, String digest) {
        try {
            ApiCallLog log = new ApiCallLog();
            log.setPartnerCode(partner);
            log.setKeyId(keyId);
            log.setCertSerial(certSerial);
            log.setMethod(method);
            log.setPath(path.length() > 250 ? path.substring(0, 250) : path);
            log.setIp(ip);
            log.setStatusCode(status);
            log.setResult(result);
            log.setReason(reason);
            log.setTookMs((int) (System.currentTimeMillis() - start));
            log.setBodyDigest(digest);
            log.setOccurredAt(LocalDateTime.now());
            callLogs.save(log);
        } catch (RuntimeException ignore) {
            // 审计写失败不能把正常请求带崩
        }
    }

    /** 统一的错误信封，和业务接口结构保持一致，调用方不用分两套解析。 */
    private void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        String json = "{\"code\":" + status + ",\"message\":\"" + message.replace("\"", "'") + "\",\"data\":null}";
        response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
    }
}
