package com.chaibank.bank.portal.notify;

import com.chaibank.common.notify.PartnerEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 把业务模块发出的事件转成一次对外推送。
 *
 * <p>放在门户层的原因：只有这里同时具备银行签名私钥和合作方地址，
 * 业务模块（拒付、出款、清算）不需要知道对方部署在哪。
 */
@Component
public class PartnerNotifyListener {

    private final PartnerNotifyService notify;

    public PartnerNotifyListener(PartnerNotifyService notify) {
        this.notify = notify;
    }

    @EventListener
    public void onPartnerEvent(PartnerEvent event) {
        notify.send(event);
    }
}
