package com.chaibank.acquiring.service;

import com.chaibank.acquiring.entity.BankNetworkLog;
import com.chaibank.acquiring.iso.Iso8583Codec;
import com.chaibank.acquiring.iso.IsoMac;
import com.chaibank.acquiring.iso.IsoNetworkMessages;
import com.chaibank.acquiring.repository.BankNetworkLogRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.IdGen;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 网络管理：0800 链路自检与 MAC 校验。
 *
 * <p>受理方上线、日切、链路抖动时都要先打 0800：银行返回 0810 + 应答码 00 才算链路可用。
 * 报文带 DE64 MAC，任一端按同一密钥复算不一致即拒绝。
 */
@Slf4j
@Service
public class NetworkService {

    private final BankNetworkLogRepository logs;
    private final String macKey;

    public NetworkService(BankNetworkLogRepository logs,
                          @Value("${chaibank.network.mac-key:0123456789ABCDEF0123456789ABCDEF}") String macKey) {
        this.logs = logs;
        this.macKey = macKey;
    }

    /**
     * 打一次 0800 并给出 0810 应答。
     *
     * @param manageCode 网络管理码，默认 001301 回声测试
     * @param stan       流水号，空则按时间生成
     * @return 请求/响应报文与校验结论
     */
    public Map<String, Object> echo(String manageCode, String stan) {
        String code = manageCode == null || manageCode.isBlank() ? "001301" : manageCode;
        if (!IsoNetworkMessages.MANAGE_CODES.containsValue(code)) {
            throw new BizException("未知网络管理码：" + code);
        }
        String seq = stan == null || stan.isBlank() ? String.format("%06d", System.currentTimeMillis() % 1_000_000) : stan;
        long start = System.currentTimeMillis();

        String request = IsoNetworkMessages.networkRequest(code, seq, macKey);
        boolean macValid = IsoMac.verify(IsoNetworkMessages.macSource(request), macKey,
                IsoNetworkMessages.extractMac(request));
        // MAC 不过就当链路不可信，应答码给 96（系统故障），让受理方重打
        String responseCode = macValid ? "00" : "96";
        String response = IsoNetworkMessages.networkResponse(code, seq, responseCode, macKey);
        int rtt = (int) (System.currentTimeMillis() - start);

        BankNetworkLog row = new BankNetworkLog();
        row.setMti("0800");
        row.setStan(seq);
        row.setManageCode(code);
        row.setRequestHex(request);
        row.setResponseHex(response);
        row.setRequestMac(IsoNetworkMessages.extractMac(request));
        row.setMacValid(macValid);
        row.setResponseCode(responseCode);
        row.setRttMs(rtt);
        row.setCreatedAt(LocalDateTime.now());
        logs.save(row);
        log.info("0800 网络管理 code={} stan={} macValid={} rtt={}ms", code, seq, macValid, rtt);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("logId", row.getId());
        out.put("traceNo", IdGen.next("NET"));
        out.put("manageCode", code);
        out.put("stan", seq);
        out.put("request", request);
        out.put("response", response);
        out.put("requestMac", row.getRequestMac());
        out.put("macValid", macValid);
        out.put("responseCode", responseCode);
        out.put("rttMs", rtt);
        return out;
    }

    /**
     * 独立复算 MAC，供调试与对端自检。
     *
     * @param dataHex 待签串
     * @param macHex  对端给的 MAC
     * @return 期望 MAC 与是否一致
     */
    public Map<String, Object> verifyMac(String dataHex, String macHex) {
        if (dataHex == null || dataHex.isBlank()) {
            throw new BizException("待签串不能为空");
        }
        // 允许直接丢整份报文进来：能解出 DE64 就自动剥掉 MAC 域再算
        String source = dataHex;
        try {
            if (Iso8583Codec.unpack(dataHex).containsKey(64)) {
                source = IsoNetworkMessages.macSource(dataHex);
            }
        } catch (RuntimeException ignored) {
            // 不是完整报文，按待签串处理
        }
        String expected = IsoMac.mac(source, macKey);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("expected", expected);
        out.put("provided", macHex);
        out.put("valid", macHex != null && expected.equalsIgnoreCase(macHex.trim()));
        return out;
    }

    /** 最近的网络管理记录。 */
    public List<BankNetworkLog> listRecent(int limit) {
        return logs.listRecent(Math.min(Math.max(limit, 1), 200));
    }
}