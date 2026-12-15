package com.chaibank.acquiring.service;

import com.chaibank.acquiring.entity.BankFileDelivery;
import com.chaibank.acquiring.entity.BankSettleFile;
import com.chaibank.acquiring.repository.BankFileDeliveryRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 清算文件投递：生成文件只完成一半，送到对方并拿回回执才算闭环。
 *
 * <p>演示环境把 SFTP 通道抽象成状态机：`PENDING → SENT → ACKED`，失败可置 `FAILED` 后重投，
 * 重投次数累加；同一清算文件重复登记只保留最近一条，避免重复投递。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileDeliveryService {

    private final BankFileDeliveryRepository deliveries;
    private final VssSettleService settleFiles;

    /**
     * 登记投递：从清算文件快照文件名、大小与校验值。
     *
     * @param fileNo 清算文件号
     * @return 投递记录
     */
    @Transactional
    public BankFileDelivery createFromSettleFile(String fileNo) {
        BankSettleFile f = settleFiles.require(fileNo);
        BankFileDelivery exist = deliveries.findByFileNo(fileNo);
        if (exist != null) {
            return exist;
        }
        BankFileDelivery d = new BankFileDelivery();
        d.setDeliveryNo(IdGen.next("FD"));
        d.setFileNo(f.getFileNo());
        d.setFileType("VSS_CLEARING");
        d.setBizDate(f.getBizDate());
        d.setOrgNo(f.getOrgNo());
        d.setCurrency(f.getCurrency());
        d.setFileName("VSS_" + f.getOrgNo() + "_" + f.getBizDate().toString().replace("-", "")
                + "_" + f.getCurrency() + ".txt");
        d.setFileSize(f.getContent() == null ? 0 : f.getContent().getBytes().length);
        d.setChecksum(f.getChecksum());
        d.setChannel("SFTP");
        d.setStatus(Enums.DeliveryStatus.PENDING.name());
        d.setRetryCount(0);
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        deliveries.save(d);
        log.info("清算文件登记投递 {} -> {}", fileNo, d.getDeliveryNo());
        return d;
    }

    /**
     * 投递（模拟 SFTP 上传）。
     *
     * @param deliveryNo 投递编号
     * @return 投递后的记录
     */
    @Transactional
    public BankFileDelivery send(String deliveryNo) {
        BankFileDelivery d = require(deliveryNo);
        if (!Enums.DeliveryStatus.PENDING.name().equals(d.getStatus())
                && !Enums.DeliveryStatus.FAILED.name().equals(d.getStatus())) {
            throw new BizException("只有待投或失败的记录可以投递：" + deliveryNo);
        }
        d.setStatus(Enums.DeliveryStatus.SENT.name());
        d.setSentAt(LocalDateTime.now());
        d.setRemark(null);
        d.setUpdatedAt(LocalDateTime.now());
        deliveries.updateById(d);
        log.info("清算文件投递 {} {}", deliveryNo, d.getFileName());
        return d;
    }

    /**
     * 对方回执。
     *
     * @param deliveryNo 投递编号
     * @return 回执后的记录
     */
    @Transactional
    public BankFileDelivery ack(String deliveryNo) {
        BankFileDelivery d = require(deliveryNo);
        if (!Enums.DeliveryStatus.SENT.name().equals(d.getStatus())) {
            throw new BizException("只有已投递的记录可以回执：" + deliveryNo);
        }
        d.setStatus(Enums.DeliveryStatus.ACKED.name());
        d.setAckedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        deliveries.updateById(d);
        return d;
    }

    /**
     * 投递失败。
     *
     * @param deliveryNo 投递编号
     * @param reason     失败原因
     * @return 失败后的记录
     */
    @Transactional
    public BankFileDelivery fail(String deliveryNo, String reason) {
        BankFileDelivery d = require(deliveryNo);
        if (!Enums.DeliveryStatus.SENT.name().equals(d.getStatus())) {
            throw new BizException("只有已投递的记录可以置失败：" + deliveryNo);
        }
        d.setStatus(Enums.DeliveryStatus.FAILED.name());
        d.setRemark(reason == null || reason.isBlank() ? "对端未返回回执" : reason);
        d.setUpdatedAt(LocalDateTime.now());
        deliveries.updateById(d);
        return d;
    }

    /**
     * 重投：失败记录重新发送，累加重投次数。
     *
     * @param deliveryNo 投递编号
     * @return 重投后的记录
     */
    @Transactional
    public BankFileDelivery retry(String deliveryNo) {
        BankFileDelivery d = require(deliveryNo);
        if (!Enums.DeliveryStatus.FAILED.name().equals(d.getStatus())) {
            throw new BizException("只有失败的记录可以重投：" + deliveryNo);
        }
        d.setStatus(Enums.DeliveryStatus.SENT.name());
        d.setRetryCount((d.getRetryCount() == null ? 0 : d.getRetryCount()) + 1);
        d.setSentAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        deliveries.updateById(d);
        log.info("清算文件重投 {} 第 {} 次", deliveryNo, d.getRetryCount());
        return d;
    }

    /** 投递清单。 */
    public List<BankFileDelivery> list(String status, String fileType, int limit) {
        return deliveries.search(status, fileType, limit);
    }

    /** 各状态计数。 */
    public Map<String, Long> summary() {
        Map<String, Long> m = new LinkedHashMap<>();
        for (Enums.DeliveryStatus s : Enums.DeliveryStatus.values()) {
            m.put(s.name(), deliveries.countByStatus(s.name()));
        }
        return m;
    }

    /** 按编号取，取不到抛业务异常。 */
    public BankFileDelivery require(String deliveryNo) {
        BankFileDelivery d = deliveries.findByNo(deliveryNo);
        if (d == null) {
            throw new BizException("投递记录不存在：" + deliveryNo);
        }
        return d;
    }
}