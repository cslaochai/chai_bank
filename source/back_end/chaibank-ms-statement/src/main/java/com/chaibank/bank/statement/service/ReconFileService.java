package com.chaibank.statement.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.entity.BankTxn;
import com.chaibank.account.repository.BankTxnRepository;
import com.chaibank.account.service.BankAccountService;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.org.entity.BankOrg;
import com.chaibank.org.service.BankOrgService;
import com.chaibank.statement.entity.BankReconFile;
import com.chaibank.statement.repository.BankReconFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 日终对账文件：把法人名下全部账户当日流水打成一份定长顺序文件。
 *
 * <p>文件三段式，和银联/网联下发的清算文件同一套结构：
 * 头 HDR（谁、哪天、几笔、多少钱）、明细 DTL（逐笔）、尾 TRL（笔数 + 合计 + 校验值）。
 * 平台侧先核头尾，再逐笔勾对，校验值对不上整份文件直接退回。
 */
@Service
@RequiredArgsConstructor
public class ReconFileService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final BankOrgService orgs;
    private final BankAccountService accounts;
    private final BankTxnRepository txns;
    private final BankReconFileRepository files;

    /**
     * 生成（或重跑）某法人某日的对账文件。
     *
     * @param orgNo 法人号
     * @param date  业务日期，空取当天
     * @return 文件登记信息
     */
    @Transactional
    public BankReconFile generate(String orgNo, LocalDate date) {
        BankOrg org = orgs.require(orgNo);
        LocalDate day = date == null ? LocalDate.now() : date;
        if (day.isAfter(LocalDate.now())) {
            throw new BizException("不能生成未来日期的对账文件");
        }
        List<BankTxn> rows = new ArrayList<>();
        for (BankAccount account : accounts.listAccounts(orgNo)) {
            rows.addAll(txns.listOfDay(account.getAccountNo(), day));
        }
        rows.sort(Comparator.comparing(BankTxn::getOccurredAt)
                .thenComparing(t -> t.getTxnNo() == null ? "" : t.getTxnNo()));

        long credit = rows.stream().filter(t -> Enums.Direction.CREDIT.name().equals(t.getDirection()))
                .mapToLong(BankTxn::getAmountMinor).sum();
        long debit = rows.stream().filter(t -> Enums.Direction.DEBIT.name().equals(t.getDirection()))
                .mapToLong(BankTxn::getAmountMinor).sum();

        BankReconFile file = files.findByOrgAndDate(orgNo, day).orElseGet(BankReconFile::new);
        if (file.getFileNo() == null) {
            file.setFileNo(IdGen.next("RFC"));
        }
        file.setOrgNo(org.getOrgNo());
        file.setBizDate(day);
        file.setFileName("RECON_" + org.getOrgNo() + "_" + day + ".txt");
        file.setLineCount(rows.size());
        file.setCreditMinor(credit);
        file.setDebitMinor(debit);
        file.setChecksum(checksum(rows.size(), credit, debit));
        file.setStatus("GENERATED");
        file.setCreatedAt(LocalDateTime.now());
        if (file.getId() == null) {
            files.save(file);
        } else {
            files.update(file);
        }
        return file;
    }

    /** 文件列表。 */
    public List<BankReconFile> list(String orgNo, int limit) {
        return files.list(orgNo, Math.min(Math.max(limit, 1), 100));
    }

    /** 按文件号取登记信息。 */
    public BankReconFile require(String fileNo) {
        return files.findByNo(fileNo).orElseThrow(() -> new BizException("对账文件不存在：" + fileNo));
    }

    /**
     * 生成文件正文：HDR / DTL... / TRL。
     *
     * <p>金额一律按「分」给整数，避免小数点在定长文件里错位；平台侧解析后再转元展示。
     *
     * @param fileNo 文件号
     * @return 文件正文
     */
    public String content(String fileNo) {
        BankReconFile file = require(fileNo);
        BankOrg org = orgs.require(file.getOrgNo());
        List<BankTxn> rows = new ArrayList<>();
        for (BankAccount account : accounts.listAccounts(file.getOrgNo())) {
            rows.addAll(txns.listOfDay(account.getAccountNo(), file.getBizDate()));
        }
        rows.sort(Comparator.comparing(BankTxn::getOccurredAt)
                .thenComparing(t -> t.getTxnNo() == null ? "" : t.getTxnNo()));

        StringBuilder sb = new StringBuilder();
        sb.append("HDR|").append(file.getFileNo()).append('|').append(org.getOrgNo()).append('|')
                .append(org.getBic()).append('|').append(file.getBizDate()).append('|')
                .append(org.getBaseCurrency()).append('|').append(file.getLineCount()).append('|')
                .append(file.getCreditMinor()).append('|').append(file.getDebitMinor()).append('\n');
        int seq = 0;
        for (BankTxn t : rows) {
            seq++;
            sb.append("DTL|").append(seq).append('|').append(t.getTxnNo()).append('|')
                    .append(t.getOccurredAt() == null ? "" : TS.format(t.getOccurredAt())).append('|')
                    .append(t.getAccountNo()).append('|')
                    .append(Enums.Direction.CREDIT.name().equals(t.getDirection()) ? "C" : "D").append('|')
                    .append(t.getAmountMinor()).append('|').append(t.getCurrency()).append('|')
                    .append(t.getBizType()).append('|').append(nvl(t.getRefNo())).append('|')
                    .append(nvl(t.getCounterpartyAccount())).append('|')
                    .append(t.getBalanceAfterMinor() == null ? 0 : t.getBalanceAfterMinor()).append('\n');
        }
        sb.append("TRL|").append(file.getLineCount()).append('|').append(file.getCreditMinor()).append('|')
                .append(file.getDebitMinor()).append('|').append(file.getChecksum()).append('\n');
        return sb.toString();
    }

    /** 校验值：笔数、贷记、借记三者混算，尾数 8 位十六进制。 */
    private String checksum(int count, long credit, long debit) {
        long mixed = (credit * 31L + debit * 17L + count) & 0xFFFFFFFFL;
        return String.format("%08X", mixed);
    }

    private String nvl(String v) {
        return v == null ? "" : v.replace('|', ' ');
    }

    /** 元展示，前端提示用。 */
    public String yuan(long minor) {
        return BigDecimal.valueOf(minor).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP).toPlainString();
    }
}