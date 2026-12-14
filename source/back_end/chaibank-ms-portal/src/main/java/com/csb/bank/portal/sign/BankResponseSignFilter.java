package com.csb.bank.portal.sign;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.time.Instant;

/**
 * 响应签名过滤器：把 /api/bank/** 的响应体抓下来，用银行私钥签完再放行。
 *
 * <p>加三个头：{@code X-Bank-Key-Id}、{@code X-Bank-Timestamp}、{@code X-Bank-Signature}，
 * 签名内容就是响应体的 SHA-256 摘要，收单方拿到响应体自己算一遍再验签。
 */
@Component
@Order(-90)
public class BankResponseSignFilter extends OncePerRequestFilter {

    private final BankSignatureService bankKeys;

    public BankResponseSignFilter(BankSignatureService bankKeys) {
        this.bankKeys = bankKeys;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/bank/") || !bankKeys.enabled();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        chain.doFilter(request, wrapper);
        byte[] body = wrapper.getContentAsByteArray();
        if (body.length > 0) {
            response.setHeader("X-Bank-Key-Id", bankKeys.keyId());
            response.setHeader("X-Bank-Timestamp", String.valueOf(Instant.now().getEpochSecond()));
            response.setHeader("X-Bank-Signature", bankKeys.sign(body));
        }
        wrapper.copyBodyToResponse();
    }
}