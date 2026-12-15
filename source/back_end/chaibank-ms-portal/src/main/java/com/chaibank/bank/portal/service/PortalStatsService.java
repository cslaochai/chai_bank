package com.chaibank.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chaibank.acquiring.repository.CardChargebackRepository;
import com.chaibank.acquiring.service.CardAuthService;
import com.chaibank.acquiring.service.CardService;
import com.chaibank.ops.businessdate.service.BusinessDateService;
import com.chaibank.ops.ticket.service.TicketService;
import com.chaibank.portal.vo.PortalStatsVO;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.repository.BankClearingMessageRepository;
import com.chaibank.transfer.clearing.repository.BankClearingQueueRepository;
import com.chaibank.acquiring.entity.CardChargeback;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
}