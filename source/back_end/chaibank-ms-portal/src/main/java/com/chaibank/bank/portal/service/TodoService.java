package com.chaibank.portal.service;

import com.chaibank.common.Enums;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 待办聚合：把需要人动手的事收成一处，网银顶栏铃铛与首页都用它。
 * 只读，不改动任何业务状态。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TodoService {

    /** 借据到期预警天数。 */
    private static final int LOAN_DUE_WARN_DAYS = 7;

    private final JdbcTemplate jdbc;

    /**
     * 全部待办。
     *
     * @return total 总数；items 明细
     */
    public Map<String, Object> todos() {
        List<Map<String, Object>> items = new ArrayList<>();

        items.add(item("transfer-approval", "转账待复核", "需要复核员逐笔放行",
                count("select count(*) from bank_transfer_order where status = ?",
                        Enums.TransferStatus.PENDING_APPROVAL.name()),
                "warn", "/transfers"));

        items.add(item("batch-approval", "代发待复核", "批量指令已校验、等复核执行",
                count("select count(*) from bank_batch_payment where status in (?, ?)",
                        Enums.BatchStatus.VALIDATED.name(), Enums.BatchStatus.PENDING_APPROVAL.name()),
                "warn", "/batch"));

        items.add(item("loan-overdue", "借据已逾期", "到期未还，需催收或转呆账",
                count("select count(*) from bank_loan where status = ?", Enums.LoanStatus.OVERDUE.name()),
                "danger", "/credits"));

        items.add(item("loan-due", "借据临近到期", LOAN_DUE_WARN_DAYS + " 天内到期，可提前提示客户",
                count("select count(*) from bank_loan where status = ? and due_date <= date_add(curdate(), interval ? day)",
                        Enums.LoanStatus.ACTIVE.name(), LOAN_DUE_WARN_DAYS),
                "warn", "/credits"));

        items.add(item("deposit-matured", "定期已到期待支取", "按约定利率结息，本金等客户来取",
                count("select count(*) from bank_time_deposit where status = ?", Enums.TimeDepositStatus.MATURED.name()),
                "normal", "/time-deposits"));

        items.add(item("ticket-open", "差错工单待处理", "未结工单，注意答复时限",
                count("select count(*) from bank_exception_ticket where status in (?, ?)",
                        Enums.TicketStatus.OPEN.name(), Enums.TicketStatus.PROCESSING.name()),
                "warn", "/ops"));

        items.add(item("freeze-active", "账户冻结生效中", "解冻需走审批留痕",
                count("select count(*) from bank_account_freeze where status = ?", Enums.FreezeStatus.ACTIVE.name()),
                "normal", "/freezes"));

        long total = 0;
        long urgent = 0;
        for (Map<String, Object> it : items) {
            long c = (long) it.get("count");
            total += c;
            if (c > 0 && ("danger".equals(it.get("level")) || "warn".equals(it.get("level")))) {
                urgent += c;
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total", total);
        r.put("urgent", urgent);
        r.put("items", items);
        return r;
    }

    /** 计价条待办。 */
    private Map<String, Object> item(String key, String title, String hint, long count,
                                     String level, String path) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("title", title);
        m.put("hint", hint);
        m.put("count", count);
        m.put("level", level);
        m.put("path", path);
        return m;
    }

    /** 计数，出错按 0 记，不让某张表的问题拖垮整个待办。 */
    private long count(String sql, Object... args) {
        try {
            Long n = jdbc.queryForObject(sql, Long.class, args);
            return n == null ? 0L : n;
        } catch (RuntimeException e) {
            log.warn("待办计数失败：{}", e.getMessage());
            return 0L;
        }
    }
}
