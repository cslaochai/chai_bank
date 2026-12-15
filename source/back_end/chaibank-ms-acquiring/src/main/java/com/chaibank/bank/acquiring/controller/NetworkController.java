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

    public NetworkController(NetworkService service,
                             com.chaibank.acquiring.service.CardDictionaryService dictionary) {
        this.service = service;
        this.dictionary = dictionary;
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

    /** 最近网络管理记录。 */
    @GetMapping("/logs")
    public ApiResult<List<BankNetworkLog>> logs(@RequestParam(defaultValue = "20") int limit) {
        return ApiResult.ok(service.listRecent(limit));
    }
}