package com.chaibank.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.acquiring.entity.CardAuth;
import com.chaibank.acquiring.repository.CardAuthRepository;
import com.chaibank.acquiring.repository.CardChargebackRepository;
import com.chaibank.acquiring.service.CardAuthService;
import com.chaibank.acquiring.service.CardService;
import com.chaibank.common.Enums;
import com.chaibank.ops.businessdate.service.BusinessDateService;
import com.chaibank.ops.ticket.service.TicketService;
import com.chaibank.portal.vo.PortalStatsVO;
import com.chaibank.portal.vo.TrendVO;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.repository.BankClearingMessageRepository;
import com.chaibank.transfer.clearing.repository.BankClearingQueueRepository;
import com.chaibank.acquiring.entity.CardChargeback;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 运营看板取数：各域只读汇总，不改任何状态。
 *
 * <p>统计口径统一按「当日」= 自然日，营业日只用于展示与工单归属。
 */
@Service
@RequiredArgsConstructor
public class PortalStatsService {

    private final BankClearingMessageRepository messages;
    private final BankClearingQueueRepository queue;
    private final CardChargebackRepository chargebacks;
    private final CardService cards;
    private final CardAuthService auths;
    private final TicketService tickets;
    private final BusinessDateService dates;
    private final CardAuthRepository authRows;
    private final BankTxnRepository txnRows;

    /** 汇总一组看板数。 */
    public PortalStatsVO stats() {
        LocalDateTime from = LocalDate.now().atStartOfDay();
        long clearingToday = messages.count(new LambdaQueryWrapper<BankClearingMessage>()
                .ge(BankClearingMessage::getCreatedAt, from));
        long rejected = messages.count(new LambdaQueryWrapper<BankClearingMessage>()
                .ge(BankClearingMessage::getCreatedAt, from)
                .eq(BankClearingMessage::getStatus, "RJCT"));
        long pending = messages.count(new LambdaQueryWrapper<BankClearingMessage>()
                .ge(BankClearingMessage::getCreatedAt, from)
                .eq(BankClearingMessage::getStatus, "PDNG"));
        long queued = queue.listQueued(500).size();
        long cbOpen = chargebacks.count(new LambdaQueryWrapper<CardChargeback>()
                .in(CardChargeback::getStatus, "INITIATED", "REJECTED"));
        long cardsTotal = cards.list(null, null, 5000).size();
        long cardsActive = cards.list(null, "ACTIVE", 5000).size();
        Map<String, Long> tk = tickets.summary();
        long[] today = auths.todayStats();
        String bizDate;
        try {
            bizDate = dates.currentDate();
        } catch (RuntimeException e) {
            bizDate = LocalDate.now().toString();
        }
        return new PortalStatsVO(bizDate, clearingToday, rejected, pending, queued, cbOpen,
                cardsActive, cardsTotal, tk.getOrDefault("OPEN", 0L), tk.getOrDefault("PROCESSING", 0L),
                today[0], today[1], today[2]);
    }

    /**
     * 近 N 日走势，末位是今天，按自然日切。
     *
     * <p>一天三次查询（授权、报文、流水），天数上限 30，日终量级不大，单次请求可接受。
     *
     * @param days 天数，1~30
     * @return 走势
     */
    public TrendVO trend(int days) {
        int span = Math.max(1, Math.min(days, 30));
        LocalDate today = LocalDate.now();
        List<TrendVO.Point> points = new ArrayList<>(span);
        for (int i = span - 1; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            LocalDateTime from = day.atStartOfDay();
            LocalDateTime to = day.plusDays(1).atStartOfDay();

            List<CardAuth> dayAuths = authRows.list(Wrappers.<CardAuth>lambdaQuery()
                    .ge(CardAuth::getCreatedAt, from)
                    .lt(CardAuth::getCreatedAt, to));
            long approved = dayAuths.stream()
                    .filter(a -> Enums.AuthResult.APPROVED.name().equals(a.getResult()))
                    .count();
            long authAmount = dayAuths.stream()
                    .mapToLong(a -> a.getAmountMinor() == null ? 0L : a.getAmountMinor())
                    .sum();

            List<BankClearingMessage> dayMsgs = messages.list(Wrappers.<BankClearingMessage>lambdaQuery()
                    .ge(BankClearingMessage::getCreatedAt, from)
                    .lt(BankClearingMessage::getCreatedAt, to));
            long msgAmount = dayMsgs.stream()
                    .filter(m -> Enums.MessageType.PACS_008.code().equals(m.getMsgType()))
                    .mapToLong(m -> m.getAmountMinor() == null ? 0L : m.getAmountMinor())
                    .sum();

            List<BankTxn> dayTxns = txnRows.list(Wrappers.<BankTxn>lambdaQuery()
                    .ge(BankTxn::getOccurredAt, from)
                    .lt(BankTxn::getOccurredAt, to));
            long credit = dayTxns.stream()
                    .filter(t -> Enums.Direction.CREDIT.name().equals(t.getDirection()))
                    .mapToLong(t -> t.getAmountMinor() == null ? 0L : t.getAmountMinor())
                    .sum();
            long debit = dayTxns.stream()
                    .filter(t -> Enums.Direction.DEBIT.name().equals(t.getDirection()))
                    .mapToLong(t -> t.getAmountMinor() == null ? 0L : t.getAmountMinor())
                    .sum();

            points.add(new TrendVO.Point(day.toString(), dayAuths.size(), approved, authAmount,
                    dayMsgs.size(), msgAmount, credit, debit));
        }
        return new TrendVO(span, points);
    }
}