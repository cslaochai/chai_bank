package com.chaibank.transfer.clearing.service;

import com.chaibank.common.BizException;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.entity.BankSettlementSession;
import com.chaibank.transfer.clearing.repository.BankClearingMessageRepository;
import com.chaibank.transfer.clearing.repository.BankSettlementSessionRepository;
import com.chaibank.ops.businessdate.service.BusinessDateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettlementSessionService {

    /** 日间实时场次。 */
    public static final String DAYTIME = "DAYTIME";
    /** 日终批量场次。 */
    public static final String END_OF_DAY = "END_OF_DAY";
    /** 次日清算场次。 */
    public static final String NEXT_DAY = "NEXT_DAY";

    private static final LocalTime DAYTIME_CUT = LocalTime.of(16, 30);
    private static final LocalTime EOD_CUT = LocalTime.of(20, 0);

    private final BankSettlementSessionRepository sessions;
    private final BankClearingMessageRepository messages;
    private final BusinessDateService dates;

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
        long count = list.stream().filter(m -> "pacs.008".equals(m.getMsgType())).count();
        long amount = list.stream()
                .filter(m -> "pacs.008".equals(m.getMsgType()))
                .mapToLong(m -> m.getAmountMinor() == null ? 0L : m.getAmountMinor())
                .sum();
        s.setMsgCount((int) count);
        s.setAmountMinor(amount);
    }

    /** 当前收单场次：按时间落到对应窗口，窗口已关则顺延到下一场。 */
    public BankSettlementSession current() {
        LocalDate day = bizDate();
        ensure(day);
        List<BankSettlementSession> list = sessions.listByDate(day);
        LocalTime now = LocalTime.now();
        String wanted = now.isBefore(DAYTIME_CUT) ? DAYTIME : now.isBefore(EOD_CUT) ? END_OF_DAY : NEXT_DAY;
        BankSettlementSession pick = list.stream()
                .filter(s -> wanted.equals(s.getWindowCode()))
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
        long amount = list.stream()
                .filter(m -> "pacs.008".equals(m.getMsgType()))
                .mapToLong(m -> m.getAmountMinor() == null ? 0L : m.getAmountMinor())
                .sum();
        long count = list.stream().filter(m -> "pacs.008".equals(m.getMsgType())).count();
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
        createIfAbsent(day, DAYTIME, "16:30", "SS" + suffix + "D");
        createIfAbsent(day, END_OF_DAY, "20:00", "SS" + suffix + "E");
        createIfAbsent(day, NEXT_DAY, "23:59", "SS" + suffix + "N");
    }

    /** 单场补建。 */
    private void createIfAbsent(LocalDate day, String window, String cutTime, String sessionNo) {
        if (sessions.findByDateAndWindow(day, window).isPresent()) {
            return;
        }
        BankSettlementSession s = new BankSettlementSession();
        s.setSessionNo(sessionNo);
        s.setBizDate(day);
        s.setWindowCode(window);
        s.setCutTime(cutTime);
        s.setStatus("OPEN");
        s.setMsgCount(0);
        s.setAmountMinor(0L);
        s.setOpenedAt(LocalDateTime.now());
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        sessions.save(s);
    }
}