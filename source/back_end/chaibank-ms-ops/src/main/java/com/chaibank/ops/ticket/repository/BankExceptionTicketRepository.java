package com.chaibank.ops.ticket.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chaibank.ops.ticket.entity.BankExceptionTicket;
import com.chaibank.ops.ticket.mapper.BankExceptionTicketMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 差错工单仓储。 */
@Repository
@RequiredArgsConstructor
public class BankExceptionTicketRepository {

    private final BankExceptionTicketMapper mapper;

    /** 按单号取。 */
    public Optional<BankExceptionTicket> findByNo(String ticketNo) {
        return Optional.ofNullable(mapper.selectOne(new LambdaQueryWrapper<BankExceptionTicket>()
                .eq(BankExceptionTicket::getTicketNo, ticketNo)));
    }

    /** 条件列表，倒序。 */
    public List<BankExceptionTicket> list(String status, String category, int limit) {
        LambdaQueryWrapper<BankExceptionTicket> w = new LambdaQueryWrapper<BankExceptionTicket>()
                .eq(status != null && !status.isBlank(), BankExceptionTicket::getStatus, status)
                .eq(category != null && !category.isBlank(), BankExceptionTicket::getCategory, category)
                .orderByDesc(BankExceptionTicket::getCreatedAt)
                .last("limit " + limit);
        return mapper.selectList(w);
    }

    /** 各状态计数。 */
    public long countByStatus(String status) {
        return mapper.selectCount(new LambdaQueryWrapper<BankExceptionTicket>()
                .eq(BankExceptionTicket::getStatus, status));
    }

    /** 超期未结的工单：未打标、已过时限、仍未解决。 */
    public List<BankExceptionTicket> listOverdue(java.time.LocalDateTime now) {
        return mapper.selectList(new LambdaQueryWrapper<BankExceptionTicket>()
                .in(BankExceptionTicket::getStatus, "OPEN", "PROCESSING")
                .eq(BankExceptionTicket::getEscalated, 0)
                .isNotNull(BankExceptionTicket::getDueAt)
                .lt(BankExceptionTicket::getDueAt, now)
                .last("limit 200"));
    }

    /** 已超期（含已打标）的工单数。 */
    public long countOverdue(java.time.LocalDateTime now) {
        return mapper.selectCount(new LambdaQueryWrapper<BankExceptionTicket>()
                .in(BankExceptionTicket::getStatus, "OPEN", "PROCESSING")
                .isNotNull(BankExceptionTicket::getDueAt)
                .lt(BankExceptionTicket::getDueAt, now));
    }

    /** 新增。 */
    public void save(BankExceptionTicket ticket) {
        mapper.insert(ticket);
    }

    /** 更新。 */
    public void update(BankExceptionTicket ticket) {
        mapper.updateById(ticket);
    }
}