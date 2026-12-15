package com.chaibank.acquiring.controller;

import com.chaibank.acquiring.dto.CardOpenDTO;
import com.chaibank.acquiring.entity.BankCard;
import com.chaibank.acquiring.entity.BankCardBin;
import com.chaibank.acquiring.entity.BankCardTxn;
import com.chaibank.acquiring.service.CardService;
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
 * 卡片管理接口：卡段、卡列表、开卡、冻结/销卡。
 *
 * <p>卡号落库只存哈希与掩码，开卡应答里回一次明文，之后只给掩码。
 */
@RestController
@RequestMapping("/api/bank/cards")
public class CardController {

    private final CardService cards;

    public CardController(CardService cards) {
        this.cards = cards;
    }

    /**
     * 卡段列表。
     *
     * @return BIN 配置
     */
    @GetMapping("/bins")
    public ApiResult<List<BankCardBin>> bins() {
        return ApiResult.ok(cards.listBins());
    }

    /**
     * 卡列表。
     *
     * @param orgNo  法人，可空
     * @param status 状态，可空
     * @param limit  条数，默认 100
     * @return 卡片列表
     */
    @GetMapping
    public ApiResult<List<BankCard>> list(@RequestParam(required = false) String orgNo,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(defaultValue = "100") int limit) {
        return ApiResult.ok(cards.list(orgNo, status, limit));
    }

    /**
     * 开卡。
     *
     * @param dto 开卡入参
     * @return 卡片与一次性明文卡号
     */
    @PostMapping
    public ApiResult<CardOpenDTO.Opened> open(@Valid @RequestBody CardOpenDTO dto) {
        return ApiResult.ok(cards.open(dto));
    }

    /**
     * 改卡状态。
     *
     * @param cardNoMasked 卡号掩码
     * @param value        目标状态 ACTIVE / FROZEN / CLOSED
     * @return 卡片
     */
    @PostMapping("/{cardNoMasked}/status")
    public ApiResult<BankCard> status(@PathVariable String cardNoMasked,
                                      @RequestParam String value) {
        return ApiResult.ok(cards.changeStatus(cardNoMasked, value));
    }

    /**
     * 卡交易流水。
     *
     * @param cardNoMasked 卡号掩码
     * @param limit        条数，默认 50
     * @return 流水列表
     */
    @GetMapping("/{cardNoMasked}/txns")
    public ApiResult<List<BankCardTxn>> txns(@PathVariable String cardNoMasked,
                                             @RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(cards.txns(cardNoMasked, limit));
    }

    /**
     * 卡入金。
     *
     * @param cardNoMasked 卡号掩码
     * @param amountMinor  金额（分）
     * @param refNo        关联单号，可空
     * @return 入金后卡片
     */
    @PostMapping("/{cardNoMasked}/topup")
    public ApiResult<BankCard> topup(@PathVariable String cardNoMasked,
                                     @RequestParam long amountMinor,
                                     @RequestParam(required = false) String refNo) {
        return ApiResult.ok(cards.topup(cardNoMasked, amountMinor, refNo));
    }
}