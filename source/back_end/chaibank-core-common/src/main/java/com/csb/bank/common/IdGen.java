package com.csb.bank.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/** 业务单号：前缀 + 毫秒时间戳 + 3 位随机，与主键雪花号分开，便于日志检索与人工对账。 */
public final class IdGen {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private IdGen() {
    }

    public static String next(String prefix) {
        return prefix + TS.format(LocalDateTime.now()) + ThreadLocalRandom.current().nextInt(100, 999);
    }
}