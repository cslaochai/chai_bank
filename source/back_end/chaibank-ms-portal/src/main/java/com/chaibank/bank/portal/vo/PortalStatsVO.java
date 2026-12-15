package com.chaibank.portal.vo;

/**
 * 运营看板：把清算、卡、工单、营业日压成一组数，首页与运营页共用。
 *
 * @param bizDate              当前营业日
 * @param clearingToday        当日报文笔数
 * @param clearingRejected     当日被拒报文笔数
 * @param clearingPending      当日排队提交报文笔数
 * @param queuePending         仍在排队等待额度的笔数
 * @param chargebackOpen       在途拒付笔数（已发起未答复 + 已申驳待仲裁）
 * @param cardsActive          在用卡数
 * @param cardsTotal           卡片总数
 * @param ticketsOpen          待处理工单数
 * @param ticketsProcessing    处理中工单数
 * @param authToday            当日授权笔数
 * @param authApproved         当日批准笔数
 * @param authThreeDs          当日触发 3DS 笔数
 */
public record PortalStatsVO(String bizDate, long clearingToday, long clearingRejected, long clearingPending,
                            long queuePending, long chargebackOpen, long cardsActive, long cardsTotal,
                            long ticketsOpen, long ticketsProcessing, long authToday, long authApproved,
                            long authThreeDs) {
}