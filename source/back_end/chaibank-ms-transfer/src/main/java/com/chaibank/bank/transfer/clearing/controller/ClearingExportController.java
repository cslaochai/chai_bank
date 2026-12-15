package com.chaibank.transfer.clearing.controller;

import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.service.ClearingMessageService;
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

/** 清算报文导出：给运营直接下 CSV，省得一条条看页面。 */
@RestController
@RequestMapping("/api/bank/clearing")
@RequiredArgsConstructor
public class ClearingExportController {

    private final ClearingMessageService clearing;

    /**
     * 最近清算报文导出为 CSV。
     *
     * @param limit 条数上限
     * @return CSV 文件
     */
    @GetMapping("/messages.csv")
    public ResponseEntity<byte[]> messagesCsv(@RequestParam(defaultValue = "500") int limit) {
        List<BankClearingMessage> list = clearing.latest(Math.min(Math.max(limit, 1), 2000));
        StringBuilder sb = new StringBuilder();
        sb.append("报文号,类型,场次,密钥版本,付款成员,收款成员,金额(分),币种,状态,拒绝码,时间\n");
        for (BankClearingMessage m : list) {
            sb.append(csv(m.getMsgId())).append(',')
                    .append(csv(m.getMsgType())).append(',')
                    .append(csv(m.getSessionNo())).append(',')
                    .append(m.getSignKeyVersion() == null ? "" : m.getSignKeyVersion()).append(',')
                    .append(csv(m.getSenderNo())).append(',')
                    .append(csv(m.getReceiverNo())).append(',')
                    .append(m.getAmountMinor() == null ? 0 : m.getAmountMinor()).append(',')
                    .append(csv(m.getCurrency())).append(',')
                    .append(csv(m.getStatus())).append(',')
                    .append(csv(m.getRejectCode())).append(',')
                    .append(m.getCreatedAt() == null ? "" : m.getCreatedAt()).append('\n');
        }
        return csvResponse(sb.toString(), "clearing-messages.csv");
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
    static ResponseEntity<byte[]> csvResponse(String body, String fileName) {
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