package com.chaibank.acquiring.controller;

import com.chaibank.acquiring.entity.BankNetworkLog;
import com.chaibank.acquiring.service.NetworkService;
import com.chaibank.common.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 卡组织网络管理接口：0800 链路自检与 MAC 校验。
 *
 * <p>真实环境这组接口由卡组织前置机对接，这里开放给收单方（ChaiPay）与调试台直接调用。
 */
@RestController
@RequestMapping("/api/bank/network")
public class NetworkController {

    private final NetworkService service;
    private final com.chaibank.acquiring.service.CardDictionaryService dictionary;
    private final com.chaibank.acquiring.service.Iso8583Service iso8583;

    public NetworkController(NetworkService service,
                             com.chaibank.acquiring.service.CardDictionaryService dictionary,
                             com.chaibank.acquiring.service.Iso8583Service iso8583) {
        this.service = service;
        this.dictionary = dictionary;
        this.iso8583 = iso8583;
    }

    /**
     * ISO 8583 域字典。
     *
     * @param scope 场景 AUTH / SETTLE / NETMGMT，可空返回全量
     * @return 域定义
     */
    @GetMapping("/fields")
    public ApiResult<List<com.chaibank.acquiring.entity.Iso8583Field>> fields(
            @RequestParam(required = false) String scope) {
        return ApiResult.ok(dictionary.isoFields(scope));
    }

    /** 域字典汇总：总数、必填数、按类型计数。 */
    @GetMapping("/fields/summary")
    public ApiResult<Map<String, Object>> fieldSummary() {
        return ApiResult.ok(dictionary.isoFieldSummary());
    }

    /**
     * 打一次 0800，拿 0810 应答与 MAC 校验结论。
     *
     * @param body manageCode 网络管理码（默认 001301 回声），stan 流水号
     * @return 请求/响应报文
     */
    @PostMapping("/0800")
    public ApiResult<Map<String, Object>> echo(@RequestBody(required = false) Map<String, String> body) {
        Map<String, String> req = body == null ? Map.of() : body;
        return ApiResult.ok(service.echo(req.get("manageCode"), req.get("stan")));
    }

    /**
     * 独立复算 MAC，验证待签串与 MAC 是否配对。
     *
     * @param body data 待签串，mac 对端 MAC
     * @return 期望值与结论
     */
    @PostMapping("/mac/verify")
    public ApiResult<Map<String, Object>> verifyMac(@RequestBody Map<String, String> body) {
        return ApiResult.ok(service.verifyMac(body.get("data"), body.get("mac")));
    }

/**
     * 按域字典真实组包：定长/变长/二进制位图全按 bank_iso8583_field 口径，可选打 DE128 MAC。
     *
     * @param body mti、fields（域号→值）、withMac
     * @return 报文、位图、MAC 待签串
     */
    @PostMapping("/8583/pack")
    public ApiResult<Map<String, Object>> pack(@RequestBody Map<String, Object> body) {
        String mti = body.get("mti") == null ? null : String.valueOf(body.get("mti"));
        Object withMac = body.getOrDefault("withMac", Boolean.TRUE);
        Map<String, String> values = new java.util.LinkedHashMap<>();
        Object raw = body.get("fields");
        if (raw instanceof Map<?, ?> m) {
            m.forEach((k, v) -> values.put(String.valueOf(k), v == null ? "" : String.valueOf(v)));
        }
        return ApiResult.ok(iso8583.pack(mti, values, Boolean.parseBoolean(String.valueOf(withMac))));
    }

    /**
     * 解包：把对端发来的 hex 报文解回域值，并按需校验 DE128 MAC。
     *
     * @param body message（hex 或可读报文）、verifyMac、format
     * @return 域值、位图、MAC 结论
     */
    @PostMapping("/8583/parse")
    public ApiResult<Map<String, Object>> parse(@RequestBody Map<String, Object> body) {
        String message = body.get("message") == null ? null : String.valueOf(body.get("message"));
        boolean verify = Boolean.parseBoolean(String.valueOf(body.getOrDefault("verifyMac", Boolean.TRUE)));
        String format = body.get("format") == null ? null : String.valueOf(body.get("format"));
        return ApiResult.ok(iso8583.parse(message, verify, format));
    }

    /** 最近网络管理记录。 */
    @GetMapping("/logs")
    public ApiResult<List<BankNetworkLog>> logs(@RequestParam(defaultValue = "20") int limit) {
        return ApiResult.ok(service.listRecent(limit));
    }
}
