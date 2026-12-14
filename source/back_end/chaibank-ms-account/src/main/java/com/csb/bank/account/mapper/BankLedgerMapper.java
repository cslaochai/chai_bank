package com.csb.bank.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.csb.bank.account.entity.BankLedgerEntry;
import com.csb.bank.account.entity.BankTxn;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 记账分录 Mapper：分录增查走 BaseMapper，试算平衡与待记账流水在这里手写 SQL。 */
@Mapper
public interface BankLedgerMapper extends BaseMapper<BankLedgerEntry> {

    /** 还没记过分录的流水，按主键顺序补记。 */
    @Select("SELECT t.* FROM bank_txn t WHERE NOT EXISTS ("
            + "SELECT 1 FROM bank_ledger_entry e WHERE e.txn_no = t.txn_no) "
            + "ORDER BY t.id LIMIT #{limit}")
    List<BankTxn> pendingTxns(@Param("limit") int limit);

    /** 科目发生额与余额：借方合计、贷方合计、净额（借 - 贷）。 */
    @Select("SELECT e.ledger_code AS code, e.ledger_name AS name, a.type AS type, "
            + "SUM(CASE WHEN e.direction = 'D' THEN e.amount_minor ELSE 0 END) AS debit, "
            + "SUM(CASE WHEN e.direction = 'C' THEN e.amount_minor ELSE 0 END) AS credit, "
            + "SUM(CASE WHEN e.direction = 'D' THEN e.amount_minor ELSE -e.amount_minor END) AS net "
            + "FROM bank_ledger_entry e LEFT JOIN bank_ledger_account a ON a.code = e.ledger_code "
            + "GROUP BY e.ledger_code, e.ledger_name, a.type ORDER BY e.ledger_code")
    List<Map<String, Object>> trialBalance();

    /** 全表借贷合计，用于校验平衡。 */
    @Select("SELECT SUM(CASE WHEN direction = 'D' THEN amount_minor ELSE 0 END) AS debitTotal, "
            + "SUM(CASE WHEN direction = 'C' THEN amount_minor ELSE 0 END) AS creditTotal "
            + "FROM bank_ledger_entry")
    Map<String, Object> totals();
}