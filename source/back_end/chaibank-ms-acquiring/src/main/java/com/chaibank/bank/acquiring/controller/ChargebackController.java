package com.chaibank.acquiring.controller;

import com.chaibank.acquiring.dto.ChargebackDTO;
import com.chaibank.acquiring.entity.CardChargeback;
import com.chaibank.acquiring.service.ChargebackService;
import com.chaibank.common.ApiResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 卡组织拒付接口：发起、接受、申驳、仲裁与查询。
 *
 * <p>发卡行发起拒付后，收单行七天内答复；接受即动账，申驳则进仲裁。
 */
@RestController
@RequestMapping("/api/bank/cards/chargebacks")
public class ChargebackController {

    private final ChargebackService service;
    private final com.chaibank.acquiring.service.CardDictionaryService dictionary;

    public ChargebackController(ChargebackService service,
                                com.chaibank.acquiring.service.CardDictionaryService dictionary) {
        this.service = service;
        this.dictionary = dictionary;
    }

    /**
     * 拒付原因码字典。
     *
     * @param brand 卡品牌 UNIONPAY / VISA，可空
     * @return 原因码、原因名、答复时限、是否可申驳
     */
    @GetMapping("/reasons")
    public ApiResult<List<com.chaibank.acquiring.entity.ChargebackReason>> reasons(
            @RequestParam(required = false) String brand) {
        return ApiResult.ok(dictionary.chargebackReasons(brand));
    }

    /**
     * 发起拒付。
     *
     * @param dto 原授权号、金额、原因码
     * @return 拒付单（含报文与 MAC）
     */
    @PostMapping
    public ApiResult<CardChargeback> raise(@Valid @RequestBody ChargebackDTO dto) {
        return ApiResult.ok(service.raise(dto));
    }

    /**
     * 拒付单列表。
     *
     * @param status 状态过滤，可空
     * @param limit  条数，默认 50
     * @return 拒付单
     */
    @GetMapping
    public ApiResult<List<CardChargeback>> list(@RequestParam(required = false) String status,
                                                @RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(service.list(status, limit));
    }

    /**
     * 拒付单详情。
     *
     * @param chargebackNo 拒付单号
     * @return 拒付单
     */
    @GetMapping("/{chargebackNo}")
    public ApiResult<CardChargeback> detail(@PathVariable String chargebackNo) {
        return ApiResult.ok(service.require(chargebackNo));
    }

    /**
     * 收单行接受拒付，资金回到发卡行清算资金池。
     *
     * @param chargebackNo 拒付单号
     * @return 拒付单
     */
    @PostMapping("/{chargebackNo}/accept")
    public ApiResult<CardChargeback> accept(@PathVariable String chargebackNo) {
        return ApiResult.ok(service.accept(chargebackNo));
    }

    /**
     * 收单行申驳。
     *
     * @param chargebackNo 拒付单号
     * @param reason       申驳理由
     * @return 拒付单
     */
    @PostMapping("/{chargebackNo}/reject")
    public ApiResult<CardChargeback> reject(@PathVariable String chargebackNo,
                                            @RequestParam(required = false) String reason) {
        return ApiResult.ok(service.reject(chargebackNo, reason));
    }

    /**
     * 发卡行仲裁。
     *
     * @param chargebackNo 拒付单号
     * @param issuerWin    发卡行是否胜诉
     * @return 拒付单
     */
    @PostMapping("/{chargebackNo}/arbitrate")
    public ApiResult<CardChargeback> arbitrate(@PathVariable String chargebackNo,
                                               @RequestParam(defaultValue = "true") boolean issuerWin) {
        return ApiResult.ok(service.arbitrate(chargebackNo, issuerWin));
    }
}