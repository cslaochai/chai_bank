package com.chaibank.operator.service;

import com.chaibank.account.entity.BankAccount;
import com.chaibank.account.repository.BankAccountRepository;
import com.chaibank.common.BizException;
import com.chaibank.common.Enums;
import com.chaibank.common.IdGen;
import com.chaibank.operator.dto.OperatorDTO;
import com.chaibank.operator.entity.BankOperator;
import com.chaibank.operator.entity.BankOperatorAccount;
import com.chaibank.operator.repository.BankOperatorAccountRepository;
import com.chaibank.operator.repository.BankOperatorRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 操作员与权限：制单、复核、管理员三档，权限断言都收在这里。
 *
 * <p>转账与批量代发在录入、复核两个动作上调用本服务的断言，
 * 所以「谁在录、谁能批、能不能付这个户」只有一个口径，不在各 service 里各写一遍。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OperatorService {

    private final BankOperatorRepository operators;
    private final BankOperatorAccountRepository bindings;
    private final BankAccountRepository accounts;

    @Value("${chaibank.operator.default-single-limit-minor:500000000}")
    private long defaultSingleLimitMinor;

    @Value("${chaibank.operator.default-daily-limit-minor:2000000000}")
    private long defaultDailyLimitMinor;

    @Value("${chaibank.operator.default-org:CHB-CN}")
    private String defaultOrg;

    @Value("${chaibank.operator.enforce-account:true}")
    private boolean enforceAccount;

    /** 列表。 */
    public List<BankOperator> list(String role, String status, String orgNo) {
        return operators.list(role, status, orgNo);
    }

    /** 按登录名取，找不到给空。 */
    public BankOperator find(String loginName) {
        if (loginName == null || loginName.isBlank()) {
            return null;
        }
        return operators.findByLoginName(loginName).orElse(null);
    }

    /** 按编号取，找不到就报错。 */
    public BankOperator require(String opNo) {
        return operators.findByNo(opNo).orElseThrow(() -> new BizException("操作员不存在：" + opNo));
    }

    /** 新增操作员，登录名唯一。 */
    @Transactional
    public BankOperator create(OperatorDTO dto) {
        if (operators.findByLoginName(dto.loginName()).isPresent()) {
            throw new BizException("登录名已存在：" + dto.loginName());
        }
        Enums.OperatorRole role = Enums.OperatorRole.of(dto.role());
        BankOperator op = new BankOperator();
        op.setOpNo(IdGen.next("OP"));
        op.setLoginName(dto.loginName());
        op.setOpName(dto.opName());
        op.setRole(role.name());
        op.setOrgNo(dto.orgNo() == null || dto.orgNo().isBlank() ? defaultOrg : dto.orgNo());
        op.setDept(dto.dept());
        op.setPhone(dto.phone());
        op.setSingleLimitMinor(dto.singleLimitMinor() == null ? defaultSingleLimitMinor : dto.singleLimitMinor());
        op.setDailyLimitMinor(dto.dailyLimitMinor() == null ? defaultDailyLimitMinor : dto.dailyLimitMinor());
        op.setStatus(dto.status() == null || dto.status().isBlank()
                ? Enums.OperatorStatus.ACTIVE.name() : Enums.OperatorStatus.of(dto.status()).name());
        op.setRemark(dto.remark());
        op.setCreatedAt(LocalDateTime.now());
        op.setUpdatedAt(LocalDateTime.now());
        operators.save(op);
        if (dto.accountNos() != null && !dto.accountNos().isEmpty()) {
            bind(op.getOpNo(), dto.accountNos(), true);
        }
        log.info("新增操作员 {} {} 角色 {}", op.getOpNo(), op.getLoginName(), op.getRole());
        return op;
    }

    /** 改角色、限额、状态。 */
    @Transactional
    public BankOperator update(String opNo, OperatorDTO dto) {
        BankOperator op = require(opNo);
        if (dto.role() != null && !dto.role().isBlank()) {
            op.setRole(Enums.OperatorRole.of(dto.role()).name());
        }
        if (dto.opName() != null && !dto.opName().isBlank()) {
            op.setOpName(dto.opName());
        }
        if (dto.singleLimitMinor() != null && dto.singleLimitMinor() > 0) {
            op.setSingleLimitMinor(dto.singleLimitMinor());
        }
        if (dto.dailyLimitMinor() != null && dto.dailyLimitMinor() > 0) {
            op.setDailyLimitMinor(dto.dailyLimitMinor());
        }
        if (dto.status() != null && !dto.status().isBlank()) {
            op.setStatus(Enums.OperatorStatus.of(dto.status()).name());
        }
        if (dto.dept() != null) {
            op.setDept(dto.dept());
        }
        if (dto.phone() != null) {
            op.setPhone(dto.phone());
        }
        if (dto.remark() != null) {
            op.setRemark(dto.remark());
        }
        op.setUpdatedAt(LocalDateTime.now());
        operators.updateById(op);
        return op;
    }

    /** 启停、锁定。 */
    @Transactional
    public BankOperator setStatus(String opNo, String status) {
        BankOperator op = require(opNo);
        op.setStatus(Enums.OperatorStatus.of(status).name());
        op.setUpdatedAt(LocalDateTime.now());
        operators.updateById(op);
        return op;
    }

    /** 授权账户：先按操作员整体替换，避免残留旧授权。 */
    @Transactional
    public List<BankOperatorAccount> bind(String opNo, List<String> accountNos, boolean canPay) {
        require(opNo);
        bindings.remove(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .<BankOperatorAccount>lambdaQuery().eq(BankOperatorAccount::getOpNo, opNo));
        List<BankOperatorAccount> saved = new ArrayList<>();
        for (String accountNo : accountNos) {
            if (accountNo == null || accountNo.isBlank()) {
                continue;
            }
            BankAccount account = accounts.findByAccountNo(accountNo.trim()).orElse(null);
            if (account == null) {
                throw new BizException("授权账户不存在：" + accountNo);
            }
            BankOperatorAccount row = new BankOperatorAccount();
            row.setOpNo(opNo);
            row.setAccountNo(account.getAccountNo());
            row.setCanPay(canPay ? 1 : 0);
            row.setCreatedAt(LocalDateTime.now());
            bindings.save(row);
            saved.add(row);
        }
        return saved;
    }

    /** 某操作员的授权账户。 */
    public List<BankOperatorAccount> accountsOf(String opNo) {
        require(opNo);
        return bindings.listByOp(opNo);
    }

    /**
     * 删除操作员及其授权。仅给演示环境清理测试账号用，生产应改停用。
     *
     * @param opNo 操作员编号
     */
    @Transactional
    public void remove(String opNo) {
        BankOperator op = require(opNo);
        bindings.remove(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .<BankOperatorAccount>lambdaQuery().eq(BankOperatorAccount::getOpNo, opNo));
        operators.removeById(op.getId());
        log.info("删除操作员 {} {}", opNo, op.getLoginName());
    }

    /** 概览：按角色、按状态计数。 */
    public Map<String, Object> summary() {
        List<BankOperator> all = operators.list(null, null, null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", all.size());
        result.put("roleCount", all.stream().collect(java.util.stream.Collectors.groupingBy(
                BankOperator::getRole, java.util.stream.Collectors.counting())));
        result.put("statusCount", all.stream().collect(java.util.stream.Collectors.groupingBy(
                BankOperator::getStatus, java.util.stream.Collectors.counting())));
        result.put("checkerCount", all.stream()
                .filter(o -> Enums.OperatorRole.CHECKER.name().equals(o.getRole())
                        || Enums.OperatorRole.ADMIN.name().equals(o.getRole()))
                .filter(o -> Enums.OperatorStatus.ACTIVE.name().equals(o.getStatus()))
                .count());
        return result;
    }

    // ---------- 权限断言，转账与代发共用 ----------

    /**
     * 制单断言：人要在册、状态正常、角色能录、账户有付款权。
     *
     * @param loginName 登录名
     * @param payerAccountNo 付款账号，空则只校验角色
     * @return 操作员
     */
    public BankOperator assertMaker(String loginName, String payerAccountNo) {
        BankOperator op = requireLogin(loginName);
        if (!Enums.OperatorRole.of(op.getRole()).canSubmit()) {
            throw new BizException("操作员 " + loginName + " 是"
                    + Enums.OperatorRole.of(op.getRole()).label() + "，不能录入单据");
        }
        if (enforceAccount && payerAccountNo != null && !payerAccountNo.isBlank()
                && !bindings.canPay(op.getOpNo(), payerAccountNo)) {
            throw new BizException("操作员 " + loginName + " 未获授权从账户 " + payerAccountNo + " 付款");
        }
        return op;
    }

    /**
     * 复核断言：角色必须是复核员或管理员，且不能与录入人同一个。
     *
     * @param loginName 复核人
     * @param maker     录入人
     * @return 操作员
     */
    public BankOperator assertChecker(String loginName, String maker) {
        if (loginName == null || loginName.isBlank()) {
            throw new BizException("请提供复核人");
        }
        if (loginName.equals(maker)) {
            throw new BizException("复核人不能与录入人相同，请换人复核");
        }
        BankOperator op = requireLogin(loginName);
        if (!Enums.OperatorRole.of(op.getRole()).canApprove()) {
            throw new BizException("操作员 " + loginName + " 是"
                    + Enums.OperatorRole.of(op.getRole()).label() + "，没有复核权限");
        }
        return op;
    }

    /**
     * 操作员限额：单笔看本人单笔限额，单日看本人当日已录合计。
     *
     * @param op            操作员
     * @param amountMinor   本笔金额
     * @param todaySumMinor 当日已录合计
     */
    public void assertWithinLimit(BankOperator op, long amountMinor, long todaySumMinor) {
        if (op.getSingleLimitMinor() != null && amountMinor > op.getSingleLimitMinor()) {
            throw new BizException("超过操作员单笔限额 " + op.getSingleLimitMinor() / 100.0 + " 元");
        }
        if (op.getDailyLimitMinor() != null && todaySumMinor + amountMinor > op.getDailyLimitMinor()) {
            throw new BizException("超过操作员单日限额 " + op.getDailyLimitMinor() / 100.0 + " 元，今日已录 "
                    + todaySumMinor / 100.0 + " 元");
        }
    }

    /**
     * 重置口令。
     *
     * @param opNo     操作员编号
     * @param rawValue 明文口令，落库前 SHA-256
     */
    @Transactional
    public void setPassword(String opNo, String rawValue) {
        if (rawValue == null || rawValue.length() < 6) {
            throw new BizException("口令至少 6 位");
        }
        BankOperator op = require(opNo);
        op.setPasswordHash(Sha.hash(rawValue));
        op.setUpdatedAt(LocalDateTime.now());
        operators.updateById(op);
        log.info("操作员 {} 口令已重置", opNo);
    }

    /**
     * 登录校验：在册且正常、口令散列一致才放行。
     *
     * @param loginName 登录名
     * @param rawValue  明文口令
     * @return 操作员
     */
    public BankOperator authenticate(String loginName, String rawValue) {
        BankOperator op = operators.findByLoginName(loginName).orElse(null);
        if (op == null || op.getPasswordHash() == null) {
            throw new BizException("登录名或口令不正确");
        }
        if (!Enums.OperatorStatus.ACTIVE.name().equals(op.getStatus())) {
            throw new BizException("账号已停用，请联系管理员");
        }
        if (!Sha.hash(rawValue == null ? "" : rawValue).equals(op.getPasswordHash())) {
            throw new BizException("登录名或口令不正确");
        }
        return op;
    }

    /** 取操作员，不存在或状态异常直接报错。 */
    private BankOperator requireLogin(String loginName) {
        if (loginName == null || loginName.isBlank()) {
            throw new BizException("请提供操作员");
        }
        BankOperator op = operators.findByLoginName(loginName).orElse(null);
        if (op == null) {
            throw new BizException("操作员不存在：" + loginName);
        }
        if (!Enums.OperatorStatus.ACTIVE.name().equals(op.getStatus())) {
            throw new BizException("操作员 " + loginName + " 状态为 "
                    + Enums.OperatorStatus.of(op.getStatus()).label() + "，不能办理业务");
        }
        return op;
    }
}