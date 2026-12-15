package com.chaibank.customer.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chaibank.customer.entity.BankCustomer;
import com.chaibank.customer.mapper.BankCustomerMapper;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.List;

/** 客户主档读写。 */
@Repository
public class BankCustomerRepository {

    private final BankCustomerMapper mapper;

    public BankCustomerRepository(BankCustomerMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 列表：名称或客户号模糊、类型与状态精确。
     *
     * @param keyword 名称 / 客户号 / 证件号
     * @param type    客户类型
     * @param status  状态
     * @return 客户
     */
    public List<BankCustomer> list(String keyword, String type, String status) {
        LambdaQueryWrapper<BankCustomer> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            w.and(q -> q.like(BankCustomer::getCustomerName, keyword)
                    .or().like(BankCustomer::getCustomerNo, keyword)
                    .or().like(BankCustomer::getCertNo, keyword));
        }
        if (StringUtils.hasText(type)) {
            w.eq(BankCustomer::getCustomerType, type);
        }
        if (StringUtils.hasText(status)) {
            w.eq(BankCustomer::getStatus, status);
        }
        w.orderByDesc(BankCustomer::getCreatedAt);
        return mapper.selectList(w);
    }

    /** 按客户号。 */
    public BankCustomer findByNo(String customerNo) {
        return mapper.selectOne(new LambdaQueryWrapper<BankCustomer>()
                .eq(BankCustomer::getCustomerNo, customerNo));
    }

    /** 按证件号查重。 */
    public BankCustomer findByCert(String certType, String certNo) {
        return mapper.selectOne(new LambdaQueryWrapper<BankCustomer>()
                .eq(BankCustomer::getCertType, certType)
                .eq(BankCustomer::getCertNo, certNo));
    }

    /** 按名称精确取，供业务侧回填客户号。 */
    public BankCustomer findByName(String customerName) {
        return mapper.selectOne(new LambdaQueryWrapper<BankCustomer>()
                .eq(BankCustomer::getCustomerName, customerName)
                .last("limit 1"));
    }

    /** 落库。 */
    public void save(BankCustomer c) {
        if (c.getCustomerId() == null) {
            mapper.insert(c);
        } else {
            mapper.updateById(c);
        }
    }
}