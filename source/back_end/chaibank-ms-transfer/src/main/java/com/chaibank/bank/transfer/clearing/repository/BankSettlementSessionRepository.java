package com.chaibank.transfer.clearing.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.clearing.entity.BankSettlementSession;
import com.chaibank.transfer.clearing.mapper.BankSettlementSessionMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 清算场次仓储。 */
@Repository
public class BankSettlementSessionRepository
        extends ServiceImpl<BankSettlementSessionMapper, BankSettlementSession> {

    /** 某营业日的全部场次，按截止时间排序。 */
    public List<BankSettlementSession> listByDate(LocalDate bizDate) {
        return list(new LambdaQueryWrapper<BankSettlementSession>()
                .eq(BankSettlementSession::getBizDate, bizDate)
                .orderByAsc(BankSettlementSession::getCutTime));
    }

    /** 按场次号取。 */
    public Optional<BankSettlementSession> findByNo(String sessionNo) {
        return Optional.ofNullable(getOne(new LambdaQueryWrapper<BankSettlementSession>()
                .eq(BankSettlementSession::getSessionNo, sessionNo)));
    }

    /** 某营业日某窗口的场次。 */
    public Optional<BankSettlementSession> findByDateAndWindow(LocalDate bizDate, String windowCode) {
        return Optional.ofNullable(getOne(new LambdaQueryWrapper<BankSettlementSession>()
                .eq(BankSettlementSession::getBizDate, bizDate)
                .eq(BankSettlementSession::getWindowCode, windowCode)));
    }
}