package com.csb.bank.transfer.clearing.vo;

import com.csb.bank.transfer.clearing.entity.BankClearingMessage;

import java.util.List;

/**
 * 发起汇款后的回执：原报文 + 清算机构回执 + 报文全文，方便联调时直接看报文。
 *
 * @param message    pacs.008 报文记录
 * @param ack        清算机构回的 pacs.002
 * @param related    该报文派生的全部报文（含回执）
 * @param payloadXml 报文全文
 * @param mac        报文鉴别码
 * @param rttMs      受理耗时（毫秒）
 */
public record ClearingSendVO(
        BankClearingMessage message,
        BankClearingMessage ack,
        List<BankClearingMessage> related,
        String payloadXml,
        String mac,
        long rttMs) {
}
