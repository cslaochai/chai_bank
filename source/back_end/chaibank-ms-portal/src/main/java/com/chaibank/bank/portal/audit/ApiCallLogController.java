package com.chaibank.portal.audit;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.common.ApiResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 机机接口调用审计查询：按合作方筛，倒序取最近若干条。
 *
 * <p>排障时先看这里：401 是签名/密钥/白名单问题，429 是配额打满，
 * 429 与 500 混着出现通常是对方把重试打开了。
 */
@RestController
@RequestMapping("/api/portal/api-call-logs")
@RequiredArgsConstructor
public class ApiCallLogController {

    private final ApiCallLogService callLogs;

    /** 最近调用记录。 */
    @GetMapping
    public ApiResult<List<ApiCallLog>> list(@RequestParam(required = false) String partnerCode,
                                            @RequestParam(defaultValue = "50") int limit) {
        int size = Math.min(Math.max(limit, 1), 500);
        return ApiResult.ok(callLogs.list(Wrappers.<ApiCallLog>lambdaQuery()
                .eq(partnerCode != null && !partnerCode.isBlank(), ApiCallLog::getPartnerCode, partnerCode)
                .orderByDesc(ApiCallLog::getOccurredAt)
                .last("limit " + size)));
    }
}
