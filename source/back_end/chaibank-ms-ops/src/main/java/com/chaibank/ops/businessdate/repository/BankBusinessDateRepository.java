package com.chaibank.ops.businessdate.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chaibank.ops.businessdate.entity.BankBusinessDate;
import com.chaibank.ops.businessdate.mapper.BankBusinessDateMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 营业日仓储。 */
@Repository
@RequiredArgsConstructor
public class BankBusinessDateRepository {

    private final BankBusinessDateMapper mapper;

    /** 当前营业中的那一天。 */
    public Optional<BankBusinessDate> findOpen() {
        return Optional.ofNullable(mapper.selectOne(new LambdaQueryWrapper<BankBusinessDate>()
                .eq(BankBusinessDate::getStatus, "OPEN")
                .orderByDesc(BankBusinessDate::getBizDate)
                .last("limit 1")));
    }

    /** 最近 N 个营业日，倒序。 */
    public List<BankBusinessDate> recent(int limit) {
        return mapper.selectList(new LambdaQueryWrapper<BankBusinessDate>()
                .orderByDesc(BankBusinessDate::getBizDate)
                .last("limit " + limit));
    }

    /** 按日期取。 */
    public Optional<BankBusinessDate> findByDate(java.time.LocalDate date) {
        return Optional.ofNullable(mapper.selectOne(new LambdaQueryWrapper<BankBusinessDate>()
                .eq(BankBusinessDate::getBizDate, date)));
    }

    /** 新增。 */
    public void save(BankBusinessDate day) {
        mapper.insert(day);
    }

    /** 更新。 */
    public void update(BankBusinessDate day) {
        mapper.updateById(day);
    }
}