package com.chaibank.acquiring.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.acquiring.entity.Iso8583Field;
import com.chaibank.acquiring.mapper.Iso8583FieldMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/** ISO 8583 域字典仓储。 */
@Repository
public class Iso8583FieldRepository extends ServiceImpl<Iso8583FieldMapper, Iso8583Field> {

    /** 全量字典，按域号升序。 */
    public List<Iso8583Field> listAll() {
        return list(Wrappers.<Iso8583Field>lambdaQuery().orderByAsc(Iso8583Field::getFieldNo));
    }

    /** 按场景过滤：ALL 恒出，其余按 scope 精确匹配；scope 为空返回全量。 */
    public List<Iso8583Field> listByScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return listAll();
        }
        return list(Wrappers.<Iso8583Field>lambdaQuery()
                .and(w -> w.eq(Iso8583Field::getUsageScope, "ALL").or().eq(Iso8583Field::getUsageScope, scope))
                .orderByAsc(Iso8583Field::getFieldNo));
    }
}