package com.chaibank;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** ChaiBank 银行侧服务：备付金账户、出款、对账单、发卡行授权。 */
@SpringBootApplication
@EnableScheduling
public class ChaibankApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChaibankApplication.class, args);
    }
}