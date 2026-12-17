package com.chaibank.portal.pki;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chaibank.common.ApiResult;
import com.chaibank.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 机机接口证书链管理：信任锚、合作方证书。
 *
 * <p>挂在网银面，机机面不提供任何改证书/改信任锚的入口——否则对方拿自己的证书就能给自己加锚。
 */
@RestController
@RequestMapping("/api/portal/pki")
@RequiredArgsConstructor
public class PkiController {

    private final PkiService pki;

    /** CA 公开端点地址，前端"从 CA 拉取"时展示给运维核对。 */
    @Value("${chaibank.ca.base-url:http://localhost:8092/ssl}")
    private String caBaseUrl;

    /** 公司域。 */
    @Value("${chaibank.ca.company-uscc:default}")
    private String companyUscc;

    /** 是否强制证书接入。 */
    @Value("${chaibank.ca.require-cert:false}")
    private boolean requireCert;

    /** 是否在线复核吊销。 */
    @Value("${chaibank.ca.verify-online:false}")
    private boolean verifyOnline;

    /** 信任锚列表。 */
    @GetMapping("/anchors")
    public ApiResult<List<ApiTrustAnchor>> anchors() {
        return ApiResult.ok(pki.list(Wrappers.<ApiTrustAnchor>lambdaQuery()
                .orderByDesc(ApiTrustAnchor::getCreatedAt)));
    }

    /** 登记信任锚：粘贴 CA 的根或二级 CA 证书。 */
    @PostMapping("/anchors")
    public ApiResult<ApiTrustAnchor> addAnchor(@RequestBody AnchorDTO dto) {
        return ApiResult.ok(pki.saveAnchor(dto.anchorName(), dto.anchorType(), dto.certPem(), "MANUAL", null));
    }

    /** 从 CA 公开端点拉根证书与二级 CA。 */
    @PostMapping("/anchors/pull")
    public ApiResult<List<ApiTrustAnchor>> pull(@RequestParam(required = false) String uscc) {
        return ApiResult.ok(pki.pullFromCa(uscc));
    }

    /** 停用信任锚。 */
    @PostMapping("/anchors/{id}/disable")
    public ApiResult<Boolean> disableAnchor(@PathVariable Long id) {
        pki.disableAnchor(id);
        return ApiResult.ok(true);
    }

    /** 合作方证书台账。 */
    @GetMapping("/certs")
    public ApiResult<List<PartnerCert>> certs(@RequestParam(required = false) String partnerCode) {
        return ApiResult.ok(pki.listCerts(partnerCode));
    }

    /** 登记合作方证书：CA 签发后把 PEM 贴进来，序列号自此绑定这个合作方。 */
    @PostMapping("/certs")
    public ApiResult<PartnerCert> addCert(@RequestBody CertDTO dto) {
        return ApiResult.ok(pki.registerCert(dto.partnerCode(), dto.keyId(), dto.certPem()));
    }

    /** 停用合作方证书。 */
    @PostMapping("/certs/{id}/disable")
    public ApiResult<PartnerCert> disableCert(@PathVariable Long id, @RequestBody(required = false) DisableDTO dto) {
        String reason = dto == null || dto.reason() == null || dto.reason().isBlank() ? "手工停用" : dto.reason();
        return ApiResult.ok(pki.disableCert(id, reason));
    }

    /** 当前证书接入口径，前端顶部展示。 */
    @GetMapping("/trust")
    public ApiResult<Map<String, Object>> trust() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("caBaseUrl", caBaseUrl);
        info.put("companyUscc", companyUscc);
        info.put("requireCert", requireCert);
        info.put("verifyOnline", verifyOnline);
        info.put("anchorCount", pki.anchors().size());
        info.put("certCount", pki.listCerts(null).size());
        return ApiResult.ok(info);
    }

    /**
     * 登记信任锚参数。
     *
     * @param anchorName 名称
     * @param anchorType ROOT / SUB_CA
     * @param certPem    证书 PEM
     */
    public record AnchorDTO(String anchorName, String anchorType, String certPem) {
    }

    /**
     * 登记合作方证书参数。
     *
     * @param partnerCode 合作方编码
     * @param keyId       密钥标识
     * @param certPem     证书 PEM
     */
    public record CertDTO(String partnerCode, String keyId, String certPem) {
    }

    /** 停用参数。 */
    public record DisableDTO(String reason) {
    }
}
