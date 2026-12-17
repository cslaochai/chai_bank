package com.chaibank.portal.pki;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chaibank.common.BizException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.cert.CertPathBuilder;
import java.security.cert.CertStore;
import java.security.cert.CollectionCertStoreParameters;
import java.security.cert.PKIXBuilderParameters;
import java.security.cert.X509CertSelector;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 机机接口证书链：信任锚 + 链校验 + 证书台账。
 *
 * <p>做法对齐真实的双向证书接入：
 * <ol>
 *   <li>先把 CA 的根（或二级 CA）登记成信任锚，只认这几个锚往下签出来的链</li>
 *   <li>请求带叶子证书（可选带中间证书），服务端用 PKIX 逐级验到锚上，并校验证书时效</li>
 *   <li>序列号必须在 {@code partner_cert} 台账里挂在当前合作方名下且未停用——CA 只证明"是我签的"，
 *       不证明"是这家合作方的"，这层绑定必须自己管</li>
 *   <li>可选再调 CA 的在线校验接口复核吊销状态（{@code /ca/public/verify}），不通过同样拒</li>
 * </ol>
 *
 * <p>签名验证用的公钥取自证书本身，不再读 {@code partner_key.public_key}；
 * {@code partner_key} 保留给尚未上证书的接入方，两种模式可并存。
 */
@Slf4j
@Service
public class PkiService extends ServiceImpl<TrustAnchorMapper, ApiTrustAnchor> {

    private final PartnerCertMapper certs;

    private final ObjectMapper objectMapper;

    /** CA 公开端点基础地址，如 http://localhost:8092/ssl。 */
    @Value("${chaibank.ca.base-url:http://localhost:8092/ssl}")
    private String caBaseUrl;

    /** CA 公司域 USCC，default 表示默认主域。 */
    @Value("${chaibank.ca.company-uscc:default}")
    private String companyUscc;

    /** 是否调 CA 在线校验复核吊销状态。 */
    @Value("${chaibank.ca.verify-online:false}")
    private boolean verifyOnline;

    /** 是否要求所有合作方都带证书；关闭时未带证书的请求仍走 partner_key 验签。 */
    @Value("${chaibank.ca.require-cert:false}")
    private boolean requireCert;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    /** 锚缓存，写操作时清掉。 */
    private volatile List<X509Certificate> anchorCache;

    public PkiService(PartnerCertMapper certs, ObjectMapper objectMapper) {
        this.certs = certs;
        this.objectMapper = objectMapper;
    }

    /** 是否强制证书接入。 */
    public boolean requireCert() {
        return requireCert;
    }

    /** 当前生效的信任锚证书。 */
    public List<X509Certificate> anchors() {
        List<X509Certificate> cached = anchorCache;
        if (cached != null) {
            return cached;
        }
        List<X509Certificate> list = new ArrayList<>();
        for (ApiTrustAnchor a : list(Wrappers.<ApiTrustAnchor>lambdaQuery().eq(ApiTrustAnchor::getStatus, "ACTIVE"))) {
            try {
                list.add(parseCertificate(a.getCertPem()));
            } catch (RuntimeException e) {
                log.warn("信任锚解析失败 {}：{}", a.getAnchorName(), e.getMessage());
            }
        }
        anchorCache = list;
        return list;
    }

    /** 落一个锚，重复序列号视为更新。 */
    public ApiTrustAnchor saveAnchor(String name, String type, String pem, String source, String url) {
        X509Certificate cert = parseCertificate(pem);
        String serial = serialHex(cert);
        ApiTrustAnchor anchor = getOne(Wrappers.<ApiTrustAnchor>lambdaQuery()
                .eq(ApiTrustAnchor::getSerialHex, serial));
        if (anchor == null) {
            anchor = new ApiTrustAnchor();
            anchor.setSerialHex(serial);
            anchor.setCreatedAt(LocalDateTime.now());
        }
        anchor.setAnchorName(name == null || name.isBlank() ? cert.getSubjectX500Principal().getName() : name);
        anchor.setAnchorType(type == null || type.isBlank() ? "ROOT" : type);
        anchor.setSubjectCn(cnOf(cert.getSubjectX500Principal().getName()));
        anchor.setIssuerCn(cnOf(cert.getIssuerX500Principal().getName()));
        anchor.setFingerprint(fingerprint(cert));
        anchor.setCertPem(normalizePem(pem));
        anchor.setValidFrom(toLocal(cert.getNotBefore()));
        anchor.setValidTo(toLocal(cert.getNotAfter()));
        anchor.setSource(source == null ? "MANUAL" : source);
        anchor.setSourceUrl(url);
        anchor.setStatus("ACTIVE");
        saveOrUpdate(anchor);
        anchorCache = null;
        return anchor;
    }

    /** 停用锚：历史的链不再被承认。 */
    public void disableAnchor(Long id) {
        ApiTrustAnchor anchor = getById(id);
        if (anchor == null) {
            throw new BizException("信任锚不存在");
        }
        anchor.setStatus("DISABLED");
        updateById(anchor);
        anchorCache = null;
    }

    /**
     * 从 CA 公开端点拉根证书与二级 CA，登记成信任锚。
     *
     * <p>地址按 `{base-url}/ca/public/{uscc}/root`、`/subca` 取，公司域留空走 default。
     *
     * @param uscc 公司域统一社会信用代码，可空，空则用配置值
     */
    public List<ApiTrustAnchor> pullFromCa(String uscc) {
        String domain = uscc == null || uscc.isBlank() ? companyUscc : uscc.trim();
        List<ApiTrustAnchor> result = new ArrayList<>();
        String rootUrl = caUrl("root", domain);
        String subUrl = caUrl("subca", domain);
        result.add(saveAnchor("CA 根证书", "ROOT", httpGet(rootUrl), "CA_PULL", rootUrl));
        try {
            result.add(saveAnchor("CA 二级 CA", "SUB_CA", httpGet(subUrl), "CA_PULL", subUrl));
        } catch (RuntimeException e) {
            // 单根 CA 没有二级 CA，拉不到不算错
            log.info("未取到二级 CA：{}", e.getMessage());
        }
        return result;
    }

    /** 登记合作方证书，重复序列号视为重新启用。 */
    public PartnerCert registerCert(String partnerCode, String keyId, String pem) {
        if (partnerCode == null || partnerCode.isBlank()) {
            throw new BizException("合作方编码不能为空");
        }
        X509Certificate cert = parseCertificate(pem);
        String serial = serialHex(cert);
        PartnerCert row = certs.selectOne(Wrappers.<PartnerCert>lambdaQuery().eq(PartnerCert::getSerialHex, serial));
        if (row == null) {
            row = new PartnerCert();
            row.setSerialHex(serial);
            row.setCreatedAt(LocalDateTime.now());
        }
        row.setPartnerCode(partnerCode);
        row.setKeyId(keyId == null || keyId.isBlank() ? "K1" : keyId);
        row.setSubjectCn(cnOf(cert.getSubjectX500Principal().getName()));
        row.setIssuerCn(cnOf(cert.getIssuerX500Principal().getName()));
        row.setCertPem(normalizePem(pem));
        row.setValidFrom(toLocal(cert.getNotBefore()));
        row.setValidTo(toLocal(cert.getNotAfter()));
        row.setStatus("ACTIVE");
        row.setRevokedAt(null);
        row.setRevokeReason(null);
        if (row.getId() == null) {
            certs.insert(row);
        } else {
            certs.updateById(row);
        }
        return row;
    }

    /** 停用合作方证书。 */
    public PartnerCert disableCert(Long id, String reason) {
        PartnerCert row = certs.selectById(id);
        if (row == null) {
            throw new BizException("证书不存在");
        }
        row.setStatus("DISABLED");
        row.setRevokedAt(LocalDateTime.now());
        row.setRevokeReason(reason);
        certs.updateById(row);
        return row;
    }

    /** 证书台账。 */
    public List<PartnerCert> listCerts(String partnerCode) {
        return certs.selectList(Wrappers.<PartnerCert>lambdaQuery()
                .eq(partnerCode != null && !partnerCode.isBlank(), PartnerCert::getPartnerCode, partnerCode)
                .orderByDesc(PartnerCert::getCreatedAt));
    }

    /**
     * 校验一条证书链并确认它属于指定合作方。
     *
     * @param partnerCode 请求头里的合作方编码
     * @param keyId       请求头里的密钥标识，可空
     * @param leafPem     叶子证书（PEM 或 DER 的 Base64）
     * @param chainPem    中间证书，多个用逗号分隔，可空
     * @return 校验通过的叶子证书信息
     */
    public VerifiedCert verifyChain(String partnerCode, String keyId, String leafPem, String chainPem) {
        if (anchors().isEmpty()) {
            throw new BizException("未登记 CA 信任锚，证书接入不可用");
        }
        X509Certificate leaf = parseCertificate(leafPem);

        List<X509Certificate> pool = new ArrayList<>(anchors());
        if (chainPem != null && !chainPem.isBlank()) {
            for (String one : chainPem.split(",")) {
                if (!one.isBlank()) {
                    pool.add(parseCertificate(one));
                }
            }
        }

        // 先用 PKIX 把链搭到锚上：搭不出来就是「不是这几个 CA 签的」或中间证书缺失
        try {
            Set<java.security.cert.TrustAnchor> trustAnchors = new LinkedHashSet<>();
            for (X509Certificate anchor : anchors()) {
                trustAnchors.add(new java.security.cert.TrustAnchor(anchor, null));
            }
            X509CertSelector target = new X509CertSelector();
            target.setCertificate(leaf);
            PKIXBuilderParameters params = new PKIXBuilderParameters(trustAnchors, target);
            params.setRevocationEnabled(false);
            // 证书库也交给 BC：国密 SM2 证书 JDK 的 CollectionCertStore 处理不了
            params.addCertStore(CertStore.getInstance("Collection",
                    new CollectionCertStoreParameters((Collection) pool), PkiCrypto.BC));
            CertPathBuilder.getInstance("PKIX", PkiCrypto.BC).build(params);
        } catch (Exception e) {
            log.info("证书链校验未通过 partner={} serial={}：{}", partnerCode, serialHex(leaf), e.toString());
            throw new BizException("证书链校验失败：不是受信 CA 签发或中间证书缺失");
        }

        Date now = new Date();
        if (now.before(leaf.getNotBefore()) || now.after(leaf.getNotAfter())) {
            throw new BizException("证书不在有效期内：" + cnOf(leaf.getSubjectX500Principal().getName()));
        }

        String serial = serialHex(leaf);
        PartnerCert row = certs.selectOne(Wrappers.<PartnerCert>lambdaQuery()
                .eq(PartnerCert::getSerialHex, serial));
        if (row == null) {
            throw new BizException("证书未登记：" + serial);
        }
        if (!"ACTIVE".equals(row.getStatus())) {
            throw new BizException("证书已停用：" + serial);
        }
        if (!row.getPartnerCode().equals(partnerCode)) {
            throw new BizException("证书不属于该合作方：" + serial);
        }
        if (keyId != null && !keyId.isBlank() && row.getKeyId() != null && !row.getKeyId().equals(keyId)) {
            throw new BizException("证书与密钥标识不匹配：" + serial + " / " + keyId);
        }

        onlineVerify(leaf);

        return new VerifiedCert(serial, cnOf(leaf.getSubjectX500Principal().getName()), leaf.getPublicKey());
    }

    /** 调 CA 在线校验复核吊销：只有明确 valid 才放行。 */
    private void onlineVerify(X509Certificate leaf) {
        if (!verifyOnline) {
            return;
        }
        String url = caUrl("verify");
        String body;
        try {
            body = objectMapper.writeValueAsString(java.util.Map.of(
                    "companyUscc", companyUscc,
                    "certPem", pemOf(leaf),
                    "purpose", "SIGN"));
        } catch (Exception e) {
            throw new BizException("CA 在线校验报文构造失败");
        }
        JsonNode data;
        try {
            JsonNode root = objectMapper.readTree(httpPost(url, body));
            data = root.path("data");
        } catch (Exception e) {
            throw new BizException("CA 在线校验不可达：" + e.getMessage());
        }
        if (!data.path("valid").asBoolean(false)) {
            throw new BizException("CA 在线校验未通过：" + data.path("message").asText(""));
        }
    }

    /** 二进制证书转 PEM。 */
    public static String pemOf(X509Certificate cert) {
        try {
            String b64 = Base64.getEncoder().encodeToString(cert.getEncoded());
            StringBuilder sb = new StringBuilder("-----BEGIN CERTIFICATE-----\n");
            for (int i = 0; i < b64.length(); i += 64) {
                sb.append(b64, i, Math.min(i + 64, b64.length())).append('\n');
            }
            return sb.append("-----END CERTIFICATE-----").toString();
        } catch (Exception e) {
            throw new BizException("证书编码失败");
        }
    }

    /** 解析 PEM / DER-Base64 / 带 \n 转义的 PEM，国密证书由 BC 兜底。 */
    public X509Certificate parseCertificate(String text) {
        return PkiCrypto.parse(text);
    }

    /** 统一成 64 列 PEM，便于入库与展示。 */
    public static String normalizePem(String text) {
        return pemOf(PkiCrypto.parse(text));
    }

    /** 序列号，16 进制大写。 */
    public static String serialHex(X509Certificate cert) {
        return cert.getSerialNumber().toString(16).toUpperCase();
    }

    /** SHA-256 指纹前 32 位。 */
    public static String fingerprint(X509Certificate cert) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.substring(0, 32);
        } catch (Exception e) {
            throw new BizException("证书指纹计算失败");
        }
    }

    /** 从 DN 中取 CN。 */
    public static String cnOf(String dn) {
        if (dn == null) {
            return "";
        }
        for (String part : dn.split(",")) {
            String p = part.trim();
            if (p.regionMatches(true, 0, "CN=", 0, 3)) {
                return p.substring(3);
            }
        }
        return dn;
    }

    private static LocalDateTime toLocal(Date date) {
        return date == null ? null : LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
    }

    /** CA 公开端点地址，default 域走不带公司段的老路由。 */
    private String caUrl(String tail) {
        return caUrl(tail, companyUscc);
    }

    /** 指定公司域的 CA 公开端点地址。 */
    private String caUrl(String tail, String uscc) {
        String base = caBaseUrl.endsWith("/") ? caBaseUrl.substring(0, caBaseUrl.length() - 1) : caBaseUrl;
        if (uscc == null || uscc.isBlank() || "default".equals(uscc)) {
            return base + "/ca/public/" + tail;
        }
        return base + "/ca/public/" + uscc + "/" + tail;
    }

    /**
     * 取 CA 返回的证书。
     *
     * <p>CA 各版本返回体不统一：有的直接回 PEM，有的包一层 {@code {"data":"..."}}，
     * 这里统一把 PEM 抠出来再交给解析器。
     */
    private String httpGet(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 != 2) {
                throw new BizException("CA 返回 " + resp.statusCode() + " " + brief(resp.body()));
            }
            return extractPem(resp.body());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("拉取失败：" + e.getMessage());
        }
    }

    /** 从任意返回体里抠出第一段证书 PEM。 */
    private static String extractPem(String body) {
        if (body == null || body.isBlank()) {
            throw new BizException("CA 返回空内容");
        }
        int begin = body.indexOf("-----BEGIN CERTIFICATE-----");
        int end = body.indexOf("-----END CERTIFICATE-----");
        if (begin >= 0 && end > begin) {
            return body.substring(begin, end + "-----END CERTIFICATE-----".length());
        }
        throw new BizException("CA 返回体里没有证书：" + brief(body));
    }

    /** 截断返回体用于报错。 */
    private static String brief(String text) {
        if (text == null) {
            return "";
        }
        String one = text.replaceAll("\\s+", " ").trim();
        return one.length() > 120 ? one.substring(0, 120) + "..." : one;
    }

    private String httpPost(String url, String body) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json;charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 != 2) {
                throw new BizException("CA 返回 " + resp.statusCode());
            }
            return resp.body();
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("CA 调用失败：" + e.getMessage());
        }
    }

    /**
     * 校验通过的证书。
     *
     * @param serial     序列号
     * @param subjectCn  主体 CN
     * @param publicKey  证书公钥，用来验报文签名
     */
    public record VerifiedCert(String serial, String subjectCn, PublicKey publicKey) {
    }
}
