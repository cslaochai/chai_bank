package com.chaibank.portal.pki;

import com.chaibank.common.BizException;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

import java.io.ByteArrayInputStream;
import java.security.Security;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Base64;

/**
 * 证书解析入口：先 JDK，再 BouncyCastle。
 *
 * <p>行内 CA 签的是国密 SM2 证书（曲线 OID 1.2.156.10197.1.301），JDK 自带 provider 认不出这条曲线，
 * 直接 {@code CertificateFactory} 会抛 {@code Unknown named curve}。所以证书解析统一走这里：
 * 先让 JDK 试（P-256/RSA 走原路，快），失败再交给 BC。
 *
 * <p>BC 注册成全局 provider 后，{@code SM3withSM2}、{@code SM3withRSA} 这类国密签名算法
 * 也能直接 {@code Signature.getInstance} 取到。
 */
public final class PkiCrypto {

    /** BC provider 名，注册一次全局可用。 */
    public static final String BC = "BC";

    /** 国密签名算法 OID：SM3withSM2。 */
    private static final String SM3_WITH_SM2 = "1.2.156.10197.1.501";

    /** 国密推荐曲线 OID：sm2p256v1。 */
    private static final String SM2_CURVE = "1.2.156.10197.1.301";

    static {
        ensureProvider();
    }

    private PkiCrypto() {
    }

    /** 注册 BC，重复调用无副作用。 */
    public static void ensureProvider() {
        if (Security.getProvider(BC) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    /**
     * 把 PEM / DER-Base64 文本解成 X.509 证书。
     *
     * @param text 证书文本，接受整段 PEM、单行 PEM、纯 Base64
     * @return 证书
     */
    public static X509Certificate parse(String text) {
        if (text == null || text.isBlank()) {
            throw new BizException("证书内容为空");
        }
        String pem = text.trim().replace("\\n", "\n");
        byte[] der;
        try {
            if (pem.contains("BEGIN CERTIFICATE")) {
                String body = pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
                der = Base64.getDecoder().decode(body);
            } else {
                der = Base64.getMimeDecoder().decode(pem);
            }
        } catch (IllegalArgumentException e) {
            throw new BizException("证书不是有效的 Base64：" + e.getMessage());
        }
        return parseDer(der);
    }

    /**
     * 解 DER 字节。
     *
     * @param der 证书 DER
     * @return 证书
     */
    public static X509Certificate parseDer(byte[] der) {
        ensureProvider();
        String last = null;
        for (String provider : new String[] {null, BC}) {
            try {
                CertificateFactory factory = provider == null
                        ? CertificateFactory.getInstance("X.509")
                        : CertificateFactory.getInstance("X.509", provider);
                return (X509Certificate) factory.generateCertificate(new ByteArrayInputStream(der));
            } catch (Exception e) {
                last = e.getMessage();
            }
        }
        throw new BizException("证书格式不正确：" + last);
    }

    /**
     * 判断是否国密 SM2 证书。
     *
     * <p>两种特征任一命中即为国密：签名算法 {@code SM3withSM2}（1.2.156.10197.1.501），
     * 或公钥曲线的 OID 是 {@code sm2p256v1}（1.2.156.10197.1.301）。
     *
     * @param cert 证书
     * @return 是 SM2 返回 true
     */
    public static boolean isSm2(X509Certificate cert) {
        if (SM3_WITH_SM2.equals(cert.getSigAlgOID())) {
            return true;
        }
        try {
            SubjectPublicKeyInfo spki = SubjectPublicKeyInfo.getInstance(cert.getPublicKey().getEncoded());
            ASN1Encodable params = spki.getAlgorithm().getParameters();
            if (params instanceof ASN1ObjectIdentifier oid) {
                return SM2_CURVE.equals(oid.getId());
            }
        } catch (RuntimeException ignore) {
            // 参数不是 OID（比如显式曲线参数），按非国密处理
        }
        return false;
    }
}
