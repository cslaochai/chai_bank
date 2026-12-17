package com.chaibank.bank.portal.notify;

import com.chaibank.portal.sign.BankSignatureService;
import com.chaibank.common.notify.PartnerEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 反向往合作方推送事件：银行主动告诉支付机构「发生了什么事」。
 *
 * <p>和 {@code /api/bank/**} 的同步应答不同，这类通知没有请求方在等，所以三条规矩：
 * 一是失败不抛，绝不因为合作方没起就把拒付、出款这些主流程回滚；
 * 二是签名复用响应签名那套私钥与三个头，合作方验签逻辑不用改第二遍；
 * 三是超时压到 3 秒，避免管理端一个点击卡在对方网络上。
 */
@Component
public class PartnerNotifyService {

    private static final Logger log = LoggerFactory.getLogger(PartnerNotifyService.class);

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final BankSignatureService bankKeys;
    private final ObjectMapper json;

    /** 合作方回调地址，空则整条链路关闭。 */
    @Value("${chaibank.partner.notify-url:http://localhost:8097/api/channel/chaibank/notify}")
    private String notifyUrl;

    @Value("${chaibank.partner.notify-enabled:true}")
    private boolean enabled;

    public PartnerNotifyService(BankSignatureService bankKeys, ObjectMapper json) {
        this.bankKeys = bankKeys;
        this.json = json;
    }

    /**
     * 推送一个事件。任何失败都只留日志。
     *
     * @param event 业务事件
     */
    public void send(PartnerEvent event) {
        if (!enabled || notifyUrl == null || notifyUrl.isBlank()) {
            return;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("eventId", UUID.randomUUID().toString().replace("-", ""));
            body.put("eventType", event.eventType());
            body.put("bizNo", event.bizNo());
            body.put("occurredAt", Instant.now().toString());
            body.put("data", event.data());
            byte[] payload = json.writeValueAsBytes(body);

            HttpRequest.Builder request = HttpRequest.newBuilder()
                    .uri(URI.create(notifyUrl))
                    .timeout(TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload));
            if (bankKeys.enabled()) {
                request.header("X-Bank-Key-Id", bankKeys.keyId())
                        .header("X-Bank-Timestamp", String.valueOf(Instant.now().getEpochSecond()))
                        .header("X-Bank-Signature", bankKeys.sign(payload));
            }
            HttpResponse<String> response = HTTP.send(request.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            boolean ok = response.statusCode() >= 200 && response.statusCode() < 300;
            log.info("partner notify {} bizNo={} http={} {}", event.eventType(), event.bizNo(),
                    response.statusCode(), ok ? "ok" : response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("partner notify interrupted {} bizNo={}", event.eventType(), event.bizNo());
        } catch (Exception e) {
            log.warn("partner notify failed {} bizNo={} reason={}", event.eventType(), event.bizNo(), e.toString());
        }
    }
}
