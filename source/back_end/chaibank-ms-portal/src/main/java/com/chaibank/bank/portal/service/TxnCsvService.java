package com.chaibank.portal.service;

import com.chaibank.account.dto.TxnQuery;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.common.Enums;
import com.chaibank.common.MoneyText;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 流水导出：按账户页当前筛选条件导 CSV，字段与对账单明细列保持一致。
 *
 * <p>用 BOM + CRLF，Excel 直接双击不乱码、不并成一行。
 */
@Service
@RequiredArgsConstructor
public class TxnCsvService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 单次导出上限，防止一把把内存拉满。 */
    public static final int MAX_ROWS = 10000;

    private final BankAccountService accounts;

    /** 生成 CSV 字节流。 */
    public byte[] build(TxnQuery query, int limit) {
        BankAccount account = accounts.require(query.accountNo());
        List<BankTxn> rows = accounts.exportTxns(query, Math.min(limit, MAX_ROWS));
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("户名,").append(cell(account.getAccountName())).append("\r\n");
        sb.append("账号,").append(cell(account.getAccountNo())).append("\r\n");
        sb.append("币种,").append(cell(account.getCurrency())).append("\r\n");
        sb.append("笔数,").append(rows.size()).append("\r\n");
        sb.append("导出时间,").append(LocalDateTime.now().format(TS)).append("\r\n\r\n");
        sb.append("流水号,交易时间,方向,业务类型,发生额,记账后余额,对方户名,对方账号,关联业务号,摘要\r\n");
        for (BankTxn t : rows) {
            sb.append(cell(t.getTxnNo())).append(',')
                    .append(cell(t.getOccurredAt() == null ? "" : t.getOccurredAt().format(TS))).append(',')
                    .append(cell(directionText(t.getDirection()))).append(',')
                    .append(cell(bizTypeText(t.getBizType()))).append(',')
                    .append(MoneyText.yuan(nz(t.getAmountMinor()))).append(',')
                    .append(MoneyText.yuan(nz(t.getBalanceAfterMinor()))).append(',')
                    .append(cell(t.getCounterpartyName())).append(',')
                    .append(cell(t.getCounterpartyAccount())).append(',')
                    .append(cell(t.getRefNo())).append(',')
                    .append(cell(t.getRemark())).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 建议文件名：账号后 6 位 + 日期，便于归档。 */
    public String fileName(TxnQuery query) {
        String no = query.accountNo();
        String tail = no.length() > 6 ? no.substring(no.length() - 6) : no;
        String from = query.from() == null ? "all" : query.from().toString().replace("-", "");
        String to = query.to() == null ? "now" : query.to().toString().replace("-", "");
        return "bank_txn_" + tail + "_" + from + "_" + to + ".csv";
    }

    private String directionText(String code) {
        for (Enums.Direction d : Enums.Direction.values()) {
            if (d.name().equals(code)) {
                return d.label();
            }
        }
        return code == null ? "" : code;
    }

    private String bizTypeText(String code) {
        for (Enums.BizType b : Enums.BizType.values()) {
            if (b.name().equals(code)) {
                return b.label();
            }
        }
        return code == null ? "" : code;
    }

    private long nz(Long v) {
        return v == null ? 0L : v;
    }

    /** 转义：含逗号、引号、换行的字段整体加引号，内部引号翻倍。 */
    private String cell(String v) {
        if (v == null || v.isEmpty()) {
            return "";
        }
        String s = v.replace("\r", " ").replace("\n", " ");
        if (s.contains(",") || s.contains("\"")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}