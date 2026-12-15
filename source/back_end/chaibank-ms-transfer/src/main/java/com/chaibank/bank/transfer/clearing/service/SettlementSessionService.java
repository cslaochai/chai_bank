package com.chaibank.transfer.clearing.service;

import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.entity.BankSettlementSession;
import com.chaibank.transfer.clearing.repository.BankClearingMessageRepository;
import com.chaibank.transfer.clearing.repository.BankSettlementSessionRepository;
import com.chaibank.ops.businessdate.service.BusinessDateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 清算场次：把一天切成三段批量时点，报文归属到场次，关场时结算笔数与金额。
 *
 * <p>日间实时 00:00–16:30 逐笔清算；日终批量 16:30–20:00 收当日尾单；次日清算 20:00–24:00
 * 归入次日。关场只做统计与状态推进，不改动报文本身状态，避免和清算账务逻辑耦合。
 *
 * <p>截止时间默认取 {@link Enums.SessionWindow}，可用
 * {@code chaibank.session.cut.daytime/end_of_day/next_day} 覆盖，不改代码。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettlementSessionService {

    private final BankSettlementSessionRepository sessions;
    private final BankClearingMessageRepository messages;
    private final BusinessDateService dates;

    /** 日间场次截止时间，默认 16:30。 */
    @Value("${chaibank.session.cut.daytime:16:30}")
    private String daytimeCut;

    /** 日终场次截止时间，默认 20:00。 */
    @Value("${chaibank.session.cut.end_of_day:20:00}")
    private String eodCut;

    /** 今日场次列表，缺的补出来；未关场的笔数与金额按报文实时算。 */
    @Transactional
    public List<BankSettlementSession> today() {
        LocalDate day = bizDate();
        ensure(day);
        List<BankSettlementSession> list = sessions.listByDate(day);
        for (BankSettlementSession s : list) {
            if (!"CLOSED".equals(s.getStatus())) {
                refresh(s);
            }
        }
        return list;
    }

    /** 用报文实时刷新未关场场次的统计值（只在内存里改，展示用）。 */
    private void refresh(BankSettlementSession s) {
        List<BankClearingMessage> list = messages.listBySession(s.getSessionNo());
        s.setMsgCount((int) transferCount(list));
        s.setAmountMinor(transferAmount(list));
    }

    /** 只有客户汇款进场次统计，回执与退汇不算钱。 */
    private long transferCount(List<BankClearingMessage> list) {
        String code = Enums.MessageType.PACS_008.code();
        return list.stream().filter(m -> code.equals(m.getMsgType())).count();
    }

    /** 客户汇款金额合计。 */
    private long transferAmount(List<BankClearingMessage> list) {
        String code = Enums.MessageType.PACS_008.code();
        return list.stream()
                .filter(m -> code.equals(m.getMsgType()))
                .mapToLong(m -> m.getAmountMinor() == null ? 0L : m.getAmountMinor())
                .sum();
    }

    /** 当前收单场次：按时间落到对应窗口，窗口已关则顺延到下一场。 */
    public BankSettlementSession current() {
        LocalDate day = bizDate();
        ensure(day);
        List<BankSettlementSession> list = sessions.listByDate(day);
        Enums.SessionWindow wanted = windowOf(LocalTime.now());
        BankSettlementSession pick = list.stream()
                .filter(s -> wanted.name().equals(s.getWindowCode()))
                .findFirst()
                .orElse(list.get(0));
        if ("CLOSED".equals(pick.getStatus())) {
            pick = list.stream()
                    .filter(s -> "OPEN".equals(s.getStatus()))
                    .findFirst()
                    .orElse(pick);
        }
        return pick;
    }

    /** 当前场次号，用于报文打标。 */
    public String currentSessionNo() {
        try {
            return current().getSessionNo();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 关场：统计该场次报文笔数与金额并置 CLOSED。
     *
     * @param sessionNo 场次号
     * @param operator  操作人
     * @return 关场后的场次
     */
    @Transactional
    public BankSettlementSession close(String sessionNo, String operator) {
        BankSettlementSession s = sessions.findByNo(sessionNo)
                .orElseThrow(() -> new BizException("清算场次不存在：" + sessionNo));
        if ("CLOSED".equals(s.getStatus())) {
            throw new BizException("场次已关场：" + sessionNo);
        }
        List<BankClearingMessage> list = messages.listBySession(sessionNo);
        long count = transferCount(list);
        long amount = transferAmount(list);
        s.setMsgCount((int) count);
        s.setAmountMinor(amount);
        s.setStatus("CLOSED");
        s.setClosedAt(LocalDateTime.now());
        s.setClosedBy(operator == null || operator.isBlank() ? "admin" : operator);
        s.setUpdatedAt(LocalDateTime.now());
        sessions.updateById(s);
        log.info("清算场次关场 {} 笔数 {} 金额 {}", sessionNo, count, amount);
        return s;
    }

    /** 营业日，取不到退自然日。 */
    private LocalDate bizDate() {
        try {
            return LocalDate.parse(dates.currentDate());
        } catch (RuntimeException e) {
            return LocalDate.now();
        }
    }

    /** 当天三场缺哪补哪。 */
    private void ensure(LocalDate day) {
        String suffix = day.toString().replace("-", "");
        for (Enums.SessionWindow w : Enums.SessionWindow.values()) {
            createIfAbsent(day, w, "SS" + suffix + w.suffix());
        }
    }

    /** 单场补建。 */
    private void createIfAbsent(LocalDate day, Enums.SessionWindow window, String sessionNo) {
        if (sessions.findByDateAndWindow(day, window.name()).isPresent()) {
            return;
        }
        BankSettlementSession s = new BankSettlementSession();
        s.setSessionNo(sessionNo);
        s.setBizDate(day);
        s.setWindowCode(window.name());
        s.setCutTime(cutTimeOf(window));
        s.setStatus("OPEN");
        s.setMsgCount(0);
        s.setAmountMinor(0L);
        s.setOpenedAt(LocalDateTime.now());
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        sessions.save(s);
    }

    /** 场次截止时间：配置优先，缺省取枚举内置值。 */
    private String cutTimeOf(Enums.SessionWindow window) {
        return switch (window) {
            case DAYTIME -> daytimeCut;
            case END_OF_DAY -> eodCut;
            case NEXT_DAY -> window.defaultCutTime();
        };
    }

    /** 按时间落窗口：早于日间截止算日间，早于日终截止算日终，其余归次日。 */
    private Enums.SessionWindow windowOf(LocalTime now) {
        if (now.isBefore(LocalTime.parse(cutTimeOf(Enums.SessionWindow.DAYTIME)))) {
            return Enums.SessionWindow.DAYTIME;
        }
        if (now.isBefore(LocalTime.parse(cutTimeOf(Enums.SessionWindow.END_OF_DAY)))) {
            return Enums.SessionWindow.END_OF_DAY;
        }
        return Enums.SessionWindow.NEXT_DAY;
    }
}