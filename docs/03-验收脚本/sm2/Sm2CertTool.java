import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.Security;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.Date;

/**
 * 国密 SM2 证书工具：给证书链冒烟脚本造链、签名。
 *
 * <p>JDK 的 keytool 不认 SM2 曲线，这里用 BouncyCastle 直接造：
 * 根 CA（自签）、客户端叶子证书（根签）、打包成 PKCS12 供签名用。
 * 只依赖 bcprov / bcpkix，不碰任何数据库和业务代码。
 *
 * <pre>
 * java -cp bcprov:bcpkix Sm2CertTool.java gen  &lt;目录&gt; &lt;口令&gt;
 * java -cp bcprov:bcpkix Sm2CertTool.java sign &lt;目录/leaf.p12&gt; &lt;口令&gt; &lt;待签串文件&gt;
 * java -cp bcprov:bcpkix Sm2CertTool.java pem  &lt;目录/leaf.p12&gt; &lt;口令&gt;
 * </pre>
 */
public class Sm2CertTool {

    static {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    public static void main(String[] args) throws Exception {
        String cmd = args[0];
        switch (cmd) {
            case "gen" -> gen(Path.of(args[1]), args[2]);
            case "sign" -> System.out.print(sign(Path.of(args[1]), args[2], Files.readString(Path.of(args[3]))));
            case "pem" -> System.out.print(pem(Path.of(args[1]), args[2]));
            case "pub" -> System.out.print(pub(Path.of(args[1]), args[2]));
            default -> throw new IllegalArgumentException("未知命令：" + cmd);
        }
    }

    /** 造根 CA 与客户端叶子证书，叶子打包成 PKCS12。 */
    private static void gen(Path dir, String password) throws Exception {
        Files.createDirectories(dir);
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC", "BC");
        kpg.initialize(new ECGenParameterSpec("sm2p256v1"));

        // 根 CA：自签、basicConstraints=CA:true
        KeyPair caKey = kpg.generateKeyPair();
        X500Name caName = new X500Name("CN=ChaiPay SM2 Root CA,O=ChaiPay,C=CN");
        X509Certificate caCert = issue(caName, caKey.getPublic(), caName, caKey.getPrivate(),
                new BigInteger(64, new java.security.SecureRandom()).abs(), true);
        Files.writeString(dir.resolve("ca.pem"), toPem(caCert.getEncoded()));

        // 叶子：根签，只允许数字签名
        KeyPair leafKey = kpg.generateKeyPair();
        X500Name leafName = new X500Name("CN=CHAIPAY-SM2,OU=ChaiPay,O=ChaiPay,C=CN");
        X509Certificate leafCert = issue(caName, caKey.getPrivate(), leafName, leafKey.getPublic(),
                new BigInteger(64, new java.security.SecureRandom()).abs(), false);

        KeyStore store = KeyStore.getInstance("PKCS12", "BC");
        store.load(null, null);
        store.setKeyEntry("leaf", leafKey.getPrivate(), password.toCharArray(),
                new Certificate[] {leafCert, caCert});
        Path p12 = dir.resolve("leaf.p12");
        try (OutputStream out = Files.newOutputStream(p12)) {
            store.store(out, password.toCharArray());
        }
        System.out.println("ROOT_SERIAL=" + caCert.getSerialNumber().toString(16).toUpperCase());
        System.out.println("LEAF_SERIAL=" + leafCert.getSerialNumber().toString(16).toUpperCase());
        System.out.println("LEAF_CN=" + leafCert.getSubjectX500Principal().getName());
    }

    /** 造一张证书：isCa 决定它是 CA 还是叶子。 */
    private static X509Certificate issue(X500Name issuer, Object issuerKeyOrPublic, X500Name subject,
                                         Object subjectKeyOrPrivate, BigInteger serial, boolean isCa) throws Exception {
        // gen 里两种调用姿势：自签时传 (caName, caPublic, caName, caPrivate)，签叶子时传 (caName, caPrivate, leafName, leafPublic)
        java.security.PublicKey subjectPublic;
        PrivateKey issuerPrivate;
        if (issuerKeyOrPublic instanceof PrivateKey priv) {
            issuerPrivate = priv;
            subjectPublic = (java.security.PublicKey) subjectKeyOrPrivate;
        } else {
            subjectPublic = (java.security.PublicKey) issuerKeyOrPublic;
            issuerPrivate = (PrivateKey) subjectKeyOrPrivate;
        }
        long now = System.currentTimeMillis();
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(issuer, serial,
                new Date(now - 3600_000L), new Date(now + 10L * 365 * 24 * 3600 * 1000), subject, subjectPublic);
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(isCa));
        builder.addExtension(Extension.keyUsage, true,
                new KeyUsage(isCa ? KeyUsage.keyCertSign | KeyUsage.cRLSign : KeyUsage.digitalSignature));
        ContentSigner signer = new JcaContentSignerBuilder("SM3withSM2").setProvider("BC").build(issuerPrivate);
        X509CertificateHolder holder = builder.build(signer);
        return new JcaX509CertificateConverter().setProvider("BC").getCertificate(holder);
    }

    /** 用 p12 里的私钥做 SM3withSM2 签名。 */
    private static String sign(Path p12, String password, String data) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12", "BC");
        try (InputStream in = Files.newInputStream(p12)) {
            store.load(in, password.toCharArray());
        }
        PrivateKey key = (PrivateKey) store.getKey("leaf", password.toCharArray());
        Signature signer = Signature.getInstance("SM3withSM2", "BC");
        signer.initSign(key);
        signer.update(data.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signer.sign());
    }

    /** 输出叶子证书的单行 PEM，直接当请求头用。 */
    private static String pem(Path p12, String password) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12", "BC");
        try (InputStream in = Files.newInputStream(p12)) {
            store.load(in, password.toCharArray());
        }
        X509Certificate cert = (X509Certificate) store.getCertificate("leaf");
        return toPem(cert.getEncoded()).trim().replace("\n", "\\n");
    }

    /** 输出公钥（X.509 SPKI 的 Base64），登记 partner_key 用。 */
    private static String pub(Path p12, String password) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12", "BC");
        try (InputStream in = Files.newInputStream(p12)) {
            store.load(in, password.toCharArray());
        }
        X509Certificate cert = (X509Certificate) store.getCertificate("leaf");
        return Base64.getEncoder().encodeToString(cert.getPublicKey().getEncoded());
    }

    private static String toPem(byte[] der) {
        String b64 = Base64.getEncoder().encodeToString(der);
        StringBuilder sb = new StringBuilder("-----BEGIN CERTIFICATE-----\n");
        for (int i = 0; i < b64.length(); i += 64) {
            sb.append(b64, i, Math.min(i + 64, b64.length())).append('\n');
        }
        return sb.append("-----END CERTIFICATE-----\n").toString();
    }
}
