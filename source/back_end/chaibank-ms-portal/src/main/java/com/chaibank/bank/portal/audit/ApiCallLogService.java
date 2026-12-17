package com.chaibank.portal.audit;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

/** 接口调用审计服务。 */
@Service
public class ApiCallLogService extends ServiceImpl<ApiCallLogMapper, ApiCallLog> {
}
