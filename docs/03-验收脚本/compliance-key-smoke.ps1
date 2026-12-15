# chai_bank 冒烟：签名密钥轮换与监管报送
# 用法：pwsh -NoProfile -File compliance-key-smoke.ps1 [-Base http://localhost:8096]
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
  try {
    if ($body) {
      Invoke-RestMethod "$Base$path" -Method Post -Headers $H -ContentType "application/json" -Body $body
    } else {
      Invoke-RestMethod "$Base$path" -Method Post -Headers $H
    }
  } catch {
    $_.ErrorDetails.Message
  }
}

Write-Host "== 1. 签名密钥轮换" -ForegroundColor Cyan
$Keys0 = Get2 "/api/bank/clearing/signing-keys"
Check "密钥-已初始化" ($Keys0.Count -ge 1) ("共 " + $Keys0.Count + " 把")
$Active0 = $Keys0 | Where-Object status -eq "ACTIVE" | Select-Object -First 1
Check "密钥-有启用版本" ($null -ne $Active0) ("v" + $Active0.keyVersion)
Check "密钥-指纹 32 位" ($Active0.fingerprint -match '^[0-9a-f]{32}$') $Active0.fingerprint

# 先发一笔，留作「旧版本报文」
$Body = @{
  senderNo = "PAY_CP01"; receiverNo = "CHAI_CN"; amountMinor = 1234; currency = "CNY"
  debtorName = "密钥冒烟"; debtorAccount = "6217000000000001"
  creditorName = "收款方"; creditorAccount = "6217000000000003"; remark = "轮换前报文"
} | ConvertTo-Json
$Old = (Post2 "/api/bank/clearing/messages" $Body).data.message
Check "密钥-旧报文带版本" ($Old.signKeyVersion -eq $Active0.keyVersion) ("v" + $Old.signKeyVersion)

$New = (Post2 "/api/bank/clearing/signing-keys/rotate?operator=smoke").data
Check "轮换-版本递增" ($New.keyVersion -eq ($Active0.keyVersion + 1)) ("v" + $Active0.keyVersion + " -> v" + $New.keyVersion)
Check "轮换-新钥启用" ($New.status -eq "ACTIVE") $New.status
Check "轮换-指纹变化" ($New.fingerprint -ne $Active0.fingerprint) $New.fingerprint

$Keys1 = Get2 "/api/bank/clearing/signing-keys"
$Retired = $Keys1 | Where-Object keyVersion -eq $Active0.keyVersion
Check "轮换-旧钥停用" ($Retired.status -eq "RETIRED") ("v" + $Retired.keyVersion + " " + $Retired.status)
Check "轮换-旧公钥保留" ([bool]$Retired.publicKey) ("长度 " + $Retired.publicKey.Length)

$VOld = (Post2 ("/api/bank/clearing/messages/" + $Old.msgId + "/verify") $null).data
Check "验签-旧版本报文仍通过" ($VOld.valid -eq $true) ("v" + $VOld.keyVersion + " valid=" + $VOld.valid)

$Fresh = (Post2 "/api/bank/clearing/messages" $Body).data.message
Check "验签-新报文用新版本" ($Fresh.signKeyVersion -eq $New.keyVersion) ("v" + $Fresh.signKeyVersion)
$VNew = (Post2 ("/api/bank/clearing/messages/" + $Fresh.msgId + "/verify") $null).data
Check "验签-新版本报文通过" ($VNew.valid -eq $true) ("v" + $VNew.keyVersion + " valid=" + $VNew.valid)

Write-Host "== 2. 大额自动报送" -ForegroundColor Cyan
$Summary0 = Get2 "/api/bank/compliance/summary"
$Threshold = [int64]$Summary0.THRESHOLD_MINOR
Check "大额-阈值已配置" ($Threshold -gt 0) ("阈值 " + $Threshold + " 分")

$LargeBody = @{
  senderNo = "PAY_CP01"; receiverNo = "CHAI_CN"; amountMinor = $Threshold; currency = "CNY"
  debtorName = "大额冒烟"; debtorAccount = "6217000000000001"
  creditorName = "收款方"; creditorAccount = "6217000000000003"; remark = "大额报送冒烟"
} | ConvertTo-Json
$Large = (Post2 "/api/bank/clearing/messages" $LargeBody).data.message
Check "大额-报文已清算" ($Large.status -eq "ACSC") ($Large.msgId + " " + $Large.status)

$Lar = (Get2 "/api/bank/compliance/reports?type=LARGE&limit=20") | Where-Object refNo -eq $Large.msgId | Select-Object -First 1
Check "大额-自动生成报送" ($null -ne $Lar) ($Lar.reportNo)
Check "大额-阈值一致" ($Lar.thresholdMinor -eq $Threshold) ([string]$Lar.thresholdMinor)
Check "大额-初始待报" ($Lar.status -eq "PENDING") $Lar.status

$Small = (Post2 "/api/bank/clearing/messages" (@{
  senderNo = "PAY_CP01"; receiverNo = "CHAI_CN"; amountMinor = 100; currency = "CNY"
  debtorName = "小额冒烟"; debtorAccount = "6217000000000001"
  creditorName = "收款方"; creditorAccount = "6217000000000003"; remark = "小额不报送"
} | ConvertTo-Json)).data.message
$SmallRep = (Get2 "/api/bank/compliance/reports?type=LARGE&limit=50") | Where-Object refNo -eq $Small.msgId
Check "大额-低于阈值不报" ($null -eq $SmallRep) ("小额报文 " + $Small.msgId)

$Sub = (Post2 ("/api/bank/compliance/reports/" + $Lar.reportNo + "/submit") $null).data
Check "报送-待报转已报" ($Sub.status -eq "SUBMITTED") ("报送时间 " + $Sub.submittedAt)
$Dup = Post2 ("/api/bank/compliance/reports/" + $Lar.reportNo + "/submit") $null
Check "报送-重复报送被拦" ($Dup -match "待报") "$Dup"
$Acc = (Post2 ("/api/bank/compliance/reports/" + $Lar.reportNo + "/accept") $null).data
Check "报送-监管受理" ($Acc.status -eq "ACCEPTED") $Acc.status

Write-Host "== 3. 可疑人工登记" -ForegroundColor Cyan
$Sus = (Post2 "/api/bank/compliance/reports" (@{
  accountNo = "6217000000000001"; counterparty = "境外某贸易公司"; amountMinor = 9800000
  currency = "USD"; refNo = ""; remark = "短期多笔接近阈值拆分汇款"
} | ConvertTo-Json)).data
Check "可疑-登记成功" ($Sus.reportType -eq "SUSPICIOUS") $Sus.reportNo
Check "可疑-初始待报" ($Sus.status -eq "PENDING") $Sus.status
Check "可疑-来源记人工" ($Sus.refType -eq "MANUAL") $Sus.refType
$NoRemark = Post2 "/api/bank/compliance/reports" (@{ accountNo = "6217000000000001"; amountMinor = 100 } | ConvertTo-Json)
Check "可疑-空描述被拦" ($NoRemark -match "可疑点") "$NoRemark"

$Sum = Get2 "/api/bank/compliance/summary"
Check "汇总-大额计数" ($Sum.LARGE -ge 1) ("LARGE=" + $Sum.LARGE)
Check "汇总-可疑计数" ($Sum.SUSPICIOUS -ge 1) ("SUSPICIOUS=" + $Sum.SUSPICIOUS)
Check "汇总-已受理计数" ($Sum.ACCEPTED -ge 1) ("ACCEPTED=" + $Sum.ACCEPTED)

Write-Host ""
Write-Host ("合计 通过 {0} / 失败 {1}" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }