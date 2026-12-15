package com.chaibank.transfer.clearing.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.transfer.clearing.dto.ClearingMessageDTO;
import com.chaibank.transfer.clearing.entity.BankClearingMessage;
import com.chaibank.transfer.clearing.entity.BankClearingQueue;
import com.chaibank.transfer.clearing.entity.BankParticipant;
import com.chaibank.transfer.clearing.service.ClearingMessageService;
import com.chaibank.transfer.clearing.vo.ClearingSendVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 跨境清算报文接口：成员机构、pacs.008 发起、pacs.002 回执、camt.056 退汇。 */
@RestController
@RequestMapping("/api/bank/clearing")
@RequiredArgsConstructor
public class ClearingController {

    private final ClearingMessageService clearing;

    /** 清算成员机构。 */
    @GetMapping("/participants")
    public ApiResult<List<BankParticipant>> participants() {
        return ApiResult.ok(clearing.participants());
    }

    /** 调整成员的日间透支额度。 */
    @PostMapping("/participants/{participantNo}/overdraft")
    public ApiResult<BankParticipant> overdraft(@PathVariable String participantNo,
                                                @RequestParam long limitMinor) {
        return ApiResult.ok(clearing.updateOverdraft(participantNo, limitMinor));
    }

    /** 最近报文。 */
    @GetMapping("/messages")
    public ApiResult<List<BankClearingMessage>> messages(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(clearing.latest(limit));
    }

    /** 报文详情。 */
    @GetMapping("/messages/{msgId}")
    public ApiResult<BankClearingMessage> detail(@PathVariable String msgId) {
        return ApiResult.ok(clearing.require(msgId));
    }

    /** 该报文派生的回执与退汇。 */
    @GetMapping("/messages/{msgId}/related")
    public ApiResult<List<BankClearingMessage>> related(@PathVariable String msgId) {
        return ApiResult.ok(clearing.related(msgId));
    }

    /** 发起一笔客户汇款。 */
    @PostMapping("/messages")
    public ApiResult<ClearingSendVO> submit(@RequestBody ClearingMessageDTO dto) {
        return ApiResult.ok(clearing.submit(dto));
    }

    /** 对已清算报文发起退汇。 */
    @PostMapping("/messages/{msgId}/return")
    public ApiResult<BankClearingMessage> requestReturn(@PathVariable String msgId,
                                                        @RequestParam(required = false) String reasonCode) {
        return ApiResult.ok(clearing.requestReturn(msgId, reasonCode));
    }

    /** 排队中的报文与历史。 */
    @GetMapping("/queue")
    public ApiResult<List<BankClearingQueue>> queue(@RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(clearing.queueList(limit));
    }

    /** 手动触发一次排队释放，调度每 5 秒也会自动跑。 */
    @PostMapping("/queue/release")
    public ApiResult<Integer> releaseQueue() {
        return ApiResult.ok(clearing.releaseQueued());
    }
}
