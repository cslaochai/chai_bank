package com.chaibank.ops.businessdate.service;

import com.chaibank.common.BizException;
import com.chaibank.ops.businessdate.entity.BankBusinessDate;
import com.chaibank.ops.businessdate.repository.BankBusinessDateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 营业日服务：银行先算账后交账，一天只能有一次日切。
 *
 * <p>日切做三件事：把当天置 CUT 并记时间与操作人、开一个新营业日、清空当天拒付受理的快照之外的状态不再回改。
 * 账务表本身不删不动，历史流水靠营业日字段归集，日切后只写新营业日。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BusinessDateService {

    private final BankBusinessDateRepository days;

    /** 当前营业日，没有则按自然日开一天。 */
    @Transactional
    public BankBusinessDate current() {
        return days.findOpen().orElseGet(() -> {
            BankBusinessDate day = new BankBusinessDate();
            day.setBizDate(LocalDate.now());
            day.setStatus("OPEN");
            day.setOpenedAt(LocalDateTime.now());
            day.setCreatedAt(LocalDateTime.now());
            day.setUpdatedAt(LocalDateTime.now());
            days.save(day);
            log.info("营业日自动开日 {}", day.getBizDate());
            return day;
        });
    }

    /** 当前营业日字符串快照，供别的域打标签。 */
    public String currentDate() {
        return current().getBizDate().toString();
    }

    /** 最近营业日。 */
    public List<BankBusinessDate> recent(int limit) {
        return days.recent(limit);
    }

    /**
     * 日切：封存当天、开次日。
     *
     * @param operator 操作人
     * @return 新营业日
     */
    @Transactional
    public BankBusinessDate cut(String operator) {
        BankBusinessDate today = current();
        if ("CUT".equals(today.getStatus())) {
            throw new BizException("营业日 " + today.getBizDate() + " 已日切");
        }
        today.setStatus("CUT");
        today.setCutAt(LocalDateTime.now());
        today.setCutBy(operator == null || operator.isBlank() ? "admin" : operator);
        today.setUpdatedAt(LocalDateTime.now());
        days.update(today);

        BankBusinessDate next = new BankBusinessDate();
        next.setBizDate(today.getBizDate().plusDays(1));
        next.setStatus("OPEN");
        next.setPrevDate(today.getBizDate());
        next.setOpenedAt(LocalDateTime.now());
        next.setCreatedAt(LocalDateTime.now());
        next.setUpdatedAt(LocalDateTime.now());
        days.save(next);
        log.info("日切 {} -> {} 操作人 {}", today.getBizDate(), next.getBizDate(), today.getCutBy());
        return next;
    }
}