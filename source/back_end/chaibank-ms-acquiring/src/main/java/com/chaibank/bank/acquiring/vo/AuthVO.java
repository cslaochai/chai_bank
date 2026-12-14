package com.chaibank.acquiring.vo;

/**
 * 授权结果视图：给收单机构看的应答，字段与卡组织报文应答域对齐。
 *
 * @param authNo        授权流水号
 * @param result        结果：APPROVED / DECLINED / THREE_DS
 * @param responseCode  应答码
 * @param responseMsg   应答说明
 * @param threeDs       是否要求 3DS
 * @param cardNoMasked  卡号掩码
 * @param orgNo         发卡法人
 * @param orgName       发卡法人名称
 * @param authType      交易类型：AUTH / PRE_AUTH / CAPTURE
 * @param amountMinor   本笔金额（分）
 * @param relatedAuthNo 关联授权号
 * @param capturedMinor 已请款金额（分）
 * @param lifecycle     生命周期：OPEN / PARTIAL / CLOSED / VOIDED
 */
public record AuthVO(String authNo, String result, String responseCode, String responseMsg,
                     boolean threeDs, String cardNoMasked, String orgNo, String orgName,
                     String authType, long amountMinor, String relatedAuthNo, long capturedMinor,
                     String lifecycle) {
}