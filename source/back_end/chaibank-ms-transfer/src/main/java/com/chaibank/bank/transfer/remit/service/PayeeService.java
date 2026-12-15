package com.chaibank.transfer.remit.service;

import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.transfer.remit.dto.PayeeDTO;
import com.chaibank.transfer.remit.entity.BankPayee;
import com.chaibank.transfer.remit.repository.BankPayeeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 收款人簿：转账时选人，不再手工敲账号。
 *
 * <p>同法人下账号 + 行号唯一；停用不动历史指令，只是不能再选。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayeeService {

    private final BankPayeeRepository payees;
    private final TransferPolicy policy;

    /** 列收款人，可按法人与关键字过滤。 */
    public List<BankPayee> list(String orgNo, String keyword) {
        return payees.listByOrg(orgNo, keyword);
    }

    /** 按编号取。 */
    public BankPayee require(String payeeNo) {
        return payees.findByNo(payeeNo).orElseThrow(() -> new BizException("收款人不存在：" + payeeNo));
    }

    /** 新增收款人。 */
    @Transactional
    public BankPayee create(PayeeDTO dto) {
        String orgNo = policy.orgOf(dto.orgNo());
        payees.assertNoDuplicate(orgNo, dto.payeeAccountNo(), dto.payeeBankCode());
        BankPayee payee = new BankPayee();
        payee.setPayeeNo(IdGen.next("PY"));
        payee.setOrgNo(orgNo);
        payee.setPayeeName(dto.payeeName());
        payee.setPayeeAccountNo(dto.payeeAccountNo());
        payee.setPayeeBank(dto.payeeBank());
        payee.setPayeeBankCode(dto.payeeBankCode());
        payee.setPayeeType(dto.payeeType() == null || dto.payeeType().isBlank()
                ? Enums.PayeeType.CORPORATE.name() : dto.payeeType().toUpperCase());
        payee.setCurrency(dto.currency() == null || dto.currency().isBlank() ? "CNY" : dto.currency());
        payee.setStatus(Enums.PayeeStatus.ACTIVE.name());
        payee.setUseCount(0);
        payee.setRemark(dto.remark());
        payee.setCreatedBy(dto.operator());
        payee.setCreatedAt(LocalDateTime.now());
        payee.setUpdatedAt(LocalDateTime.now());
        payees.save(payee);
        log.info("新增收款人 {} {} {}", payee.getPayeeNo(), payee.getPayeeName(), payee.getPayeeAccountNo());
        return payee;
    }

    /** 启停收款人。 */
    @Transactional
    public BankPayee setStatus(String payeeNo, String status) {
        BankPayee payee = require(payeeNo);
        if (!Enums.PayeeStatus.ACTIVE.name().equals(status) && !Enums.PayeeStatus.DISABLED.name().equals(status)) {
            throw new BizException("不支持的收款人状态：" + status);
        }
        payee.setStatus(status);
        payee.setUpdatedAt(LocalDateTime.now());
        payees.updateById(payee);
        return payee;
    }

    /** 用一次就累加一次，看哪些收款人常用。 */
    @Transactional
    public void touch(String payeeNo) {
        if (payeeNo == null || payeeNo.isBlank()) {
            return;
        }
        payees.findByNo(payeeNo).ifPresent(p -> {
            p.setUseCount((p.getUseCount() == null ? 0 : p.getUseCount()) + 1);
            p.setUpdatedAt(LocalDateTime.now());
            payees.updateById(p);
        });
    }
}