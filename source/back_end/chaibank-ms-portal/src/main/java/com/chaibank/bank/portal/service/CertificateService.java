package com.chaibank.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.MoneyText;
import com.chaibank.deposit.entity.BankTimeDeposit;
import com.chaibank.deposit.mapper.BankTimeDepositMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 存款类凭证：定期存单与存款证明，都是一页可打印 HTML。
 *
 * <p>只读取账户与存单快照，不改任何余额或状态。存款证明按开具时余额冻结口径展示，
 * 演示环境不真正冻结资金。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CertificateService {

    private final BankAccountRepository accounts;
    private final BankTimeDepositMapper deposits;

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** 存单凭证。 */
    public String depositCertificate(String depositNo) {
        BankTimeDeposit d = deposits.selectOne(new QueryWrapper<BankTimeDeposit>().eq("deposit_no", depositNo));
        if (d == null) {
            throw new BizException("存单不存在：" + depositNo);
        }
        BankAccount account = accounts.findByAccountNo(d.getAccountNo()).orElse(null);
        String bankName = account != null && "CHB-SG".equals(account.getOrgNo()) ? "ChaiBank 境外分行" : "ChaiBank 境内分行";
        String status = Enums.TimeDepositStatus.valueOf(d.getStatus()).label();
        long interest = d.getPaidInterestMinor() != null && d.getPaidInterestMinor() > 0
                ? d.getPaidInterestMinor() : (d.getInterestMinor() == null ? 0L : d.getInterestMinor());
        // 存续存单还没结息，按本金 × 年化 ÷ 12 × 期数试算一个预计利息，标注为预计
        boolean estimated = false;
        if (interest <= 0 && "ACTIVE".equals(d.getStatus())) {
            interest = BigDecimal.valueOf(d.getAmountMinor())
                    .multiply(d.getAnnualRate() == null ? BigDecimal.ZERO : d.getAnnualRate())
                    .divide(BigDecimal.valueOf(1200), 10, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(d.getTermMonths() == null ? 0 : d.getTermMonths()))
                    .setScale(0, RoundingMode.HALF_UP).longValue();
            estimated = true;
        }

        StringBuilder h = new StringBuilder(4096);
        h.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<title>单位定期存单 ").append(esc(depositNo)).append("</title>")
                .append("<style>")
                .append("*{box-sizing:border-box}")
                .append("body{font-family:'Microsoft YaHei','PingFang SC',sans-serif;margin:0;padding:24px;background:#eef1f5;color:#1f2a37}")
                .append(".sheet{width:760px;margin:0 auto;background:#fff;padding:36px 44px 28px;box-shadow:0 2px 14px rgba(0,0,0,.08)}")
                .append(".bank{font-size:20px;font-weight:700;letter-spacing:2px}")
                .append(".bank small{display:block;font-size:12px;font-weight:400;letter-spacing:0;color:#6b7785;margin-top:4px}")
                .append("h1{font-size:17px;text-align:center;margin:22px 0 4px;letter-spacing:6px;font-weight:600}")
                .append(".no{text-align:center;font-size:12px;color:#6b7785;margin-bottom:18px}")
                .append("table{width:100%;border-collapse:collapse;font-size:13px}")
                .append("th,td{border:1px solid #c9d2dd;padding:8px 10px;text-align:left}")
                .append("th{background:#f5f8fb;width:118px;font-weight:500;color:#43505f}")
                .append(".amount{font-size:16px;font-weight:700}")
                .append(".foot{display:flex;justify-content:space-between;margin-top:18px;font-size:12px;color:#6b7785}")
                .append(".tips{margin-top:10px;font-size:11px;color:#8a95a3;line-height:1.7}")
                .append(".bar{width:760px;margin:14px auto 0;text-align:right}")
                .append("button{padding:7px 18px;font-size:13px;border:1px solid #1269b5;background:#1269b5;color:#fff;border-radius:4px;cursor:pointer}")
                .append("@media print{body{background:#fff;padding:0}.sheet{box-shadow:none;width:auto;padding:0 12mm}.bar{display:none}}")
                .append("</style></head><body>")
                .append("<div class=\"sheet\">")
                .append("<div class=\"bank\">").append(esc(bankName))
                .append("<small>单位定期存款存单</small></div>")
                .append("<h1>单 位 定 期 存 单</h1>")
                .append("<div class=\"no\">存单号：").append(esc(depositNo)).append("</div>")
                .append("<table>")
                .append(row("存款人", esc(account == null ? "-" : account.getAccountName())))
                .append(row("结算账号", esc(d.getAccountNo())))
                .append(row("币种", esc(account == null ? "-" : account.getCurrency())))
                .append("<tr><th>存入金额</th><td><span class=\"amount\">").append(MoneyText.yuan(d.getAmountMinor()))
                .append("</span>（").append(MoneyText.of(d.getAmountMinor())).append("）</td></tr>")
                .append(row("存期", d.getTermMonths() + " 个月"))
                .append(row("利率", d.getAnnualRate() + "%"))
                .append(row("起息日", DAY.format(d.getStartDate())))
                .append(row("到期日", DAY.format(d.getMaturityDate())))
                .append(row(estimated ? "预计到期利息" : "到期利息", MoneyText.yuan(interest)))
                .append(row("自动转存", d.getAutoRenew() != null && d.getAutoRenew() == 1 ? "是" : "否"))
                .append(row("状态", status))
                .append(row("开立经办", esc(nvl(d.getOperator()))))
                .append("</table>")
                .append("<div class=\"foot\"><span>开立时间：").append(d.getCreatedAt() == null ? "-" : DT.format(d.getCreatedAt()))
                .append("</span><span>打印时间：").append(DT.format(LocalDateTime.now())).append("</span></div>")
                .append("<div class=\"tips\">本存单为记名式单位定期存款凭证，不得转让、质押需另行办理登记。")
                .append("提前支取按支取日挂牌活期利率计息，到期未支取按约定自动转存或不转存。</div>")
                .append("</div><div class=\"bar\"><button onclick=\"window.print()\">打印</button></div></body></html>");
        log.info("打印存单 {}", depositNo);
        return h.toString();
    }

    /** 存款证明：按账户当前余额出具。 */
    public String balanceCertificate(String accountNo) {
        BankAccount a = accounts.findByAccountNo(accountNo).orElse(null);
        if (a == null) {
            throw new BizException("账户不存在：" + accountNo);
        }
        String today = DAY.format(LocalDateTime.now());
        String certNo = "CDC" + today.replace("-", "") + accountNo.substring(Math.max(0, accountNo.length() - 6));
        String bankName = "CHB-SG".equals(a.getOrgNo()) ? "ChaiBank 境外分行" : "ChaiBank 境内分行";
        long balance = a.getBalanceMinor() == null ? 0L : a.getBalanceMinor();

        StringBuilder h = new StringBuilder(4096);
        h.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<title>存款证明 ").append(esc(certNo)).append("</title>")
                .append("<style>")
                .append("*{box-sizing:border-box}")
                .append("body{font-family:'Microsoft YaHei','PingFang SC',sans-serif;margin:0;padding:24px;background:#eef1f5;color:#1f2a37}")
                .append(".sheet{width:760px;margin:0 auto;background:#fff;padding:40px 46px 30px;box-shadow:0 2px 14px rgba(0,0,0,.08)}")
                .append(".bank{font-size:20px;font-weight:700;letter-spacing:2px}")
                .append(".bank small{display:block;font-size:12px;font-weight:400;letter-spacing:0;color:#6b7785;margin-top:4px}")
                .append("h1{font-size:18px;text-align:center;margin:26px 0 6px;letter-spacing:8px;font-weight:600}")
                .append(".no{text-align:center;font-size:12px;color:#6b7785;margin-bottom:24px}")
                .append(".body{font-size:13px;line-height:2.1}")
                .append(".body b{font-size:15px}")
                .append("table{width:100%;border-collapse:collapse;font-size:13px;margin:14px 0 6px}")
                .append("th,td{border:1px solid #c9d2dd;padding:8px 10px;text-align:left}")
                .append("th{background:#f5f8fb;width:118px;font-weight:500;color:#43505f}")
                .append(".amount{font-size:16px;font-weight:700}")
                .append(".sign{margin-top:34px;display:flex;justify-content:space-between;font-size:12.5px;color:#43505f}")
                .append(".tips{margin-top:14px;font-size:11px;color:#8a95a3;line-height:1.7}")
                .append(".bar{width:760px;margin:14px auto 0;text-align:right}")
                .append("button{padding:7px 18px;font-size:13px;border:1px solid #1269b5;background:#1269b5;color:#fff;border-radius:4px;cursor:pointer}")
                .append("@media print{body{background:#fff;padding:0}.sheet{box-shadow:none;width:auto;padding:0 14mm}.bar{display:none}}")
                .append("</style></head><body>")
                .append("<div class=\"sheet\">")
                .append("<div class=\"bank\">").append(esc(bankName))
                .append("<small>存款证明书</small></div>")
                .append("<h1>存 款 证 明</h1>")
                .append("<div class=\"no\">证明编号：").append(certNo).append("</div>")
                .append("<div class=\"body\">兹证明 <b>").append(esc(a.getAccountName()))
                .append("</b> 在我行开立").append("CHB-SG".equals(a.getOrgNo()) ? "境外" : "境内")
                .append("结算账户，账号 <b>").append(esc(a.getAccountNo()))
                .append("</b>，截至 <b>").append(today).append("</b> 营业终了，账户余额情况如下：</div>")
                .append("<table>")
                .append(row("账户名称", esc(a.getAccountName())))
                .append(row("账号", esc(a.getAccountNo())))
                .append(row("币种", esc(a.getCurrency())))
                .append(row("账户性质", accountTypeText(a.getAccountType())))
                .append("<tr><th>账户余额</th><td><span class=\"amount\">").append(MoneyText.yuan(balance))
                .append("</span>（").append(MoneyText.of(balance)).append("）</td></tr>")
                .append(row("可用余额", MoneyText.yuan(a.getAvailableMinor() == null ? balance : a.getAvailableMinor())))
                .append(row("账户状态", Enums.AccountStatus.valueOf(a.getStatus()).label()))
                .append("</table>")
                .append("<div class=\"body\">本证明仅用于证明上述账户在指定日期的存款余额，不作为担保、融资或对外承诺的依据，")
                .append("有效期自发文之日起 30 日。</div>")
                .append("<div class=\"sign\"><span>经办机构：").append(esc(bankName))
                .append("</span><span>开具日期：").append(today).append("</span></div>")
                .append("<div class=\"tips\">本证明由系统按账户快照自动出具，加盖业务章后有效。打印时间：")
                .append(DT.format(LocalDateTime.now())).append("</div>")
                .append("</div><div class=\"bar\"><button onclick=\"window.print()\">打印</button></div></body></html>");
        log.info("开具存款证明 {} 账号 {} 余额 {}", certNo, accountNo, balance);
        return h.toString();
    }

    /** 账户性质中文。 */
    private String accountTypeText(String code) {
        try {
            return Enums.AccountType.valueOf(code).label();
        } catch (IllegalArgumentException | NullPointerException e) {
            return nvl(code);
        }
    }

    private String row(String k, String v) {
        return "<tr><th>" + k + "</th><td>" + v + "</td></tr>";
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