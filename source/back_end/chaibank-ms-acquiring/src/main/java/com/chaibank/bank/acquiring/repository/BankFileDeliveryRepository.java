package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.BankFileDelivery;
import com.chaibank.acquiring.mapper.BankFileDeliveryMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 文件投递存取。 */
@Repository
public class BankFileDeliveryRepository extends ServiceImpl<BankFileDeliveryMapper, BankFileDelivery> {

    /** 按状态与文件类型取，新的在前。 */
    public List<BankFileDelivery> search(String status, String fileType, int limit) {
        return list(new LambdaQueryWrapper<BankFileDelivery>()
                .eq(status != null && !status.isBlank(), BankFileDelivery::getStatus, status)
                .eq(fileType != null && !fileType.isBlank(), BankFileDelivery::getFileType, fileType)
                .orderByDesc(BankFileDelivery::getCreatedAt)
                .last("limit " + Math.max(1, Math.min(limit, 200))));
    }

    /** 按投递编号取。 */
    public BankFileDelivery findByNo(String deliveryNo) {
        return getOne(new LambdaQueryWrapper<BankFileDelivery>()
                .eq(BankFileDelivery::getDeliveryNo, deliveryNo)
                .last("limit 1"), false);
    }

    /** 同一清算文件是否已登记过投递。 */
    public BankFileDelivery findByFileNo(String fileNo) {
        return getOne(new LambdaQueryWrapper<BankFileDelivery>()
                .eq(BankFileDelivery::getFileNo, fileNo)
                .orderByDesc(BankFileDelivery::getCreatedAt)
                .last("limit 1"), false);
    }

    /** 各状态计数。 */
    public long countByStatus(String status) {
        return count(new LambdaQueryWrapper<BankFileDelivery>()
                .eq(BankFileDelivery::getStatus, status));
    }
}