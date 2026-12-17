# chai_bank 冒烟：机机接口接入加固
# 覆盖：密钥标识多钥并行 / 有效期 / IP 白名单 / 防重放 / 时间戳 / 配额限流 / 停用 / 调用审计
# 用法：pwsh -NoProfile -File api-signature-smoke.ps1 [-Base http://localhost:8096]
param([string]$Base = "http://localhost:8096")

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

# 每个测试方一把独立 ECDSA P-256 私钥，公钥登记到银行侧
function NewEc() { [System.Security.Cryptography.ECDsa]::Create([System.Security.Cryptography.ECCurve+NamedCurves]::nistP256) }
function PubKey($ec) { [Convert]::ToBase64String($ec.ExportSubjectPublicKeyInfo()) }

# 按银行侧规则签名调用：canonical = METHOD \n path \n ts \n nonce \n sha256Hex(body)
function Signed($ec, $path, $partner, $kid, $opts = @{}) {
  $ts = [string]([DateTimeOffset]::UtcNow.ToUnixTimeSeconds() + [int]($opts.tsOffset))
  $nonce = if ($opts.nonce) { $opts.nonce } else { [guid]::NewGuid().ToString("N") }
  $body = if ($opts.body) { $opts.body } else { "" }
  $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes($body)
  $canonical = "GET`n$path`n$ts`n$nonce`n" + (Sha256Hex $bodyBytes)
  $sig = [Convert]::ToBase64String($ec.SignData([System.Text.Encoding]::UTF8.GetBytes($canonical), [System.Security.Cryptography.HashAlgorithmName]::SHA256))
  if ($opts.badSig) { $sig = [Convert]::ToBase64String([byte[]]::new(70)) }
  $headers = @{
    "X-Partner-Id" = $partner
    "X-Timestamp"  = $ts
    "X-Nonce"      = $nonce
    "X-Signature"  = $sig
  }
  if ($kid) { $headers["X-Key-Id"] = $kid }
  Invoke-WebRequest -Uri "$Base$path" -Headers $headers -SkipHttpErrorCheck
}

function RegisterKey($partner, $kid, $pub, $extra = @{}) {
  $payload = @{ partnerCode = $partner; partnerName = "签名冒烟"; keyId = $kid; keyAlg = "SHA256withECDSA"; publicKey = $pub }
  foreach ($k in $extra.Keys) { $payload[$k] = $extra[$k] }
  Post2 "/api/portal/partner-keys" ($payload | ConvertTo-Json)
}

function DisableKey($partner, $kid) { Post2 "/api/portal/partner-keys/$partner/$kid/disable" $null }

$P = "SIGTEST"
$Key1 = NewEc
$Key2 = NewEc
$Key3 = NewEc
$Key4 = NewEc

Write-Host "== 1. 未签名调用" -ForegroundColor Cyan
$Anon = Invoke-WebRequest -Uri "$Base/api/bank/signing-key" -SkipHttpErrorCheck
Check "匿名-enforce=false 放行" ($Anon.StatusCode -eq 200) ("HTTP " + $Anon.StatusCode)

Write-Host "== 2. 已登记密钥正常验签" -ForegroundColor Cyan
RegisterKey $P "K1" (PubKey $Key1) @{ allowedIps = "10.9.9.0/24" } | Out-Null
$R = Signed $Key1 "/api/bank/signing-key" $P "K1"
Check "白名单-段外拒绝" ($R.StatusCode -eq 401 -and $R.Content -match "白名单") ("HTTP " + $R.StatusCode + " " + $R.Content)

RegisterKey $P "K1" (PubKey $Key1) @{ allowedIps = "127.0.0.1,::1" } | Out-Null
$R = Signed $Key1 "/api/bank/signing-key" $P "K1"
Check "验签-通过" ($R.StatusCode -eq 200) ("HTTP " + $R.StatusCode)
Check "白名单-段内放行" ($R.StatusCode -eq 200) "127.0.0.1 命中"

$R = Signed $Key1 "/api/bank/signing-key" $P "K9"
Check "密钥标识-未登记拒绝" ($R.StatusCode -eq 401 -and $R.Content -match "密钥标识") ("HTTP " + $R.StatusCode)

$R = Signed $Key1 "/api/bank/signing-key" $P "K1" @{ badSig = $true }
Check "签名-篡改拒绝" ($R.StatusCode -eq 401 -and $R.Content -match "签名") ("HTTP " + $R.StatusCode + " " + $R.Content)

$N = [guid]::NewGuid().ToString("N")
$R = Signed $Key1 "/api/bank/signing-key" $P "K1" @{ nonce = $N }
$R2 = Signed $Key1 "/api/bank/signing-key" $P "K1" @{ nonce = $N }
Check "防重放-nonce 二次拒绝" ($R2.StatusCode -eq 401 -and $R2.Content -match "重放") ("HTTP " + $R2.StatusCode)

$R = Signed $Key1 "/api/bank/signing-key" $P "K1" @{ tsOffset = -600 }
Check "时间戳-超窗拒绝" ($R.StatusCode -eq 401 -and $R.Content -match "过期") ("HTTP " + $R.StatusCode)

Write-Host "== 3. 有效期" -ForegroundColor Cyan
$Yesterday = (Get-Date).AddDays(-1).ToString("yyyy-MM-ddTHH:mm:ss")
$Tomorrow = (Get-Date).AddDays(1).ToString("yyyy-MM-ddTHH:mm:ss")
RegisterKey $P "K2" (PubKey $Key2) @{ expiresAt = $Yesterday } | Out-Null
$R = Signed $Key2 "/api/bank/signing-key" $P "K2"
Check "有效期-已失效拒绝" ($R.StatusCode -eq 401 -and $R.Content -match "有效期") ("HTTP " + $R.StatusCode)

RegisterKey $P "K3" (PubKey $Key3) @{ effectiveFrom = $Tomorrow } | Out-Null
$R = Signed $Key3 "/api/bank/signing-key" $P "K3"
Check "有效期-未生效拒绝" ($R.StatusCode -eq 401 -and $R.Content -match "有效期") ("HTTP " + $R.StatusCode)

Write-Host "== 4. 多钥并行" -ForegroundColor Cyan
$R = Signed $Key1 "/api/bank/signing-key" $P $null
Check "多钥-未带 Key-Id 拒绝" ($R.StatusCode -eq 401 -and $R.Content -match "X-Key-Id") ("HTTP " + $R.StatusCode + " " + $R.Content)

Write-Host "== 5. 配额限流" -ForegroundColor Cyan
RegisterKey $P "K4" (PubKey $Key4) @{ qps = 1 } | Out-Null
Start-Sleep -Milliseconds 1100
$Codes = @()
1..4 | ForEach-Object { $Codes += (Signed $Key4 "/api/bank/signing-key" $P "K4").StatusCode }
Check "配额-超限 429" ($Codes -contains 429) ("状态序列 " + ($Codes -join ","))
Check "配额-限额内仍 200" ($Codes -contains 200) ("状态序列 " + ($Codes -join ","))

Write-Host "== 6. 停用" -ForegroundColor Cyan
DisableKey $P "K4" | Out-Null
$R = Signed $Key4 "/api/bank/signing-key" $P "K4"
Check "停用-已停用钥拒绝" ($R.StatusCode -eq 401) ("HTTP " + $R.StatusCode + " " + $R.Content)

Write-Host "== 7. 调用审计" -ForegroundColor Cyan
$Logs = Get2 "/api/portal/api-call-logs?partnerCode=$P&limit=100"
Check "审计-有记录" ($Logs.Count -ge 8) ("共 " + $Logs.Count + " 条")
Check "审计-记到密钥标识" (($Logs | Where-Object keyId -eq "K4").Count -ge 4) ("K4 " + ($Logs | Where-Object keyId -eq "K4").Count + " 条")
Check "审计-PASS 记录" (($Logs | Where-Object result -eq "PASS").Count -ge 1) "成功调用留痕"
Check "审计-429 留痕" (($Logs | Where-Object statusCode -eq 429).Count -ge 1) "限流留痕"
Check "审计-含拒绝原因" (($Logs | Where-Object { $_.reason -match "白名单" }).Count -ge 1) "白名单原因可查"
Check "审计-摘要非空" (($Logs | Where-Object { $_.bodyDigest -and $_.bodyDigest.Length -eq 64 }).Count -ge 1) "只存 SHA-256"
$Unsigned = Get2 "/api/portal/api-call-logs?limit=100" | Where-Object result -eq "UNSIGNED"
Check "审计-匿名调用记 UNSIGNED" ($Unsigned.Count -ge 1) ("共 " + $Unsigned.Count + " 条")

Write-Host "== 8. 合作方公钥归属" -ForegroundColor Cyan
$Keys = Get2 "/api/portal/partner-keys"
$Chaipay = $Keys | Where-Object { $_.partnerCode -eq "CHAIPAY" -and $_.keyId -eq "K1" }
Check "CHAIPAY 公钥在位" ($null -ne $Chaipay -and $Chaipay.status -eq "ACTIVE") ("指纹 " + $Chaipay.fingerprint)

Write-Host "== 9. 清理" -ForegroundColor Cyan
foreach ($kid in @("K1", "K2", "K3")) {
  try { DisableKey $P $kid | Out-Null } catch { }
}
$Left = (Get2 "/api/portal/partner-keys") | Where-Object { $_.partnerCode -eq $P -and $_.status -eq "ACTIVE" }
Check "清理-测试钥全停用" ($Left.Count -eq 0) ("剩余启用 " + $Left.Count + " 把")

Write-Host ""
Write-Host ("结果：通过 {0} 项，失败 {1} 项" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }
