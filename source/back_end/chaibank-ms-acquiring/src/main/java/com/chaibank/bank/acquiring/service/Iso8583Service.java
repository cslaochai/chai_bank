package com.chaibank.acquiring.service;

import com.chaibank.acquiring.entity.Iso8583Field;
import com.chaibank.acquiring.iso.Iso8583DictCodec;
import com.chaibank.acquiring.repository.Iso8583FieldRepository;
import com.chaibank.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 8583 组包/解包服务：口径全部来自 {@code bank_iso8583_field}。
 *
 * <p>收单方（ChaiPay）与卡组织前置联调时，把域值丢进来就能拿到可发出去的报文，
 * 也能把对端发来的 hex 报文解回域值并校验 DE128 MAC。
 */
@Service
@RequiredArgsConstructor
public class Iso8583Service {

    private final Iso8583FieldRepository fields;

    /** DE128 MAC 密钥（ISO 9797-1 算法 3），演示明文，生产放 HSM。 */
    @Value("${chaibank.network.mac-key:0123456789ABCDEF0123456789ABCDEF}")
    private String macKey;

    /** 组包默认 MTI，调用方不传时用它。 */
    @Value("${chaibank.network.default-mti:0200}")
    private String defaultMti;

    /**
     * 组包。
     *
     * @param mti      报文类型，默认 0200
     * @param values   域号 → 值（字符串键，前端 JSON 友好）
     * @param withMac  是否打 DE128 MAC
     * @return 报文、位图、MAC 待签串
     */
    public Map<String, Object> pack(String mti, Map<String, String> values, boolean withMac) {
        List<Iso8583Field> dict = fields.listAll();
        Map<Integer, String> parsed = new LinkedHashMap<>();
        if (values != null) {
            values.forEach((k, v) -> {
                if (k == null || k.isBlank()) {
                    return;
                }
                try {
                    parsed.put(Integer.parseInt(k.trim()), v);
                } catch (NumberFormatException e) {
                    throw new BizException("域号必须是数字：" + k);
                }
            });
        }
        String type = (mti == null || mti.isBlank()) ? defaultMti : mti.trim();
        Iso8583DictCodec.Packed p = Iso8583DictCodec.pack(type, parsed, dict, withMac ? macKey : null);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mti", p.mti());
        data.put("bitmap", p.bitmap());
        data.put("message", p.message());
        data.put("hex", p.hex());
        data.put("bytes", p.bytes());
        data.put("mac", p.mac());
        data.put("macInput", p.macInput());
        data.put("fields", label(p.fields(), dict));
        return data;
    }

    /**
     * 解包。
     *
     * @param message 报文字节流 hex 串，也接受可读报文
     * @param verifyMac 是否校验 DE128 MAC
     * @param format    hex / text，空则自动判别
     * @return 域值、位图、MAC 结论
     */
    public Map<String, Object> parse(String message, boolean verifyMac, String format) {
        List<Iso8583Field> dict = fields.listAll();
        Iso8583DictCodec.Parsed r = Iso8583DictCodec.parse(message, dict, verifyMac ? macKey : null, format);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mti", r.mti());
        data.put("bitmap", r.bitmap());
        data.put("message", r.message());
        data.put("bytes", r.bytes());
        data.put("mac", r.mac());
        data.put("macValid", r.macValid());
        data.put("fields", label(r.fields(), dict));
        return data;
    }

    /** 域值补上域名称，前端表格直接展示，不用再本地维护一份域号字典。 */
    private Map<String, Object> label(Map<Integer, String> values, List<Iso8583Field> dict) {
        Map<Integer, String> names = new LinkedHashMap<>();
        dict.forEach(f -> names.put(f.getFieldNo(), f.getFieldName()));
        Map<String, Object> out = new LinkedHashMap<>();
        values.forEach((no, v) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("fieldNo", no);
            item.put("name", names.getOrDefault(no, "未定义域"));
            item.put("value", v);
            out.put(String.valueOf(no), item);
        });
        return out;
    }
}