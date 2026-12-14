package com.csb.bank.portal.sign;

import com.csb.bank.common.BizException;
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

/**
 * 机机接口验签过滤器：只拦 /api/bank/**（合作方/Acquirer 面），网银面 /api/portal/** 走令牌不验签。
 *
 * <p>三种情况：
 * <ul>
 *   <li>带 X-Partner-Id：一律验签，失败直接 401，不受开关影响</li>
 *   <li>不带签名头且 {@code chaibank.api-signature.enforce=false}：放行（本机联调、冒烟脚本）</li>
 *   <li>不带签名头且 enforce=true：401，强制签名</li>
 * </ul>
 */
@Component
@Order(-100)
public class ApiSignatureFilter extends OncePerRequestFilter {

    private final ApiSignatureService signatures;

    /** 是否强制签名，默认关闭，生产置 true。 */
    @Value("${chaibank.api-signature.enforce:false}")
    private boolean enforce;

    public ApiSignatureFilter(ApiSignatureService signatures) {
        this.signatures = signatures;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/bank/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String partner = request.getHeader("X-Partner-Id");
        if (partner == null || partner.isBlank()) {
            if (enforce) {
                reject(response, "缺少 X-Partner-Id，接口要求签名");
                return;
            }
            chain.doFilter(request, response);
            return;
        }
        byte[] body = request.getInputStream().readAllBytes();
        String path = request.getRequestURI()
                + (request.getQueryString() == null ? "" : "?" + request.getQueryString());
        try {
            signatures.verify(partner, request.getHeader("X-Timestamp"), request.getHeader("X-Nonce"),
                    request.getMethod(), path, body, request.getHeader("X-Signature"));
        } catch (BizException e) {
            reject(response, e.getMessage());
            return;
        }
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    /** 统一的 401 信封，和业务接口结构保持一致，调用方不用分两套解析。 */
    private void reject(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        String json = "{\"code\":401,\"message\":\"" + message.replace("\"", "'") + "\",\"data\":null}";
        response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
    }
}