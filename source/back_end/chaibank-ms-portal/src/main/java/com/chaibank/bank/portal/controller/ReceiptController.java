package com.chaibank.portal.controller;

import com.chaibank.portal.service.ReceiptService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** 业务回单打印。 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class ReceiptController {

    private final ReceiptService receiptService;

    /** 单笔流水回单，返回可直接打印的 HTML 页。 */
    @GetMapping(value = "/txns/{txnNo}/receipt", produces = MediaType.TEXT_HTML_VALUE)
    public byte[] receipt(@PathVariable String txnNo) {
        return receiptService.render(txnNo).getBytes(StandardCharsets.UTF_8);
    }
}