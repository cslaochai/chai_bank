package com.chaibank.portal.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.MoneyText;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 业务回单：把一笔流水渲染成一页可打印的 HTML。
 *
 * <p>回单是账务凭证，只读取流水与账户快照，不做任何写入；同一笔流水重复打印内容一致，
 * 只有打印时间与验真码后缀会变。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReceiptService {

    private final BankTxnRepository txns;
    private final BankAccountRepository accounts;

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 渲染回单 HTML。 */
    public String render(String txnNo) {
        BankTxn txn = txns.findByTxnNo(txnNo);
        if (txn == null) {
            throw new BizException("流水不存在：" + txnNo);
        }
        BankAccount account = accounts.findByAccountNo(txn.getAccountNo()).orElse(null);
        String bankName = bankName(account == null ? null : account.getOrgNo());
        String direction = Enums.Direction.CREDIT.name().equals(txn.getDirection()) ? "收入" : "支出";
        String bizLabel = bizLabel(txn.getBizType());
        String amount = MoneyText.yuan(txn.getAmountMinor());
        String upper = MoneyText.of(txn.getAmountMinor());
        String balance = MoneyText.yuan(txn.getBalanceAfterMinor());
        String sign = Enums.Direction.CREDIT.name().equals(txn.getDirection()) ? "+" : "-";
        String verify = verifyCode(txn);

        StringBuilder h = new StringBuilder(4096);
        h.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<title>业务回单 ").append(esc(txn.getTxnNo())).append("</title>")
                .append("<style>")
                .append("*{box-sizing:border-box}")
                .append("body{font-family:'Microsoft YaHei','PingFang SC',sans-serif;margin:0;padding:24px;background:#eef1f5;color:#1f2a37}")
                .append(".sheet{width:760px;margin:0 auto;background:#fff;padding:36px 44px 28px;box-shadow:0 2px 14px rgba(0,0,0,.08)}")
                .append(".bank{font-size:20px;font-weight:700;letter-spacing:2px}")
                .append(".bank small{display:block;font-size:12px;font-weight:400;letter-spacing:0;color:#6b7785;margin-top:4px}")
                .append("h1{font-size:17px;text-align:center;margin:22px 0 4px;letter-spacing:6px;font-weight:600}")
                .append(".no{text-align:center;font-size:12px;color:#6b7785;margin-bottom:18px}")
                .append("table{width:100%;border-collapse:collapse;font-size:13px}")
                .append("th,td{border:1px solid #c9d2dd;padding:8px 10px;text-align:left;vertical-align:middle}")
                .append("th{background:#f5f8fb;width:112px;font-weight:500;color:#43505f}")
                .append(".amount{font-size:16px;font-weight:700}")
                .append(".upper{font-size:13px}")
                .append(".in{color:#0a7f52}.out{color:#b3261e}")
                .append(".foot{display:flex;justify-content:space-between;margin-top:18px;font-size:12px;color:#6b7785}")
                .append(".tips{margin-top:10px;font-size:11px;color:#8a95a3;line-height:1.7}")
                .append(".sign{margin-top:26px;display:flex;justify-content:space-between;font-size:12px;color:#43505f}")
                .append(".bar{width:760px;margin:14px auto 0;text-align:right}")
                .append("button{padding:7px 18px;font-size:13px;border:1px solid #1269b5;background:#1269b5;color:#fff;border-radius:4px;cursor:pointer}")
                .append("@media print{body{background:#fff;padding:0}.sheet{box-shadow:none;width:auto;padding:0 12mm}.bar{display:none}}")
                .append("</style></head><body>")
                .append("<div class=\"sheet\">")
                .append("<div class=\"bank\">").append(esc(bankName))
                .append("<small>").append(esc(bankName)).append(" · 客户账务凭证</small></div>")
                .append("<h1>业 务 回 单</h1>")
                .append("<div class=\"no\">回单编号：").append(esc(txn.getTxnNo())).append("</div>")
                .append("<table>")
                .append(row("户名", esc(account == null ? "-" : account.getAccountName())))
                .append(row("账号", esc(txn.getAccountNo())))
                .append(row("币种", esc(txn.getCurrency())))
                .append("<tr><th>交易方向</th><td class=\"").append(Enums.Direction.CREDIT.name().equals(txn.getDirection()) ? "in" : "out")
                .append("\">").append(direction).append("</td></tr>")
                .append("<tr><th>交易金额</th><td><span class=\"amount ")
                .append(Enums.Direction.CREDIT.name().equals(txn.getDirection()) ? "in" : "out")
                .append("\">").append(sign).append(" ").append(amount).append("</span>")
                .append(" <span class=\"upper\">（").append(upper).append("）</span></td></tr>")
                .append(row("业务类型", esc(bizLabel)))
                .append(row("对方户名", esc(nvl(txn.getCounterpartyName()))))
                .append(row("对方账号", esc(nvl(txn.getCounterpartyAccount()))))
                .append(row("关联业务号", esc(nvl(txn.getRefNo()))))
                .append(row("摘要", esc(nvl(txn.getRemark()))))
                .append(row("记账后余额", balance))
                .append(row("交易时间", txn.getOccurredAt() == null ? "-" : DT.format(txn.getOccurredAt())))
                .append(row("打印时间", DT.format(LocalDateTime.now())))
                .append("</table>")
                .append("<div class=\"sign\"><span>记账：系统自动</span><span>复核：-</span><span>验真码：").append(verify).append("</span></div>")
                .append("<div class=\"tips\">本回单由核心系统按账务流水自动生成，仅证明该笔账务已记账，不作为收款方到账承诺。")
                .append("如内容与账户明细不符，请在营业日起 30 日内向开户行提出查询。</div>")
                .append("</div>")
                .append("<div class=\"bar\"><button onclick=\"window.print()\">打印</button></div>")
                .append("</body></html>");
        log.info("打印回单 {} 账号 {} 金额 {}", txnNo, txn.getAccountNo(), txn.getAmountMinor());
        return h.toString();
    }

    /** 验真码：流水号后 6 位 + 金额与余额异或后取模，够演示核对用。 */
    private String verifyCode(BankTxn txn) {
        long mix = txn.getAmountMinor() * 31 + txn.getBalanceAfterMinor() * 17 + txn.getAccountNo().hashCode();
        String tail = txn.getTxnNo().length() > 6 ? txn.getTxnNo().substring(txn.getTxnNo().length() - 6) : txn.getTxnNo();
        return tail + "-" + String.format("%06d", Math.abs(mix) % 1000000);
    }

    /** 法人对应行名。 */
    private String bankName(String orgNo) {
        if ("CHB-SG".equals(orgNo)) {
            return "ChaiBank 境外分行";
        }
        return "ChaiBank 境内分行";
    }

    /** 业务类型中文，取枚举 label。 */
    private String bizLabel(String bizType) {
        try {
            return Enums.BizType.valueOf(bizType).label();
        } catch (IllegalArgumentException | NullPointerException e) {
            return nvl(bizType);
        }
    }

    private String row(String k, String v) {
        return "<tr><th>" + k + "</th><td>" + v + "</td></tr>";
    }

    private String nvl(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    /** 简单转义，回单只输出文本字段。 */
    private String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}