package com.chaibank.org.seed;

import com.chaibank.org.entity.BankOrg;
import com.chaibank.org.repository.BankOrgRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 法人铺底：两个法人共用一套系统。
 *
 * <p>CHB-CN 走境内人民币、BIN 424242；CHB-SG 走境外离岸、BIN 535353。
 * 已有数据不覆盖，只补缺。
 */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class OrgSeedData implements CommandLineRunner {

    private final BankOrgRepository orgs;

    @Override
    public void run(String... args) {
        seed("CHB-CN", "ChaiBank 境内分行", "DOMESTIC", "CN", "CHBCCNBJ", "CNY",
                "424242", "6217000000000001");
        seed("CHB-SG", "ChaiBank 境外分行（离岸）", "OVERSEAS", "SG", "CHBCSGSG", "USD",
                "535353", "6217000000000005");
        log.info("bank_org 现有法人 {} 家", orgs.count());
    }

    private void seed(String orgNo, String name, String region, String country, String bic,
                      String currency, String bin, String settleAccount) {
        if (orgs.findByOrgNo(orgNo).isPresent()) {
            return;
        }
        BankOrg org = new BankOrg();
        org.setOrgNo(orgNo);
        org.setOrgName(name);
        org.setRegion(region);
        org.setCountry(country);
        org.setBic(bic);
        org.setBaseCurrency(currency);
        org.setBinPrefix(bin);
        org.setSettleAccountNo(settleAccount);
        org.setStatus("ACTIVE");
        org.setCreatedAt(LocalDateTime.now());
        orgs.save(org);
        log.info("bank_org 新增法人 {} {} BIN {}", orgNo, name, bin);
    }
}