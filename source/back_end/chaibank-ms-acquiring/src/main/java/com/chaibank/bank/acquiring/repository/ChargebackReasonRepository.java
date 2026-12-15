package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.ChargebackReason;
import com.chaibank.acquiring.mapper.ChargebackReasonMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 拒付原因码仓储。 */
@Repository
public class ChargebackReasonRepository extends ServiceImpl<ChargebackReasonMapper, ChargebackReason> {

    /** 按品牌列，品牌为空返回全部。 */
    public List<ChargebackReason> listByBrand(String brand) {
        return list(Wrappers.<ChargebackReason>lambdaQuery()
                .eq(brand != null && !brand.isBlank(), ChargebackReason::getBrand, brand)
                .orderByAsc(ChargebackReason::getBrand)
                .orderByAsc(ChargebackReason::getCode));
    }

    /**
     * 按品牌 + 原因码取，品牌为空时跨品牌取第一条。
     *
     * @param brand 卡品牌，可空
     * @param code  原因码
     * @return 字典项
     */
    public Optional<ChargebackReason> find(String brand, String code) {
        return Optional.ofNullable(getOne(Wrappers.<ChargebackReason>lambdaQuery()
                .eq(brand != null && !brand.isBlank(), ChargebackReason::getBrand, brand)
                .eq(ChargebackReason::getCode, code)
                .orderByAsc(ChargebackReason::getBrand)
                .last("limit 1")));
    }
}