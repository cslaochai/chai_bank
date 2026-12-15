package com.chaibank.ops.export;

import com.chaibank.ops.compliance.entity.BankRegulatoryReport;
import com.chaibank.ops.compliance.service.ComplianceService;
import com.chaibank.ops.ticket.entity.BankExceptionTicket;
import com.chaibank.ops.ticket.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** 运营报表导出：工单与监管报送按 CSV 下，给周报月报直接用。 */
@RestController
@RequestMapping("/api/bank/export")
@RequiredArgsConstructor
public class OpsExportController {

    private final TicketService tickets;
    private final ComplianceService compliance;

    /**
     * 差错工单导出。
     *
     * @param status 状态过滤，可空
     * @param limit  条数
     * @return CSV
     */
    @GetMapping("/tickets.csv")
    public ResponseEntity<byte[]> ticketsCsv(@RequestParam(required = false) String status,
                                             @RequestParam(defaultValue = "500") int limit) {
        List<BankExceptionTicket> list = tickets.list(status, null, Math.min(Math.max(limit, 1), 2000));
        StringBuilder sb = new StringBuilder();
        sb.append("工单号,类别,标题,来源单据,金额(分),币种,优先级,状态,处理人,答复时限,超期,创建时间\n");
        for (BankExceptionTicket t : list) {
            sb.append(csv(t.getTicketNo())).append(',')
                    .append(csv(t.getCategory())).append(',')
                    .append(csv(t.getTitle())).append(',')
                    .append(csv(t.getSourceRef())).append(',')
                    .append(t.getAmountMinor() == null ? 0 : t.getAmountMinor()).append(',')
                    .append(csv(t.getCurrency())).append(',')
                    .append(csv(t.getPriority())).append(',')
                    .append(csv(t.getStatus())).append(',')
                    .append(csv(t.getAssignee())).append(',')
                    .append(t.getDueAt() == null ? "" : t.getDueAt()).append(',')
                    .append(t.getEscalated() != null && t.getEscalated() == 1 ? "是" : "否").append(',')
                    .append(t.getCreatedAt() == null ? "" : t.getCreatedAt()).append('\n');
        }
        return csvResponse(sb.toString(), "exception-tickets.csv");
    }

    /**
     * 监管报送导出。
     *
     * @param type  类型过滤，可空
     * @param limit 条数
     * @return CSV
     */
    @GetMapping("/reports.csv")
    public ResponseEntity<byte[]> reportsCsv(@RequestParam(required = false) String type,
                                             @RequestParam(defaultValue = "500") int limit) {
        List<BankRegulatoryReport> list = compliance.list(type, null, null, Math.min(Math.max(limit, 1), 2000));
        StringBuilder sb = new StringBuilder();
        sb.append("报送编号,类型,营业日,来源类型,来源单号,账号,对手方,金额(分),币种,状态,报送时间\n");
        for (BankRegulatoryReport r : list) {
            sb.append(csv(r.getReportNo())).append(',')
                    .append(csv(r.getReportType())).append(',')
                    .append(r.getBizDate() == null ? "" : r.getBizDate()).append(',')
                    .append(csv(r.getRefType())).append(',')
                    .append(csv(r.getRefNo())).append(',')
                    .append(csv(r.getAccountNo())).append(',')
                    .append(csv(r.getCounterparty())).append(',')
                    .append(r.getAmountMinor() == null ? 0 : r.getAmountMinor()).append(',')
                    .append(csv(r.getCurrency())).append(',')
                    .append(csv(r.getStatus())).append(',')
                    .append(r.getSubmittedAt() == null ? "" : r.getSubmittedAt()).append('\n');
        }
        return csvResponse(sb.toString(), "regulatory-reports.csv");
    }

    /** 转义逗号与引号。 */
    private static String csv(String v) {
        if (v == null) {
            return "";
        }
        String s = v.replace("\"", "\"\"");
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s + "\"" : s;
    }

    /** 统一按 UTF-8 BOM 输出，Excel 打开不乱码。 */
    private static ResponseEntity<byte[]> csvResponse(String body, String fileName) {
        byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        byte[] all = new byte[bom.length + content.length];
        System.arraycopy(bom, 0, all, 0, bom.length);
        System.arraycopy(content, 0, all, bom.length, content.length);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(all);
    }
}