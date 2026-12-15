package com.chaibank.acquiring.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.acquiring.entity.BankSettleFile;
import com.chaibank.acquiring.entity.CardAuth;
import com.chaibank.acquiring.repository.BankSettleFileRepository;
import com.chaibank.acquiring.repository.CardAuthRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.org.service.BankOrgService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 卡组织清算文件（VSS 口径）生成。
 *
 * <p>文件三段式：批次头 HDR、明细 TC05（一笔授权一条）、尾 TRL（笔数 + 合计 + 校验值）。
 * 收单行拿到文件先核头尾，再按 authNo 与自家流水逐笔对；对不上就是清算差错。
 *
 * <p>真实 VSS 里还有 interchange、卡组织手续费、跨境附加费等字段，这里手续费在平台侧算，
 * 银行侧只做本金清算，净额 = 贷记 - 借记。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VssSettleService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final CardAuthRepository auths;
    private final BankSettleFileRepository files;
    private final BankOrgService orgs;

    /**
     * 生成某法人某日某币种的清算文件（可重跑覆盖）。
     *
     * @param orgNo    法人号，如 CHB-CN
     * @param bizDate  业务日期，空取当天
     * @param currency 币种，如 CNY
     * @return 文件登记信息
     */
    @Transactional
    public BankSettleFile generate(String orgNo, LocalDate bizDate, String currency) {
        return generate(orgNo, bizDate, currency, false);
    }

    /**
     * 生成清算文件。
     *
     * <p>普通生成按「法人 + 日期 + 币种」覆盖同一份；卡组织当天发现明细有误会重出更正版，
     * 此时 force=true：新建一条记录、版本号 +1、批次号带 -R2 后缀，旧版本置 SUPERSEDED。
     *
     * @param force true 表示重出更正版，不复用旧记录
     */
    @Transactional
    public BankSettleFile generate(String orgNo, LocalDate bizDate, String currency, boolean force) {
        String org = orgNo == null || orgNo.isBlank() ? "CHB-CN" : orgNo;
        orgs.require(org);
        LocalDate day = bizDate == null ? LocalDate.now() : bizDate;
        if (day.isAfter(LocalDate.now())) {
            throw new BizException("不能生成未来日期的清算文件");
        }
        String cur = currency == null || currency.isBlank() ? "CNY" : currency.toUpperCase();

        List<CardAuth> rows = auths.list(Wrappers.<CardAuth>lambdaQuery()
                .eq(CardAuth::getOrgNo, org)
                .eq(CardAuth::getCurrency, cur)
                .eq(CardAuth::getResult, "APPROVED")
                .in(CardAuth::getAuthType, List.of("AUTH", "CAPTURE"))
                .ge(CardAuth::getCreatedAt, day.atStartOfDay())
                .lt(CardAuth::getCreatedAt, day.plusDays(1).atStartOfDay())
                .orderByAsc(CardAuth::getCreatedAt));
        if (rows.isEmpty()) {
            throw new BizException(org + " " + day + " " + cur + " 没有可清算的授权，先跑几笔交易");
        }

        long credit = rows.stream().mapToLong(r -> r.getAmountMinor() == null ? 0L : r.getAmountMinor()).sum();
        long debit = 0L;
        long net = credit - debit;
        int revision = force ? files.maxRevision(org, day, cur) + 1 : 1;
        String batchNo = "VSS" + day.format(DAY) + org.replace("-", "") + cur
                + (revision > 1 ? "-R" + revision : "");

        StringBuilder sb = new StringBuilder(rows.size() * 96);
        sb.append(String.format("HDR|VSS-110|%s|%s|%s|%s|%d|%d%n",
                org, day.format(DAY), cur, batchNo, rows.size(), net));
        int seq = 0;
        for (CardAuth r : rows) {
            seq++;
            sb.append(String.format("TC05|%s|%s|%s|%d|%s|%s|%s|%s|%s|%s%n",
                    r.getAuthNo(),
                    r.getCardNoMasked(),
                    r.getCardBin(),
                    r.getAmountMinor() == null ? 0L : r.getAmountMinor(),
                    r.getCurrency(),
                    r.getMcc() == null ? "5999" : r.getMcc(),
                    r.getChannel() == null ? "ECOM" : r.getChannel(),
                    r.getResponseCode() == null ? "00" : r.getResponseCode(),
                    r.getMti() == null ? "0100" : r.getMti(),
                    String.format("%06d", seq),
                    r.getCreatedAt() == null ? "" : r.getCreatedAt().toString()));
        }
        String checksum = sha256(sb.toString()).substring(0, 16);
        sb.append(String.format("TRL|%d|%d|%d|%d|%s%n", rows.size(), credit, debit, net, checksum));

        BankSettleFile file;
        if (force) {
            // 更正重出：旧版本让位，只保留最新版为有效文件
            files.listByKey(org, day, cur).stream()
                    .filter(f -> !Enums.SettleFileStatus.CREDITED.name().equals(f.getStatus())
                            && !Enums.SettleFileStatus.SUPERSEDED.name().equals(f.getStatus()))
                    .forEach(f -> {
                        f.setStatus(Enums.SettleFileStatus.SUPERSEDED.name());
                        files.updateById(f);
                    });
            file = new BankSettleFile();
            file.setFileNo(IdGen.next("VSS"));
        } else {
            file = files.find(org, day, cur).orElseGet(BankSettleFile::new);
            if (file.getFileNo() == null) {
                file.setFileNo(IdGen.next("VSS"));
            }
        }
        file.setRevision(revision);
        file.setOrgNo(org);
        file.setBizDate(day);
        file.setCardBrand(cur.equals("CNY") ? Enums.CardBrand.UNIONPAY.name() : Enums.CardBrand.VISA.name());
        file.setBatchNo(batchNo);
        file.setCurrency(cur);
        file.setRecordCount(rows.size());
        file.setCreditMinor(credit);
        file.setDebitMinor(debit);
        file.setNetMinor(net);
        file.setChecksum(checksum);
        file.setContent(sb.toString());
        file.setStatus(Enums.SettleFileStatus.GENERATED.name());
        file.setCreatedAt(LocalDateTime.now());
        files.saveOrUpdate(file);
        log.info("清算文件生成 fileNo={} org={} day={} cur={} 笔数={} 净额={}",
                file.getFileNo(), org, day, cur, rows.size(), net);
        return file;
    }

    /** 按文件号取全文。 */
    public BankSettleFile require(String fileNo) {
        return files.findByNo(fileNo).orElseThrow(() -> new BizException("清算文件不存在：" + fileNo));
    }

    /** 最近的清算文件。 */
    public List<BankSettleFile> list(String orgNo, int limit) {
        return files.list(orgNo, Math.min(Math.max(limit, 1), 200));
    }

    private static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("校验值计算失败", e);
        }
    }
}