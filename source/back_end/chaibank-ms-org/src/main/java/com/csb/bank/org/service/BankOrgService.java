package com.csb.bank.org.service;

import com.csb.bank.org.entity.BankOrg;
import com.csb.bank.org.repository.BankOrgRepository;
import com.csb.bank.org.vo.OrgVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * 法人域：境内 / 境外双发卡行的登记与 BIN 路由。
 *
 * <p>路由规则很土但够用：卡号前 6 位与法人登记的 BIN 段做前缀匹配，
 * 匹配不上落第一家在营法人，保证任何卡都有明确发卡行，不留空归属。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BankOrgService {

    private final BankOrgRepository orgs;

    /** 全部法人。 */
    public List<OrgVO> list() {
        return orgs.listAll().stream().map(this::toVO).toList();
    }

    /** 按机构号取，取不到抛异常。 */
    public BankOrg require(String orgNo) {
        return orgs.findByOrgNo(orgNo)
                .orElseThrow(() -> new com.csb.bank.common.BizException("机构不存在：" + orgNo));
    }

    /** 机构号取名称，未知返回机构号本身。 */
    public String nameOf(String orgNo) {
        return orgs.findByOrgNo(orgNo).map(BankOrg::getOrgName).orElse(orgNo);
    }

    /** 按卡 BIN 解析发卡行，匹配不到落默认在营法人。 */
    public BankOrg resolveByBin(String cardBin) {
        if (cardBin != null && !cardBin.isBlank()) {
            Optional<BankOrg> hit = orgs.listAll().stream()
                    .filter(o -> "ACTIVE".equals(o.getStatus()))
                    .filter(o -> o.getBinPrefix() != null && !o.getBinPrefix().isBlank()
                            && cardBin.startsWith(o.getBinPrefix()))
                    .findFirst();
            if (hit.isPresent()) {
                return hit.get();
            }
        }
        return orgs.firstActive()
                .orElseThrow(() -> new com.csb.bank.common.BizException("未登记任何银行法人，请先初始化 bank_org"));
    }

    /** 是否为境外法人。 */
    public boolean isOverseas(BankOrg org) {
        return "OVERSEAS".equals(org.getRegion());
    }

    private OrgVO toVO(BankOrg o) {
        return new OrgVO(o.getOrgNo(), o.getOrgName(), o.getRegion(), o.getCountry(), o.getBic(),
                o.getBaseCurrency(), o.getBinPrefix(), o.getStatus());
    }
}