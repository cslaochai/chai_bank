package com.chaibank.loan.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chaibank.loan.entity.BankLoan;
import com.chaibank.loan.mapper.BankLoanMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

/** 借据读写。 */
@Repository
public class BankLoanRepository {

    private final BankLoanMapper mapper;

    public BankLoanRepository(BankLoanMapper mapper) {
        this.mapper = mapper;
    }

    /** 列表（放款时间倒序）。 */
    public List<BankLoan> list() {
        return mapper.selectList(new LambdaQueryWrapper<BankLoan>()
                .orderByDesc(BankLoan::getCreatedAt));
    }

    /** 按借据号。 */
    public BankLoan findByNo(String loanNo) {
        return mapper.selectOne(new LambdaQueryWrapper<BankLoan>()
                .eq(BankLoan::getLoanNo, loanNo));
    }

    /** 某一授信下的在贷借据。 */
    public List<BankLoan> listByCredit(String creditNo) {
        return mapper.selectList(new LambdaQueryWrapper<BankLoan>()
                .eq(BankLoan::getCreditNo, creditNo)
                .ne(BankLoan::getStatus, "REPAID"));
    }

    /** 到期未结清的借据（含已逾期的）。 */
    public List<BankLoan> listDueBefore(LocalDate date) {
        return mapper.selectList(new LambdaQueryWrapper<BankLoan>()
                .ne(BankLoan::getStatus, "REPAID")
                .le(BankLoan::getDueDate, date));
    }

    /** 落库。 */
    public void save(BankLoan loan) {
        if (loan.getLoanId() == null) {
            mapper.insert(loan);
        } else {
            mapper.updateById(loan);
        }
    }

    /** 当日汇总：放款笔数/金额、在贷余额、逾期笔数。 */
    public List<BankLoan> listAll() {
        return mapper.selectList(null);
    }
}