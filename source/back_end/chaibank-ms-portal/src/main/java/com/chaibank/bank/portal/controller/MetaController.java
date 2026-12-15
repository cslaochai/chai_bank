package com.chaibank.bank.portal.controller;

import com.chaibank.common.ApiResult;
import com.chaibank.common.Enums;
import com.chaibank.common.MoneyText;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 元数据接口：把后端枚举一次性吐给前端当数据字典。
 *
 * <p>以前每个页面各写一份「状态码 → 中文」的常量表，改一处要改五个 vue 文件；
 * 现在枚举是唯一口径，前端只按 {@code code} 取 {@code label} 渲染，下拉选项也从这里来。
 */
@RestController
@RequestMapping("/api/bank/meta")
public class MetaController {

    /**
     * 全量数据字典。
     *
     * @return 枚举名 → [{code,label}]，附带每个枚举的说明
     */
    @GetMapping("/dicts")
    public ApiResult<Map<String, Object>> dicts() {
        Map<String, Object> data = new LinkedHashMap<>();
        for (Class<?> type : Enums.class.getDeclaredClasses()) {
            if (!type.isEnum()) {
                continue;
            }
            List<Map<String, String>> items = new ArrayList<>();
            for (Object constant : type.getEnumConstants()) {
                Map<String, String> item = new LinkedHashMap<>();
                item.put("code", code(constant));
                item.put("label", label(constant));
                items.add(item);
            }
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("desc", desc(type));
            group.put("items", items);
            data.put(type.getSimpleName(), group);
        }
        return ApiResult.ok(data);
    }

    /** 金额大写试算，回单与凭证共用同一份算法。 */
    @GetMapping("/money-text")
    public ApiResult<Map<String, Object>> moneyText(@RequestParam long minor) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("minor", minor);
        data.put("yuan", MoneyText.yuan(minor));
        data.put("upper", MoneyText.of(minor));
        return ApiResult.ok(data);
    }

    /** 枚举取值：有 code() 用 code()，否则用枚举名。 */
    private String code(Object constant) {
        try {
            Method m = constant.getClass().getMethod("code");
            return String.valueOf(m.invoke(constant));
        } catch (ReflectiveOperationException e) {
            return ((Enum<?>) constant).name();
        }
    }

    /** 枚举中文名：有 label() 用 label()，没有就用枚举名。 */
    private String label(Object constant) {
        try {
            Method m = constant.getClass().getMethod("label");
            return String.valueOf(m.invoke(constant));
        } catch (ReflectiveOperationException e) {
            return ((Enum<?>) constant).name();
        }
    }

    /** 枚举标识，前端按这个名字缓存分组。 */
    private String desc(Class<?> type) {
        return type.getSimpleName();
    }
}