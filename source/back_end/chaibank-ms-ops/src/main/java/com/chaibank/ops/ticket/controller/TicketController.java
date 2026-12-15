package com.chaibank.ops.ticket.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.ops.ticket.dto.TicketDTO;
import com.chaibank.ops.ticket.entity.BankExceptionTicket;
import com.chaibank.ops.ticket.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 差错工单接口：建单、分派、解决、关闭、看板计数。 */
@RestController
@RequestMapping("/api/bank/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService tickets;

    /** 工单列表。 */
    @GetMapping
    public ApiResult<List<BankExceptionTicket>> list(@RequestParam(required = false) String status,
                                                     @RequestParam(required = false) String category,
                                                     @RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(tickets.list(status, category, limit));
    }

    /** 各状态计数。 */
    @GetMapping("/summary")
    public ApiResult<Map<String, Long>> summary() {
        return ApiResult.ok(tickets.summary());
    }

    /** 工单详情。 */
    @GetMapping("/{ticketNo}")
    public ApiResult<BankExceptionTicket> detail(@PathVariable String ticketNo) {
        return ApiResult.ok(tickets.require(ticketNo));
    }

    /** 超期未结的工单。 */
    @GetMapping("/overdue")
    public ApiResult<List<BankExceptionTicket>> overdue() {
        return ApiResult.ok(tickets.overdue());
    }

    /** 手动触发一次 SLA 巡检（演示用，平时由调度器每分钟跑）。 */
    @PostMapping("/sla/scan")
    public ApiResult<Map<String, Object>> slaScan() {
        int n = tickets.escalateOverdue();
        return ApiResult.ok(Map.of("escalated", n));
    }

    /** 建单。 */
    @PostMapping
    public ApiResult<BankExceptionTicket> create(@RequestBody TicketDTO dto) {
        return ApiResult.ok(tickets.create(dto));
    }

    /** 分派。 */
    @PostMapping("/{ticketNo}/assign")
    public ApiResult<BankExceptionTicket> assign(@PathVariable String ticketNo, @RequestParam String assignee) {
        return ApiResult.ok(tickets.assign(ticketNo, assignee));
    }

    /** 解决。 */
    @PostMapping("/{ticketNo}/resolve")
    public ApiResult<BankExceptionTicket> resolve(@PathVariable String ticketNo, @RequestParam String resolution) {
        return ApiResult.ok(tickets.resolve(ticketNo, resolution));
    }

    /** 关闭。 */
    @PostMapping("/{ticketNo}/close")
    public ApiResult<BankExceptionTicket> close(@PathVariable String ticketNo) {
        return ApiResult.ok(tickets.close(ticketNo));
    }
}