package com.chaibank.portal.vo;

import java.util.List;

/**
 * 首页近 N 日走势，一天一个点，前端直接画折线/柱。
 *
 * <p>金额一律为最小币种单位（分），多币种不折算，只做同向累加。
 *
 * @param days   覆盖天数
 * @param points 按日期升序，末位是今天
 */
public record TrendVO(int days, List<Point> points) {

    /**
     * 单日点位。
     *
     * @param date              日期 yyyy-MM-dd
     * @param authCount         授权笔数
     * @param authApproved      授权通过笔数
     * @param authAmountMinor   授权金额
     * @param clearingCount     清算报文笔数
     * @param clearingAmountMinor 清算报文金额
     * @param creditMinor       入账金额
     * @param debitMinor        出账金额
     */
    public record Point(String date,
                        long authCount,
                        long authApproved,
                        long authAmountMinor,
                        long clearingCount,
                        long clearingAmountMinor,
                        long creditMinor,
                        long debitMinor) {
    }
}