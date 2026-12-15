package com.chaibank.transfer.remit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chaibank.transfer.remit.entity.BankTransferApproval;
import org.apache.ibatis.annotations.Mapper;

/** 复核留痕 Mapper。 */
@Mapper
public interface BankTransferApprovalMapper extends BaseMapper<BankTransferApproval> {
}