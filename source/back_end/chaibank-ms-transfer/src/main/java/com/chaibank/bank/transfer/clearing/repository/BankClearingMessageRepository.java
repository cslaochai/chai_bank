package com.chaibank.transfer.clearing.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.mapper.BankClearingMessageMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 清算报文仓储。 */
@Repository
public class BankClearingMessageRepository extends ServiceImpl<BankClearingMessageMapper, BankClearingMessage> {

    /** 按报文标识号查。 */
    public Optional<BankClearingMessage> findByMsgId(String msgId) {
        return Optional.ofNullable(getOne(Wrappers.<BankClearingMessage>lambdaQuery()
                .eq(BankClearingMessage::getMsgId, msgId)));
    }

    /** 最近报文。 */
    public List<BankClearingMessage> latest(int limit) {
        return list(Wrappers.<BankClearingMessage>lambdaQuery()
                .orderByDesc(BankClearingMessage::getCreatedAt)
                .last("limit " + limit));
    }

    /** 某清算日某币种已清算成功、且类型为客户汇款的报文，轧差取数用。 */
    public List<BankClearingMessage> listCleared(LocalDate bizDate, String currency) {
        return list(Wrappers.<BankClearingMessage>lambdaQuery()
                .eq(BankClearingMessage::getMsgType, "pacs.008")
                .eq(BankClearingMessage::getStatus, "ACSC")
                .eq(BankClearingMessage::getValueDate, bizDate)
                .eq(BankClearingMessage::getCurrency, currency)
                .orderByAsc(BankClearingMessage::getCreatedAt));
    }

    /** 某个报文派生的回执/退汇报文。 */
    public List<BankClearingMessage> listByRef(String msgId) {
        return list(Wrappers.<BankClearingMessage>lambdaQuery()
                .eq(BankClearingMessage::getRefMsgId, msgId)
                .orderByAsc(BankClearingMessage::getCreatedAt));
    }

    /** 某清算日下的全部报文，反洗钱规则用。 */
    public List<BankClearingMessage> listByBizDate(java.time.LocalDate bizDate) {
        return list(Wrappers.<BankClearingMessage>lambdaQuery()
                .eq(BankClearingMessage::getValueDate, bizDate));
    }

    /** 某清算场次下的全部报文，关场统计用。 */
    public List<BankClearingMessage> listBySession(String sessionNo) {
        return list(Wrappers.<BankClearingMessage>lambdaQuery()
                .eq(BankClearingMessage::getSessionNo, sessionNo)
                .orderByAsc(BankClearingMessage::getCreatedAt));
    }
}
