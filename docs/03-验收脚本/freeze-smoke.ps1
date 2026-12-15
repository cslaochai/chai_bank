# chai_bank 账户冻结与止付冒烟：部分冻结 / 止付 / 全额冻结 / 只收不付 / 解冻回补 / 出款拦截
# 用法：pwsh -NoProfile -File freeze-smoke.ps1 [-Base http://localhost:8096]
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

function Call($method, $path, $body) {
  try {
    if ($null -ne $body) {
      return Invoke-RestMethod "$Base$path" -Method $method -ContentType "application/json" -Body ($body | ConvertTo-Json -Depth 6)
    }
    return Invoke-RestMethod "$Base$path" -Method $method
  } catch {
    $resp = $_.ErrorDetails.Message
    if ($resp) { return ($resp | ConvertFrom-Json) }
    return [pscustomobject]@{ code = 0; message = $_.Exception.Message }
  }
}

function Acc($no) {
  return (Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no
}

$subject = "6217000000000004"
$payee = "6217000000000001"
$created = @()

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 基线 =="
$open = (Invoke-RestMethod "$Base/api/bank/freezes?accountNo=$subject&status=ACTIVE").data
foreach ($f in @($open)) { if ($f) { $null = Call Post "/api/bank/freezes/$($f.freezeNo)/release?operator=SYSTEM&reason=冒烟前复位" $null } }
$before = Acc $subject
Check "测试户正常" ($before.status -eq "ACTIVE") "$($before.accountNo) $($before.status)"
$chen = (Invoke-RestMethod "$Base/api/bank/operators/by-login/chen").data
$grants0 = @((Invoke-RestMethod "$Base/api/bank/operators/$($chen.opNo)/accounts").data | Where-Object canPay -eq 1 | ForEach-Object accountNo)
$null = Call Post "/api/bank/operators/$($chen.opNo)/accounts?canPay=true" @("6217000000000001", "6217000000000003", $subject)
$avail0 = [long]$before.availableMinor
$sum0 = (Invoke-RestMethod "$Base/api/bank/freezes/summary").data

Write-Host "== 部分冻结 =="
$part = Call Post "/api/bank/freezes" @{
  accountNo = $subject; freezeType = "PARTIAL"; reasonCode = "RISK"
  reason = "冒烟部分冻结"; amountMinor = 100000; operator = "chen"; expireDays = 1
}
$created += $part.data.freezeNo
Check "部分冻结受理" ($part.data.status -eq "ACTIVE") "$($part.data.freezeNo)"
Check "类型为部分冻结" ($part.data.freezeType -eq "PARTIAL") $part.data.freezeType
$afterPart = Acc $subject
Check "可用余额被扣" (([long]$afterPart.availableMinor) -eq ($avail0 - 100000)) "$($afterPart.availableMinor) <- $avail0"
Check "账面余额不动" (([long]$afterPart.balanceMinor) -eq [long]$before.balanceMinor) "$($afterPart.balanceMinor)"

$over = Call Post "/api/bank/freezes" @{
  accountNo = $subject; freezeType = "PARTIAL"; reasonCode = "RISK"
  reason = "超过可用"; amountMinor = 999999999999; operator = "chen"
}
Check "超可用冻不住" ($over.code -eq 400 -and $over.message -like "*可用余额不足*") $over.message
$zero = Call Post "/api/bank/freezes" @{
  accountNo = $subject; freezeType = "PARTIAL"; reasonCode = "RISK"; operator = "chen"
}
Check "部分冻结不填金额被拦" ($zero.code -eq 400 -and $zero.message -like "*必须填写冻结金额*") $zero.message

Write-Host "== 止付 =="
$stop = Call Post "/api/bank/freezes" @{
  accountNo = $subject; freezeType = "STOP_PAY"; reasonCode = "ARREAR"
  reason = "欠费止付"; operator = "chen"
}
$created += $stop.data.freezeNo
Check "止付受理" ($stop.data.status -eq "ACTIVE") "$($stop.data.freezeNo)"
$stopDup = Call Post "/api/bank/freezes" @{
  accountNo = $subject; freezeType = "STOP_PAY"; reasonCode = "ARREAR"; operator = "chen"
}
Check "重复止付被拦" ($stopDup.code -eq 400 -and $stopDup.message -like "*已止付*") $stopDup.message

$blockedByStop = Call Post "/api/bank/transfers" @{
  payerAccountNo = $subject; transferType = "INTERNAL"; payeeName = "人民币备付金"
  payeeAccountNo = $payee; amountMinor = 10000; maker = "chen"
}
Check "止付后不能转账" ($blockedByStop.code -eq 400 -and $blockedByStop.message -like "*已止付*") $blockedByStop.message

$blockedBatch = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $subject; batchType = "PAYROLL"; maker = "chen"
  items = @(@{ payeeName = "人民币备付金"; payeeAccountNo = $payee; amountMinor = 10000 })
}
Check "止付后不能代发" ($blockedBatch.code -eq 400 -and $blockedBatch.message -like "*已止付*") $blockedBatch.message

Write-Host "== 全额冻结：只收不付 =="
$full = Call Post "/api/bank/freezes" @{
  accountNo = $subject; freezeType = "FULL"; reasonCode = "JUDICIAL"
  reason = "司法冻结"; operator = "li"
}
$created += $full.data.freezeNo
Check "全额冻结受理" ($full.data.status -eq "ACTIVE") "$($full.data.freezeNo)"
Check "账户转为冻结" ((Acc $subject).status -eq "FROZEN") (Acc $subject).status

$dep = Call Post "/api/bank/deposits" @{
  accountNo = $subject; amountMinor = 1000; bizType = "DEPOSIT"
  refNo = "FRZ-" + (Get-Date -Format "HHmmss") + "-IN"; remark = "冻结期间入账"
}
Check "冻结户仍可入账" ($dep.code -eq 200) "code=$($dep.code)"

$fullDup = Call Post "/api/bank/freezes" @{
  accountNo = $subject; freezeType = "FULL"; reasonCode = "RISK"; operator = "li"
}
Check "重复全额冻结被拦" ($fullDup.code -eq 400 -and $fullDup.message -like "*已处于全额冻结*") $fullDup.message

$blockedByFull = Call Post "/api/bank/transfers" @{
  payerAccountNo = $subject; transferType = "INTERNAL"; payeeName = "人民币备付金"
  payeeAccountNo = $payee; amountMinor = 10000; maker = "chen"
}
Check "全额冻结后不能转账" ($blockedByFull.code -eq 400) $blockedByFull.message

$blockedPayout = Call Post "/api/bank/payouts" @{
  payoutNo = "PO-FRZ-" + (Get-Date -Format "HHmmss"); payerAccountNo = $subject
  payeeName = "冻结测试收款人"; payeeAccountNo = "6222000000000099"; amountMinor = 10000
  payeeBank = "中国工商银行"; remark = "冻结户出款应被拦"
}
Check "全额冻结后不能出款" ($blockedPayout.code -eq 400) $blockedPayout.message

Write-Host "== 列表与查询 =="
$byAcct = (Invoke-RestMethod "$Base/api/bank/freezes?accountNo=$subject").data
Check "按账号能查到登记" (@($byAcct).Count -ge 3) "$(@($byAcct).Count) 条"
$byType = (Invoke-RestMethod "$Base/api/bank/freezes?accountNo=$subject&freezeType=STOP_PAY").data
Check "按类型筛选" (@($byType | Where-Object freezeType -ne "STOP_PAY").Count -eq 0) "$(@($byType).Count) 条止付"
$detail = (Invoke-RestMethod "$Base/api/bank/freezes/$($full.data.freezeNo)").data
Check "按编号取详情" ($detail.freezeNo -eq $full.data.freezeNo) $detail.reasonCode

Write-Host "== 解冻 =="
$relFull = Call Post "/api/bank/freezes/$($full.data.freezeNo)/release?operator=li&reason=解除司法冻结" $null
Check "全额解冻成功" ($relFull.data.status -eq "RELEASED") $relFull.data.status
Check "账户恢复正常" ((Acc $subject).status -eq "ACTIVE") (Acc $subject).status

$relFullDup = Call Post "/api/bank/freezes/$($full.data.freezeNo)/release?operator=li&reason=重复解冻" $null
Check "重复解冻被拦" ($relFullDup.code -eq 400 -and $relFullDup.message -like "*不是冻结中*") $relFullDup.message

$relStop = Call Post "/api/bank/freezes/$($stop.data.freezeNo)/release?operator=chen&reason=缴清欠费" $null
Check "止付解冻成功" ($relStop.data.status -eq "RELEASED") $relStop.data.status

$relPart = Call Post "/api/bank/freezes/$($part.data.freezeNo)/release?operator=chen&reason=风控解除" $null
Check "部分解冻成功" ($relPart.data.status -eq "RELEASED") $relPart.data.status
$afterAll = Acc $subject
Check "可用余额已回补（含冻结期间入账 1000）" (([long]$afterAll.availableMinor) -eq ($avail0 + 1000)) "$($afterAll.availableMinor) <- $avail0 + 1000"

$transferAgain = Call Post "/api/bank/transfers" @{
  payerAccountNo = $subject; transferType = "INTERNAL"; payeeName = "人民币备付金"
  payeeAccountNo = $payee; amountMinor = 10000; maker = "chen"
}
Check "解冻后可正常转账" ($transferAgain.code -eq 200) $transferAgain.message

Write-Host "== 到期解冻 =="
$expire = Call Post "/api/bank/freezes/expire" $null
Check "到期扫描可调用" ($expire.code -eq 200) "处理 $($expire.data) 笔"

Write-Host "== 收尾 =="
foreach ($no in $created) {
  $row = (Invoke-RestMethod "$Base/api/bank/freezes/$no").data
  if ($row.status -eq "ACTIVE") { $null = Call Post "/api/bank/freezes/$no/release?operator=SYSTEM&reason=冒烟收尾" $null }
}
$left = (Invoke-RestMethod "$Base/api/bank/freezes?accountNo=$subject&status=ACTIVE").data
Check "测试户无残留冻结" (@($left).Count -eq 0) "$(@($left).Count) 条"
if (@($grants0).Count -gt 0) {
  $null = Call Post "/api/bank/operators/$($chen.opNo)/accounts?canPay=true" $grants0
}
$sumEnd = (Invoke-RestMethod "$Base/api/bank/freezes/summary").data
Check "概览口径可读" ($null -ne $sumEnd.total) "总 $($sumEnd.total) / 在冻 $($sumEnd.activeCount)"

Write-Host ""
Write-Host ("结果：PASS {0} / FAIL {1}" -f $ok, $bad)
if ($bad -gt 0) { exit 1 }