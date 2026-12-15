package com.chaibank.ops.compliance.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.ops.compliance.entity.BankRegulatoryReport;
import com.chaibank.ops.compliance.mapper.BankRegulatoryReportMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

/** 监管报送存取。 */
@Repository
public class BankRegulatoryReportRepository extends ServiceImpl<BankRegulatoryReportMapper, BankRegulatoryReport> {

    /** 条件查询，新的在前。 */
    public List<BankRegulatoryReport> search(String type, String status, LocalDate bizDate, int limit) {
        return list(new LambdaQueryWrapper<BankRegulatoryReport>()
                .eq(type != null && !type.isBlank(), BankRegulatoryReport::getReportType, type)
                .eq(status != null && !status.isBlank(), BankRegulatoryReport::getStatus, status)
                .eq(bizDate != null, BankRegulatoryReport::getBizDate, bizDate)
                .orderByDesc(BankRegulatoryReport::getCreatedAt)
                .last("limit " + Math.max(1, Math.min(limit, 500))));
    }

    /** 按编号取。 */
    public BankRegulatoryReport findByNo(String reportNo) {
        return getOne(new LambdaQueryWrapper<BankRegulatoryReport>()
                .eq(BankRegulatoryReport::getReportNo, reportNo)
                .last("limit 1"), false);
    }

    /** 同来源同类型是否已报过（幂等）。 */
    public boolean exists(String type, String refNo) {
        return count(new LambdaQueryWrapper<BankRegulatoryReport>()
                .eq(BankRegulatoryReport::getReportType, type)
                .eq(BankRegulatoryReport::getRefNo, refNo)) > 0;
    }

    /** 各状态计数。 */
    public long countByStatus(String status) {
        return count(new LambdaQueryWrapper<BankRegulatoryReport>()
                .eq(BankRegulatoryReport::getStatus, status));
    }

    /** 各类型计数。 */
    public long countByType(String type) {
        return count(new LambdaQueryWrapper<BankRegulatoryReport>()
                .eq(BankRegulatoryReport::getReportType, type));
    }
}