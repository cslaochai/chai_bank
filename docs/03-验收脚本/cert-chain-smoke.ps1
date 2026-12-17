# chai_bank 冒烟：机机接口证书链接入
# 覆盖：从对手方公司域拉信任锚 / 只认本域签出的链（别家公司域一律拒绝）/ 证书台账绑定 /
#       序列号与密钥标识匹配 / 停用 / 非受信 CA 拒绝 / 证书私钥验签 / 防重放 / 时间戳 /
#       审计带证书序列号 / 锚即门禁 / 国密 SM2
# 用法：pwsh -NoProfile -File cert-chain-smoke.ps1 [-Base http://localhost:8097]
# 前置：银行配置的 chaibank.ca.company-uscc 指向 ChaiPay 的公司域；测试用根 CA 与客户端证书由脚本现场生成
param(
  [string]$Base = "http://localhost:8097",
  [string]$CaBase = "http://localhost:8092/ssl",
  # 对手方（ChaiPay）在 CA 里的公司域
  [string]$Uscc = "91430104MA4PAY001A",
  [string]$CaCertDir = "E:\work_source\his_cslk\csssl\source\ssl_backend\data\certs\companies\91430104MA4PAY001A\issued",
  # 别家公司域（麓康医院）的签发目录，用来证明银行不认别人的证书
  [string]$OtherCertDir = "E:\work_source\his_cslk\csssl\source\ssl_backend\data\certs\companies\91430100MA4L5K2N3T\issued",
  # 对手方（ChaiPay）自己持有的客户端密钥库：CA 走申请-审批-签发后拿到，配在 chaipay 侧
  [string]$ClientP12 = "E:\work_source\his_cslk\chaipay\certs\chaipay-client.p12",
  [string]$ClientP12Pwd = "chai123"
)

$ErrorActionPreference = "Stop"
$ok = 0
$bad = 0

function Check($name, $cond, $detail) {
  if ($cond) {
    $script:ok++
    Write-Host ("  [PASS] {0} {1}" -f $name, $detail) -ForegroundColor Green
  } else {
    $script:bad++
    Write-Host ("  [FAIL] {0} {1}" -f $name, $detail) -ForegroundColor Red
  }
}

# ---------- 现场造一套测试 CA 与客户端证书 ----------

$Dir = Join-Path $env:TEMP "cb-cert"
$kt = "D:\tool_jdks\jdk_21\bin\keytool.exe"
$pw = "changeit"

function Keytool($argv) {
  $out = & $kt @argv 2>&1
  if ($LASTEXITCODE -ne 0) { throw "keytool 失败：$($argv -join ' ')`n$out" }
}

if (-not (Test-Path "$Dir\leaf.pem")) {
  if (Test-Path $Dir) { Remove-Item -Recurse -Force $Dir }
  New-Item -ItemType Directory $Dir | Out-Null
  Keytool @("-genkeypair", "-alias", "ca", "-keyalg", "EC", "-groupname", "secp256r1",
    "-dname", "CN=ChaiBankSmokeCA,O=ChaiBank,C=CN", "-ext", "bc:c", "-validity", "3650",
    "-keystore", "$Dir\ca.p12", "-storetype", "PKCS12", "-storepass", $pw, "-keypass", $pw)
  Keytool @("-genkeypair", "-alias", "leaf", "-keyalg", "EC", "-groupname", "secp256r1",
    "-dname", "CN=CHAIPAY-SMOKE,OU=ChaiPay,O=ChaiPay,C=CN", "-validity", "3650",
    "-keystore", "$Dir\leaf.p12", "-storetype", "PKCS12", "-storepass", $pw, "-keypass", $pw)
  Keytool @("-certreq", "-alias", "leaf", "-keystore", "$Dir\leaf.p12", "-storepass", $pw, "-file", "$Dir\leaf.csr")
  Keytool @("-gencert", "-alias", "ca", "-keystore", "$Dir\ca.p12", "-storepass", $pw,
    "-infile", "$Dir\leaf.csr", "-outfile", "$Dir\leaf.cer", "-rfc",
    "-ext", "ku:c=digitalSignature", "-ext", "eku=clientAuth", "-validity", "3650")
  Keytool @("-exportcert", "-rfc", "-alias", "ca", "-keystore", "$Dir\ca.p12", "-storepass", $pw, "-file", "$Dir\ca.pem")
  Keytool @("-importcert", "-noprompt", "-alias", "ca", "-file", "$Dir\ca.pem", "-keystore", "$Dir\leaf.p12", "-storepass", $pw)
  Keytool @("-importcert", "-noprompt", "-alias", "leaf", "-file", "$Dir\leaf.cer", "-keystore", "$Dir\leaf.p12", "-storepass", $pw)
  Keytool @("-exportcert", "-rfc", "-alias", "leaf", "-keystore", "$Dir\leaf.p12", "-storepass", $pw, "-file", "$Dir\leaf.pem")
  # 外来 CA：不在锚里，用来证明锚是真门禁
  Keytool @("-genkeypair", "-alias", "ca2", "-keyalg", "EC", "-groupname", "secp256r1",
    "-dname", "CN=ForeignCA,O=Other,C=CN", "-ext", "bc:c", "-validity", "3650",
    "-keystore", "$Dir\ca2.p12", "-storetype", "PKCS12", "-storepass", $pw, "-keypass", $pw)
  Keytool @("-genkeypair", "-alias", "leaf2", "-keyalg", "EC", "-groupname", "secp256r1",
    "-dname", "CN=FOREIGN-CLIENT,O=Other,C=CN", "-validity", "3650",
    "-keystore", "$Dir\leaf2.p12", "-storetype", "PKCS12", "-storepass", $pw, "-keypass", $pw)
  Keytool @("-certreq", "-alias", "leaf2", "-keystore", "$Dir\leaf2.p12", "-storepass", $pw, "-file", "$Dir\leaf2.csr")
  Keytool @("-gencert", "-alias", "ca2", "-keystore", "$Dir\ca2.p12", "-storepass", $pw,
    "-infile", "$Dir\leaf2.csr", "-outfile", "$Dir\leaf2.cer", "-rfc", "-ext", "ku:c=digitalSignature", "-validity", "3650")
}

$CaPem = Get-Content "$Dir\ca.pem" -Raw
$LeafPem = Get-Content "$Dir\leaf.pem" -Raw
$ForeignPem = Get-Content "$Dir\leaf2.cer" -Raw
$LeafP12 = "$Dir\leaf.p12"

# 每跑一次造一张新叶子（序列号必新），用来验"链能过但台账没这条"这条拒绝
$tag = [guid]::NewGuid().ToString("N").Substring(0, 8)
Remove-Item "$Dir\probe.p12", "$Dir\probe.csr", "$Dir\probe.cer" -ErrorAction SilentlyContinue
Keytool @("-genkeypair", "-alias", "probe", "-keyalg", "EC", "-groupname", "secp256r1",
  "-dname", "CN=CHAIPAY-PROBE-$tag,OU=ChaiPay,O=ChaiPay,C=CN", "-validity", "3650",
  "-keystore", "$Dir\probe.p12", "-storetype", "PKCS12", "-storepass", $pw, "-keypass", $pw)
Keytool @("-certreq", "-alias", "probe", "-keystore", "$Dir\probe.p12", "-storepass", $pw, "-file", "$Dir\probe.csr")
Keytool @("-gencert", "-alias", "ca", "-keystore", "$Dir\ca.p12", "-storepass", $pw,
  "-infile", "$Dir\probe.csr", "-outfile", "$Dir\probe.cer", "-rfc", "-ext", "ku:c=digitalSignature", "-validity", "3650")
$ProbePem = Get-Content "$Dir\probe.cer" -Raw

# 头部只能放单行，换行压成 \n 字面量，服务端会还原
function Flat($pem) { ($pem.Trim() -replace "`r?`n", '\n') }

$LeafCert = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new(
  [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($LeafP12, $pw))
# PowerShell 调不到扩展方法，直接走静态入口
$LeafKey = [System.Security.Cryptography.X509Certificates.ECDsaCertificateExtensions]::GetECDsaPrivateKey($LeafCert)
if ($null -eq $LeafKey) { throw "取不到测试证书私钥：$LeafP12" }

# ---------- 银行侧网银面 ----------

$Login = Invoke-RestMethod "$Base/api/portal/login" -Method Post -ContentType "application/json" -Body '{"username":"admin","password":"bank123"}'
$H = @{ Authorization = "Bearer $($Login.data.token)" }

function Get2($path) { (Invoke-RestMethod "$Base$path" -Headers $H).data }
function Post2($path, $body) {
  if ($body) {
    Invoke-RestMethod "$Base$path" -Method Post -Headers $H -ContentType "application/json" -Body $body
  } else {
    Invoke-RestMethod "$Base$path" -Method Post -Headers $H
  }
}

function Sha256Hex([byte[]]$bytes) {
  $h = [System.Security.Cryptography.SHA256]::HashData($bytes)
  return -join ($h | ForEach-Object { $_.ToString("x2") })
}

# 证书模式调用：canonical 与公钥模式一致，旗标换证书
function CertCall($path, $partner, $kid, $pem, $opts = @{}) {
  $ts = [string]([DateTimeOffset]::UtcNow.ToUnixTimeSeconds() + [int]($opts.tsOffset))
  $nonce = if ($opts.nonce) { $opts.nonce } else { [guid]::NewGuid().ToString("N") }
  $canonical = "GET`n$path`n$ts`n$nonce`n" + (Sha256Hex ([byte[]]::new(0)))
  $sig = [Convert]::ToBase64String($LeafKey.SignData([System.Text.Encoding]::UTF8.GetBytes($canonical),
      [System.Security.Cryptography.HashAlgorithmName]::SHA256))
  if ($opts.badSig) { $sig = [Convert]::ToBase64String([byte[]]::new(70)) }
  $headers = @{
    "X-Partner-Id" = $partner
    "X-Timestamp"  = $ts
    "X-Nonce"      = $nonce
    "X-Signature"  = $sig
    "X-Client-Cert" = (Flat $pem)
  }
  if ($kid) { $headers["X-Key-Id"] = $kid }
  $resp = Invoke-WebRequest -Uri "$Base$path" -Headers $headers -SkipHttpErrorCheck
  return @{ status = [int]$resp.StatusCode; body = $resp.Content; nonce = $nonce }
}

function Msg($r) {
  try { return ($r.body | ConvertFrom-Json).message } catch { return $r.body }
}

$P = "SIGCERT"
$ApiPath = "/api/bank/signing-key"

# 证书模式也要有 partner_key 记录：配额、启用状态都挂在它上面
$leafPub = [Convert]::ToBase64String($LeafCert.PublicKey.ExportSubjectPublicKeyInfo())
try {
  Post2 "/api/portal/partner-keys" (@{
      partnerCode = $P; partnerName = "证书冒烟"; keyId = "K1"; keyAlg = "SHA256withECDSA"; publicKey = $leafPub
    } | ConvertTo-Json) | Out-Null
} catch {
  # 重复跑时密钥已在册，忽略即可
}

Write-Host "`n== 一、信任锚 ==" -ForegroundColor Cyan

$trust = Get2 "/api/portal/pki/trust"
Check "接入口径可查" ($trust.caBaseUrl -like "*8092*") "CA=$($trust.caBaseUrl) 公司域=$($trust.companyUscc)"

$pulled = Post2 "/api/portal/pki/anchors/pull" $null
$rootAnchor = @($pulled.data) | Where-Object { $_.anchorType -eq "ROOT" } | Select-Object -First 1
Check "从 CA 拉根证书" ($null -ne $rootAnchor -and $rootAnchor.source -eq "CA_PULL") "主体=$($rootAnchor.subjectCn) 序列=$($rootAnchor.serialHex)"
Check "根证书带有效期" ($null -ne $rootAnchor.validTo) "至 $($rootAnchor.validTo)"

$subAnchor = @($pulled.data) | Where-Object { $_.anchorType -eq "SUB_CA" } | Select-Object -First 1
Check "从 CA 拉二级 CA" ($null -ne $subAnchor) "主体=$($subAnchor.subjectCn)"

$anchors = Get2 "/api/portal/pki/anchors"
Check "锚列表可按序列去重落库" (@($anchors).Count -ge 1) "共 $(@($anchors).Count) 个"

Write-Host "`n== 二、只认对手方公司域（别家主体的证书不认）==" -ForegroundColor Cyan

$otherCert = Get-ChildItem $OtherCertDir -Recurse -Filter cert.pem -ErrorAction SilentlyContinue | Select-Object -First 1
Check "取到别家公司域（麓康医院）的证书" ($null -ne $otherCert) "$($otherCert.FullName)"
$otherPem = Get-Content $otherCert.FullName -Raw
$r = CertCall $ApiPath "CHAIPAY" "K1" $otherPem
Check "别家公司域签的证书被拒" ($r.status -eq 401 -and (Msg $r) -like "*证书链*") (Msg $r)

if (Test-Path $ClientP12) {
  Write-Host "`n== 三、对手方域真实证书（CA 签发、私钥自持）==" -ForegroundColor Cyan

  $realFirst = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($ClientP12, $ClientP12Pwd)
  $realObj = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($realFirst)
  $realKey = [System.Security.Cryptography.X509Certificates.RSACertificateExtensions]::GetRSAPrivateKey($realObj)
  if ($null -eq $realKey) { throw "取不到客户端证书私钥：$ClientP12" }
  $realSerial = $realObj.SerialNumber
  $realPem = "-----BEGIN CERTIFICATE-----`n" + [Convert]::ToBase64String($realObj.RawData) + "`n-----END CERTIFICATE-----`n"
  Write-Host ("  证书 {0} / 序列 {1}" -f $realObj.Subject, $realSerial) -ForegroundColor DarkGray

  function RealCall($path, $partner, $kid, $pem, $opts = @{}) {
    $ts = [string]([DateTimeOffset]::UtcNow.ToUnixTimeSeconds() + [int]($opts.tsOffset))
    $nonce = if ($opts.nonce) { $opts.nonce } else { [guid]::NewGuid().ToString("N") }
    $canonical = "GET`n$path`n$ts`n$nonce`n" + (Sha256Hex ([byte[]]::new(0)))
    $sig = [Convert]::ToBase64String($realKey.SignData([System.Text.Encoding]::UTF8.GetBytes($canonical),
        [System.Security.Cryptography.HashAlgorithmName]::SHA256,
        [System.Security.Cryptography.RSASignaturePadding]::Pkcs1))
    if ($opts.badSig) { $sig = [Convert]::ToBase64String([byte[]]::new(256)) }
    $headers = @{
      "X-Partner-Id"  = $partner
      "X-Key-Id"      = $kid
      "X-Timestamp"   = $ts
      "X-Nonce"       = $nonce
      "X-Signature"   = $sig
      "X-Client-Cert" = (Flat $pem)
    }
    $resp = Invoke-WebRequest -Uri "$Base$path" -Headers $headers -SkipHttpErrorCheck
    $parsed = $null
    try { $parsed = $resp.Content | ConvertFrom-Json } catch { }
    [pscustomobject]@{ status = [int]$resp.StatusCode; body = $parsed; nonce = $nonce }
  }

  # .NET 的 SerialNumber 带前导 0 且大写，.NET/JDK 两侧序列号写法不一，比对前统一
  function NormSerial($s) { if (-not $s) { return "" }; (($s.ToUpper()) -replace '^0+', '') }
  $realKey2 = NormSerial $realSerial

  $onFile = @(Get2 "/api/portal/pki/certs") | Where-Object {
    (NormSerial $_.serialHex) -eq $realKey2 -and $_.status -ne "DISABLED"
  } | Select-Object -First 1
  if (-not $onFile) {
    $r = RealCall $ApiPath "CHAIPAY" "K1" $realPem
    Check "真证书链通过、台账未登记被拒" ($r.status -eq 401 -and (Msg $r) -like "*未登记*") (Msg $r)
    Post2 "/api/portal/pki/certs" (@{ partnerCode = "CHAIPAY"; keyId = "K1"; certPem = $realPem } | ConvertTo-Json) | Out-Null
  } else {
    Check "真证书已在台账" ((NormSerial $onFile.serialHex) -eq $realKey2) "序列=$($onFile.serialHex)"
  }

  $r = RealCall $ApiPath "CHAIPAY" "K1" $realPem
  Check "真证书 + 真私钥调用成功" ($r.status -eq 200) "HTTP $($r.status)"

  $log = @(Get2 "/api/portal/api-call-logs?partnerCode=CHAIPAY&limit=10") |
    Where-Object { (NormSerial $_.certSerial) -eq $realKey2 } | Select-Object -First 1
  Check "审计落到这张证书" ($null -ne $log -and $log.result -eq "PASS") "结果=$($log.result) 序列=$($log.certSerial)"

  $r = RealCall $ApiPath "CHAIPAY" "K1" $realPem @{ badSig = $true }
  Check "真证书错误签名被拒" ($r.status -eq 401 -and (Msg $r) -like "*签名*") (Msg $r)

  $r = RealCall $ApiPath "CHAIPAY" "K9" $realPem
  Check "真证书与密钥标识不匹配被拒" ($r.status -eq 401 -and (Msg $r) -like "*密钥标识*") (Msg $r)
} else {
  Write-Host "  [SKIP] 没找到对手方 p12（$ClientP12），跳过真证书正向组" -ForegroundColor Yellow
}

Write-Host "`n== 四、自有测试 CA：正向打通 ==" -ForegroundColor Cyan

$testAnchor = Post2 "/api/portal/pki/anchors" (@{
    anchorName = "冒烟测试根 CA"; anchorType = "ROOT"; certPem = $CaPem
  } | ConvertTo-Json)
Check "手工登记信任锚" ($null -ne $testAnchor.data.serialHex) "序列=$($testAnchor.data.serialHex)"

$r = CertCall $ApiPath $P "K1" $ProbePem
Check "叶子未登记被拒（链已过）" ($r.status -eq 401 -and (Msg $r) -like "*未登记*") (Msg $r)

$leafRow = Post2 "/api/portal/pki/certs" (@{ partnerCode = $P; keyId = "K1"; certPem = $LeafPem } | ConvertTo-Json)
Check "客户端证书入台账" ($leafRow.data.subjectCn -eq "CHAIPAY-SMOKE") "主体=$($leafRow.data.subjectCn) 序列=$($leafRow.data.serialHex)"

$r = CertCall $ApiPath $P "K1" $LeafPem
Check "证书 + 私钥签名调用成功" ($r.status -eq 200) "HTTP $($r.status)"

$r2 = CertCall $ApiPath $P "K1" $LeafPem @{ nonce = $r.nonce }
Check "nonce 重放被拒" ($r2.status -eq 401 -and (Msg $r2) -like "*nonce*") (Msg $r2)

$r3 = CertCall $ApiPath $P "K1" $LeafPem @{ tsOffset = -600 }
Check "时间戳过期被拒" ($r3.status -eq 401) (Msg $r3)

$r4 = CertCall $ApiPath $P "K1" $LeafPem @{ badSig = $true }
Check "证书模式错误签名被拒" ($r4.status -eq 401 -and (Msg $r4) -like "*签名*") (Msg $r4)

$r5 = CertCall $ApiPath $P "K1" $ForeignPem
Check "非受信 CA 证书被拒" ($r5.status -eq 401 -and (Msg $r5) -like "*证书链*") (Msg $r5)

Write-Host "`n== 五、国密 SM2：同一套算法 ==" -ForegroundColor Cyan

# 行方 CA 签的是 SM2 证书，这里用 BouncyCastle 现场造一条国密链，验银行侧能收
$sm2Dir = Join-Path $env:TEMP "cb-sm2"
$sm2Tool = Join-Path $PSScriptRoot "sm2\Sm2CertTool.java"
$sm2Cp = @(
  "$env:USERPROFILE\.m2\repository\org\bouncycastle\bcprov-jdk18on\1.78.1\bcprov-jdk18on-1.78.1.jar",
  "$env:USERPROFILE\.m2\repository\org\bouncycastle\bcpkix-jdk18on\1.78.1\bcpkix-jdk18on-1.78.1.jar",
  "$env:USERPROFILE\.m2\repository\org\bouncycastle\bcutil-jdk18on\1.78.1\bcutil-jdk18on-1.78.1.jar"
) -join ";"
if (-not (Test-Path "$sm2Dir\leaf.p12")) {
  & "D:\tool_jdks\jdk_21\bin\java.exe" -cp $sm2Cp $sm2Tool gen $sm2Dir "changeit" | Out-Null
}
$sm2CaPem = Get-Content "$sm2Dir\ca.pem" -Raw
$sm2LeafPem = & "D:\tool_jdks\jdk_21\bin\java.exe" -cp $sm2Cp $sm2Tool pem "$sm2Dir\leaf.p12" "changeit"
$sm2Pub = & "D:\tool_jdks\jdk_21\bin\java.exe" -cp $sm2Cp $sm2Tool pub "$sm2Dir\leaf.p12" "changeit"

$sm2Anchor = Post2 "/api/portal/pki/anchors" (@{
    anchorName = "冒烟国密根 CA"; anchorType = "ROOT"; certPem = $sm2CaPem
  } | ConvertTo-Json)
Check "国密根证书可入锚库（JDK 认不出的曲线）" ($null -ne $sm2Anchor.data.serialHex) "序列=$($sm2Anchor.data.serialHex)"

$sm2Cert = Post2 "/api/portal/pki/certs" (@{ partnerCode = "SIGCERTSM2"; keyId = "K1"; certPem = $sm2LeafPem } | ConvertTo-Json)
Check "国密客户端证书入台账" ($sm2Cert.data.subjectCn -like "*CHAIPAY-SM2*") "主体=$($sm2Cert.data.subjectCn)"

try {
  Post2 "/api/portal/partner-keys" (@{
      partnerCode = "SIGCERTSM2"; partnerName = "国密冒烟"; keyId = "K1"; keyAlg = "SM3withSM2"; publicKey = $sm2Pub
    } | ConvertTo-Json) | Out-Null
} catch { }

$ts = [string]([DateTimeOffset]::UtcNow.ToUnixTimeSeconds())
$nonce = [guid]::NewGuid().ToString("N")
$hash = Sha256Hex ([byte[]]::new(0))
Set-Content "$sm2Dir\canonical.txt" "GET`n$ApiPath`n$ts`n$nonce`n$hash" -NoNewline -Encoding utf8
$sm2Sig = & "D:\tool_jdks\jdk_21\bin\java.exe" -cp $sm2Cp $sm2Tool sign "$sm2Dir\leaf.p12" "changeit" "$sm2Dir\canonical.txt"
$resp = Invoke-WebRequest -Uri "$Base$ApiPath" -SkipHttpErrorCheck -Headers @{
  "X-Partner-Id" = "SIGCERTSM2"; "X-Key-Id" = "K1"; "X-Timestamp" = $ts; "X-Nonce" = $nonce
  "X-Signature" = $sm2Sig; "X-Client-Cert" = $sm2LeafPem
}
Check "SM3withSM2 签名调用成功" ([int]$resp.StatusCode -eq 200) "HTTP $($resp.StatusCode) $(Msg @{body=$resp.Content})"

$resp = Invoke-WebRequest -Uri "$Base$ApiPath" -SkipHttpErrorCheck -Headers @{
  "X-Partner-Id" = "SIGCERTSM2"; "X-Key-Id" = "K1"; "X-Timestamp" = $ts
  "X-Nonce" = [guid]::NewGuid().ToString("N")
  "X-Signature" = [Convert]::ToBase64String([byte[]]::new(70)); "X-Client-Cert" = $sm2LeafPem
}
Check "国密证书伪造签名被拒" ([int]$resp.StatusCode -eq 401) (Msg @{body=$resp.Content})

Write-Host "`n== 六、审计与锚门禁 ==" -ForegroundColor Cyan

$logs = Get2 "/api/portal/api-call-logs?partnerCode=$P&limit=30"
$withSerial = @($logs) | Where-Object { $_.certSerial } | Select-Object -First 1
Check "审计记录证书序列号" ($null -ne $withSerial) "序列=$($withSerial.certSerial) 结果=$($withSerial.result)"

Post2 "/api/portal/pki/anchors/$($testAnchor.data.id)/disable" $null | Out-Null
$r6 = CertCall $ApiPath $P "K1" $LeafPem
Check "停用锚后链即失效" ($r6.status -eq 401 -and ((Msg $r6) -like "*证书链*" -or (Msg $r6) -like "*信任锚*")) (Msg $r6)

$left = Get2 "/api/portal/pki/anchors"
$still = @($left) | Where-Object { $_.source -eq "CA_PULL" -and $_.status -eq "ACTIVE" }
Check "真实 CA 锚不受影响" (@($still).Count -ge 1) "在册 $(@($still).Count) 个"

Write-Host ("`n结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }

