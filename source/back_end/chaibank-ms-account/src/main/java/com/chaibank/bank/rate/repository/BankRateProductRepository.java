package com.chaibank.rate.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.Enums;
import com.chaibank.rate.entity.BankRateProduct;
import com.chaibank.rate.mapper.BankRateProductMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 利率档位仓储。 */
@Repository
public class BankRateProductRepository extends ServiceImpl<BankRateProductMapper, BankRateProduct> {

    /** 按代码取档位。 */
    public BankRateProduct byCode(String productCode) {
        return getOne(Wrappers.<BankRateProduct>lambdaQuery()
                .eq(BankRateProduct::getProductCode, productCode));
    }

    /** 生效档位，先按账户类型与币种贴近度排，页面选档位用。 */
    public List<BankRateProduct> listActive() {
        return list(Wrappers.<BankRateProduct>lambdaQuery()
                .eq(BankRateProduct::getStatus, Enums.RateStatus.ACTIVE.name())
                .orderByAsc(BankRateProduct::getProductCode));
    }

    /** 全量档位，含已停用。 */
    public List<BankRateProduct> listAll() {
        return list(Wrappers.<BankRateProduct>lambdaQuery().orderByAsc(BankRateProduct::getProductCode));
    }
}