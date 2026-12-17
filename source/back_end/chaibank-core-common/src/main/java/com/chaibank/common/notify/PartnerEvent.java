package com.chaibank.common.notify;

/**
 * 银行主动推给合作方的事件。
 *
 * <p>业务模块只负责发事件，投递、签名、重试统一放在门户层做。
 * 这样每个业务模块都不必持有银行私钥，也不会有人在交易事务里顺手发一次 HTTP。
 *
 * @param eventType 事件类型，如 CHARGEBACK.RAISED
 * @param bizNo     业务单号，接收方据此定位单据
 * @param data      事件负载，由门户层序列化成 JSON
 */
public record PartnerEvent(String eventType, String bizNo, Object data) {
}
