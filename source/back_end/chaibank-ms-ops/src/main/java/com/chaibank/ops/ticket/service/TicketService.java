package com.chaibank.ops.ticket.service;

import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.ops.businessdate.service.BusinessDateService;
import com.chaibank.ops.ticket.dto.TicketDTO;
import com.chaibank.ops.ticket.entity.BankExceptionTicket;
import com.chaibank.ops.ticket.repository.BankExceptionTicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 差错工单：先把单子接住，再谈解决。
 *
 * <p>状态只往前走：OPEN → PROCESSING → RESOLVED → CLOSED，闭单后不再改；解决要写结论，闭单要有解决态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketService {

    /** 允许的类别。 */
    private static final Set<String> CATEGORIES = Set.of("CLEARING", "RETURN", "CHARGEBACK", "RECON", "CARD", "OTHER");

    /** 允许的优先级。 */
    private static final Set<String> PRIORITIES = Set.of(
            Enums.TicketPriority.P1.name(), Enums.TicketPriority.P2.name(), Enums.TicketPriority.P3.name());

    private final BankExceptionTicketRepository tickets;
    private final BusinessDateService dates;

    /** P1 答复时限（小时），默认取枚举，可配置覆盖。 */
    @Value("${chaibank.ticket.sla.p1-hours:2}")
    private int p1Hours;

    /** P2 答复时限（小时）。 */
    @Value("${chaibank.ticket.sla.p2-hours:8}")
    private int p2Hours;

    /** P3 答复时限（小时）。 */
    @Value("${chaibank.ticket.sla.p3-hours:24}")
    private int p3Hours;

    /** 条件查询。 */
    public List<BankExceptionTicket> list(String status, String category, int limit) {
        return tickets.list(status, category, limit);
    }

    /**
     * 各优先级答复时限（小时）：配置优先，缺省用枚举里的默认值。
     *
     * @param priority P1 / P2 / P3
     * @return 小时数
     */
    private int slaHours(String priority) {
        Enums.TicketPriority p;
        try {
            p = Enums.TicketPriority.valueOf(priority);
        } catch (RuntimeException e) {
            p = Enums.TicketPriority.P3;
        }
        return switch (p) {
            case P1 -> p1Hours;
            case P2 -> p2Hours;
            case P3 -> p3Hours;
        };
    }

    /**
     * 扫描并标记超期工单：只打标不关单，超期后仍可继续处理。
     *
     * @return 本轮新标记的笔数
     */
    @Transactional
    public int escalateOverdue() {
        List<BankExceptionTicket> overdue = tickets.listOverdue(LocalDateTime.now());
        for (BankExceptionTicket t : overdue) {
            t.setEscalated(1);
            t.setUpdatedAt(LocalDateTime.now());
            tickets.update(t);
            log.warn("工单超期升级 {} {} 时限 {}", t.getTicketNo(), t.getPriority(), t.getDueAt());
        }
        return overdue.size();
    }

    /** 超期未结的工单。 */
    public List<BankExceptionTicket> overdue() {
        return tickets.listOverdue(LocalDateTime.now());
    }

    /** 按单号取。 */
    public BankExceptionTicket require(String ticketNo) {
        return tickets.findByNo(ticketNo).orElseThrow(() -> new BizException("工单不存在：" + ticketNo));
    }

    /** 状态计数，给首页看板用。 */
    public Map<String, Long> summary() {
        Map<String, Long> m = new LinkedHashMap<>();
        for (Enums.TicketStatus s : Enums.TicketStatus.values()) {
            m.put(s.name(), tickets.countByStatus(s.name()));
        }
        m.put("OVERDUE", tickets.countOverdue(LocalDateTime.now()));
        return m;
    }

    /**
     * 建单。
     *
     * @param dto 工单要素
     * @return 新单
     */
    @Transactional
    public BankExceptionTicket create(TicketDTO dto) {
        String category = dto.category() == null ? "OTHER" : dto.category().trim().toUpperCase();
        if (!CATEGORIES.contains(category)) {
            throw new BizException("不支持的工单类别：" + category);
        }
        if (dto.title() == null || dto.title().isBlank()) {
            throw new BizException("工单标题不能为空");
        }
        String priority = dto.priority() == null ? Enums.TicketPriority.P3.name() : dto.priority().trim().toUpperCase();
        if (!PRIORITIES.contains(priority)) {
            throw new BizException("优先级只能是 P1/P2/P3：" + priority);
        }
        LocalDate day;
        try {
            day = LocalDate.parse(dates.currentDate());
        } catch (RuntimeException e) {
            day = LocalDate.now();
        }
        BankExceptionTicket t = new BankExceptionTicket();
        t.setTicketNo(IdGen.next("TK"));
        t.setCategory(category);
        t.setSourceRef(dto.sourceRef());
        t.setTitle(dto.title().trim());
        t.setDetail(dto.detail());
        t.setAmountMinor(dto.amountMinor() == null ? 0L : dto.amountMinor());
        t.setCurrency(dto.currency() == null ? "CNY" : dto.currency());
        t.setOrgNo(dto.orgNo() == null ? "CHB-CN" : dto.orgNo());
        t.setPriority(priority);
        t.setDueAt(LocalDateTime.now().plusHours(slaHours(priority)));
        t.setStatus(Enums.TicketStatus.OPEN.name());
        t.setEscalated(0);
        t.setBizDate(day);
        t.setCreatedAt(LocalDateTime.now());
        t.setUpdatedAt(LocalDateTime.now());
        tickets.save(t);
        log.info("工单建单 {} {} {}", t.getTicketNo(), category, t.getTitle());
        return t;
    }

    /** 分派。 */
    @Transactional
    public BankExceptionTicket assign(String ticketNo, String assignee) {
        BankExceptionTicket t = require(ticketNo);
        requireOpen(t);
        if (assignee == null || assignee.isBlank()) {
            throw new BizException("处理人不能为空");
        }
        t.setAssignee(assignee.trim());
        t.setStatus(Enums.TicketStatus.PROCESSING.name());
        t.setUpdatedAt(LocalDateTime.now());
        tickets.update(t);
        log.info("工单分派 {} -> {}", ticketNo, assignee);
        return t;
    }

    /** 解决，需写结论。 */
    @Transactional
    public BankExceptionTicket resolve(String ticketNo, String resolution) {
        BankExceptionTicket t = require(ticketNo);
        if (Enums.TicketStatus.RESOLVED.name().equals(t.getStatus()) || Enums.TicketStatus.CLOSED.name().equals(t.getStatus())) {
            throw new BizException("工单已解决或已关闭：" + t.getStatus());
        }
        if (resolution == null || resolution.isBlank()) {
            throw new BizException("解决工单必须写处理结论");
        }
        t.setResolution(resolution.trim());
        t.setStatus(Enums.TicketStatus.RESOLVED.name());
        t.setUpdatedAt(LocalDateTime.now());
        tickets.update(t);
        log.info("工单解决 {}", ticketNo);
        return t;
    }

    /** 关闭，仅已解决可关。 */
    @Transactional
    public BankExceptionTicket close(String ticketNo) {
        BankExceptionTicket t = require(ticketNo);
        if (!Enums.TicketStatus.RESOLVED.name().equals(t.getStatus())) {
            throw new BizException("只有已解决的工单才能关闭，当前：" + t.getStatus());
        }
        t.setStatus(Enums.TicketStatus.CLOSED.name());
        t.setClosedAt(LocalDateTime.now());
        t.setUpdatedAt(LocalDateTime.now());
        tickets.update(t);
        log.info("工单关闭 {}", ticketNo);
        return t;
    }

    private void requireOpen(BankExceptionTicket t) {
        if (Enums.TicketStatus.RESOLVED.name().equals(t.getStatus()) || Enums.TicketStatus.CLOSED.name().equals(t.getStatus())) {
            throw new BizException("工单已解决或已关闭，不能再分派：" + t.getStatus());
        }
    }

    /**
     * 业务侧自动开单：开单失败不影响主流程。
     *
     * @param category    类别
     * @param sourceRef   来源单据号
     * @param title       标题
     * @param detail      描述
     * @param amountMinor 金额（分）
     * @param currency    币种
     * @param orgNo       法人
     * @param priority    优先级
     * @return 新单，失败返回 null
     */
    public BankExceptionTicket auto(String category, String sourceRef, String title, String detail,
                                    Long amountMinor, String currency, String orgNo, String priority) {
        try {
            return create(new TicketDTO(category, sourceRef, title, detail, amountMinor, currency, orgNo, priority));
        } catch (RuntimeException e) {
            log.warn("自动开单失败 {} {}：{}", category, sourceRef, e.getMessage());
            return null;
        }
    }
}