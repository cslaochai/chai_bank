package com.chaibank.portal.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.Enums;
import com.chaibank.common.MoneyText;
import com.chaibank.statement.entity.BankStatement;
import com.chaibank.statement.service.StatementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 对账单打印：把某账户某日的对账单渲成一页 A4 横向 HTML，供客户盖章存档。
 *
 * <p>正文是当日逐笔，表尾给收付合计与期末余额；不改对账单状态，纯粹是展示层。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatementPrintService {

    private final StatementService statements;
    private final BankTxnRepository txns;
    private final BankAccountRepository accounts;

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 渲染对账单 HTML。 */
    public String render(String statementNo) {
        BankStatement st = statements.require(statementNo);
        BankAccount account = accounts.findByAccountNo(st.getAccountNo()).orElse(null);
        List<BankTxn> rows = txns.listOfDay(st.getAccountNo(), st.getStatementDate());
        String bankName = account != null && "CHB-SG".equals(account.getOrgNo()) ? "ChaiBank 境外分行" : "ChaiBank 境内分行";

        // 打印按打印时流水重算，保证页面四项金额与明细自洽；若与单头快照不同，说明单头生成后账户又有交易
        long opening = txns.lastBalanceBefore(st.getAccountNo(), st.getStatementDate());
        long credit = rows.stream().filter(t -> Enums.Direction.CREDIT.name().equals(t.getDirection()))
                .mapToLong(BankTxn::getAmountMinor).sum();
        long debit = rows.stream().filter(t -> Enums.Direction.DEBIT.name().equals(t.getDirection()))
                .mapToLong(BankTxn::getAmountMinor).sum();
        long closing = opening + credit - debit;
        boolean stale = !Long.valueOf(opening).equals(st.getOpeningMinor())
                || !Long.valueOf(credit).equals(st.getCreditMinor())
                || !Long.valueOf(debit).equals(st.getDebitMinor())
                || rows.size() != (st.getTxnCount() == null ? 0 : st.getTxnCount());

        StringBuilder h = new StringBuilder(8192);
        h.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<title>对账单 ").append(esc(st.getStatementNo())).append("</title>")
                .append("<style>")
                .append("*{box-sizing:border-box}")
                .append("body{font-family:'Microsoft YaHei','PingFang SC',sans-serif;margin:0;padding:22px;background:#eef1f5;color:#1f2a37}")
                .append(".sheet{width:1080px;margin:0 auto;background:#fff;padding:30px 36px 26px;box-shadow:0 2px 14px rgba(0,0,0,.08)}")
                .append(".bank{font-size:19px;font-weight:700;letter-spacing:2px}")
                .append(".bank small{display:block;font-size:12px;font-weight:400;letter-spacing:0;color:#6b7785;margin-top:4px}")
                .append("h1{font-size:16px;text-align:center;margin:18px 0 4px;letter-spacing:5px;font-weight:600}")
                .append(".no{text-align:center;font-size:12px;color:#6b7785;margin-bottom:14px}")
                .append(".meta{width:100%;border-collapse:collapse;font-size:12px;margin-bottom:10px}")
                .append(".meta th{background:#f5f8fb;font-weight:500;color:#43505f;border:1px solid #c9d2dd;padding:6px 8px;text-align:left;width:88px}")
                .append(".meta td{border:1px solid #c9d2dd;padding:6px 8px}")
                .append(".sum{display:flex;gap:26px;font-size:12px;margin:8px 0 12px;padding:8px 10px;background:#f7fafc;border:1px solid #dbe4ee}")
                .append(".sum b{font-size:13px}")
                .append("table.detail{width:100%;border-collapse:collapse;font-size:11.5px}")
                .append("table.detail th,table.detail td{border:1px solid #c9d2dd;padding:5px 6px;text-align:left}")
                .append("table.detail th{background:#f5f8fb;font-weight:500;color:#43505f;white-space:nowrap}")
                .append("td.num{text-align:right;white-space:nowrap}")
                .append(".in{color:#0a7f52}.out{color:#b3261e}")
                .append(".empty{text-align:center;color:#8a95a3;padding:18px 0}")
                .append(".stale{margin:0 0 10px;padding:8px 10px;font-size:11.5px;color:#8a5a00;background:#fff8e6;border:1px solid #f0d79a}")
                .append(".foot{display:flex;justify-content:space-between;margin-top:16px;font-size:11.5px;color:#6b7785}")
                .append(".tips{margin-top:8px;font-size:11px;color:#8a95a3;line-height:1.7}")
                .append(".bar{width:1080px;margin:12px auto 0;text-align:right}")
                .append("button{padding:7px 18px;font-size:13px;border:1px solid #1269b5;background:#1269b5;color:#fff;border-radius:4px;cursor:pointer}")
                .append("@media print{@page{size:A4 landscape;margin:10mm}body{background:#fff;padding:0}.sheet{box-shadow:none;width:auto;padding:0}.bar{display:none}}")
                .append("</style></head><body>")
                .append("<div class=\"sheet\">")
                .append("<div class=\"bank\">").append(esc(bankName)).append("<small>客户账户对账单</small></div>")
                .append("<h1>账 户 对 账 单</h1>")
                .append("<div class=\"no\">对账单号：").append(esc(st.getStatementNo())).append("</div>");
        if (stale) {
            h.append("<div class=\"stale\">该对账单生成后账户又有交易，本页四项金额与明细已按打印时流水重算；")
                    .append("如需固化凭证，请回对账单页面按同一日期重新生成。</div>");
        }
        h.append("<table class=\"meta\"><tr>")
                .append("<th>户名</th><td>").append(esc(account == null ? "-" : account.getAccountName())).append("</td>")
                .append("<th>账号</th><td>").append(esc(st.getAccountNo())).append("</td>")
                .append("<th>币种</th><td>").append(esc(account == null ? "-" : account.getCurrency())).append("</td>")
                .append("</tr><tr>")
                .append("<th>对账日</th><td>").append(st.getStatementDate()).append("</td>")
                .append("<th>笔数</th><td>").append(rows.size()).append("</td>")
                .append("<th>状态</th><td>已生成</td>")
                .append("</tr></table>")
                .append("<div class=\"sum\">")
                .append("<span>期初余额 <b>").append(MoneyText.yuan(opening)).append("</b></span>")
                .append("<span>收入合计 <b class=\"in\">").append(MoneyText.yuan(credit)).append("</b></span>")
                .append("<span>支出合计 <b class=\"out\">").append(MoneyText.yuan(debit)).append("</b></span>")
                .append("<span>期末余额 <b>").append(MoneyText.yuan(closing)).append("</b>（").append(MoneyText.of(closing)).append("）</span>")
                .append("</div>")
                .append("<table class=\"detail\"><thead><tr>")
                .append("<th>序号</th><th>发生时间</th><th>方向</th><th>金额</th><th>业务类型</th>")
                .append("<th>对方户名</th><th>对方账号</th><th>关联业务号</th><th>记账后余额</th><th>摘要</th>")
                .append("</tr></thead><tbody>");
        if (rows.isEmpty()) {
            h.append("<tr><td class=\"empty\" colspan=\"10\">当日无交易</td></tr>");
        } else {
            int i = 1;
            for (BankTxn t : rows) {
                boolean isCredit = Enums.Direction.CREDIT.name().equals(t.getDirection());
                h.append("<tr>")
                        .append("<td class=\"num\">").append(i++).append("</td>")
                        .append("<td>").append(t.getOccurredAt() == null ? "-" : DT.format(t.getOccurredAt())).append("</td>")
                        .append("<td>").append(isCredit ? "收入" : "支出").append("</td>")
                        .append("<td class=\"num ").append(isCredit ? "in" : "out").append("\">")
                        .append(isCredit ? "+" : "-").append(MoneyText.yuan(t.getAmountMinor())).append("</td>")
                        .append("<td>").append(esc(bizLabel(t.getBizType()))).append("</td>")
                        .append("<td>").append(esc(nvl(t.getCounterpartyName()))).append("</td>")
                        .append("<td>").append(esc(nvl(t.getCounterpartyAccount()))).append("</td>")
                        .append("<td>").append(esc(nvl(t.getRefNo()))).append("</td>")
                        .append("<td class=\"num\">").append(MoneyText.yuan(t.getBalanceAfterMinor())).append("</td>")
                        .append("<td>").append(esc(nvl(t.getRemark()))).append("</td>")
                        .append("</tr>");
            }
        }
        h.append("</tbody></table>")
                .append("<div class=\"foot\"><span>制单：系统自动</span><span>打印时间：").append(DT.format(LocalDateTime.now()))
                .append("</span><span>共 ").append(rows.size()).append(" 笔</span></div>")
                .append("<div class=\"tips\">本对账单按账户日终流水生成，期初加收入减支出等于期末。")
                .append("如与账面不符，请在收到后 30 日内向开户行提出查询，逾期视为确认。</div>")
                .append("</div>")
                .append("<div class=\"bar\"><button onclick=\"window.print()\">打印</button></div>")
                .append("</body></html>");
        log.info("打印对账单 {} 账号 {} 笔数 {}", statementNo, st.getAccountNo(), rows.size());
        return h.toString();
    }

    private String bizLabel(String bizType) {
        try {
            return Enums.BizType.valueOf(bizType).label();
        } catch (IllegalArgumentException | NullPointerException e) {
            return nvl(bizType);
        }
    }

    private String nvl(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    private String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}