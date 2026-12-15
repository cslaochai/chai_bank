package com.chaibank.acquiring.service;

import com.chaibank.acquiring.entity.ChargebackReason;
import com.chaibank.acquiring.entity.Iso8583Field;
import com.chaibank.acquiring.repository.ChargebackReasonRepository;
import com.chaibank.acquiring.repository.Iso8583FieldRepository;
import com.chaibank.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 卡组织字典域：8583 域定义与拒付原因码。
 *
 * <p>字典是配置不是硬编码，改表即改行为，跟卡组织下发的接口规范保持同步。
 */
@Service
@RequiredArgsConstructor
public class CardDictionaryService {

    private final Iso8583FieldRepository fields;
    private final ChargebackReasonRepository reasons;

    /** 8583 域字典，按域号升序，可按场景过滤。 */
    public List<Iso8583Field> isoFields(String scope) {
        return fields.listByScope(scope);
    }

    /** 域字典汇总：总域数、必填域数、按类型计数。 */
    public Map<String, Object> isoFieldSummary() {
        List<Iso8583Field> all = fields.listAll();
        Map<String, Long> byType = new LinkedHashMap<>();
        all.forEach(f -> byType.merge(f.getDataType(), 1L, Long::sum));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", all.size());
        data.put("required", all.stream().filter(f -> f.getRequiredFlag() != null && f.getRequiredFlag() == 1).count());
        data.put("byType", byType);
        data.put("maxFieldNo", all.stream().mapToInt(Iso8583Field::getFieldNo).max().orElse(0));
        return data;
    }

    /** 拒付原因码，可按品牌过滤。 */
    public List<ChargebackReason> chargebackReasons(String brand) {
        return reasons.listByBrand(brand);
    }

    /**
     * 取原因码口径，不存在直接报错。
     *
     * @param brand 卡品牌，可空表示跨品牌找
     * @param code  原因码
     * @return 字典项
     */
    public ChargebackReason requireReason(String brand, String code) {
        return reasons.find(brand, code)
                .orElseThrow(() -> new BizException("不支持的拒付原因码：" + code));
    }
}