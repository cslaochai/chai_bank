package com.csb.bank.transfer.clearing.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.csb.bank.transfer.clearing.entity.BankParticipant;
import com.csb.bank.transfer.clearing.mapper.BankParticipantMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** 成员机构仓储。 */
@Repository
public class BankParticipantRepository extends ServiceImpl<BankParticipantMapper, BankParticipant> {

    /** 按成员机构号查。 */
    public Optional<BankParticipant> findByNo(String participantNo) {
        return Optional.ofNullable(getOne(Wrappers.<BankParticipant>lambdaQuery()
                .eq(BankParticipant::getParticipantNo, participantNo)));
    }

    /** 全部成员，按机构号排序。 */
    public List<BankParticipant> listAll() {
        return list(Wrappers.<BankParticipant>lambdaQuery()
                .orderByAsc(BankParticipant::getParticipantNo));
    }
}
