# chai_bank 余额构成与账户对账冒烟：可用/冻结/止付拆解、账实差提示、期初+净额与账面、分录覆盖、余额链
# 用法：pwsh -NoProfile -File recon-smoke.ps1 [-Base http://localhost:8096]
param([string]$Base = "http://localhost:8096")

$ErrorActionPreference = "Stop"
$ok = 0
$bad = 0
$stamp = (Get-Date -Format "yyyyMMddHHmmss")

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
      return Invoke-RestMethod "$Base$path" -Method $method -ContentType "application/json" -Body ($body | ConvertTo-Json)
    }
    return Invoke-RestMethod "$Base$path" -Method $method
  } catch {
    $resp = $_.ErrorDetails.Message
    if ($resp) { return ($resp | ConvertFrom-Json) }
    return [pscustomobject]@{ code = 0; message = $_.Exception.Message }
  }
}

function Comp($no) { return (Invoke-RestMethod "$Base/api/bank/accounts/$no/balance-composition").data }
function Recon($no, $from, $to) {
  return (Invoke-RestMethod "$Base/api/bank/accounts/$no/reconciliation?from=$from&to=$to").data
}

$today = (Get-Date -Format "yyyy-MM-dd")

Write-Host "== 健康检查 =="
$health = Invoke-RestMethod "$Base/actuator/health"
Check "actuator" ($health.status -eq "UP") $health.status

Write-Host "== 前置：建客户、开户、入金 1000 元 =="
$cust = Call Post "/api/bank/customers" @{
  customerName = "对账冒烟客户$stamp"; certNo = "9131$stamp"; industry = "批发业"
  legalPerson = "张三"; riskLevel = "LOW"; kycStatus = "PASSED"; operator = "chen"
}
Check "建档成功" ($cust.code -eq 200) $cust.message
$cif = $cust.data.customerNo

$open = Call Post "/api/bank/accounts" @{
  customerNo = $cif; accountType = "CORPORATE_SETTLE"; currency = "CNY"; operator = "chen"
}
Check "开户成功" ($open.code -eq 200) $open.message
$acct = $open.data.accountNo

$top = Call Post "/api/bank/deposits" @{
  accountNo = $acct; amountMinor = 100000; bizType = "DEPOSIT"; refNo = "RECON-$stamp"; remark = "对账冒烟入金"
}
Check "入金 1000 元" ($top.code -eq 200) $top.message

Write-Host "== 余额构成：干净户 =="
$c0 = Comp $acct
Check "账面等于可用" ([long]$c0.balanceMinor -eq 100000 -and [long]$c0.availableMinor -eq 100000) "$($c0.balanceMinor)/$($c0.availableMinor)"
Check "冻结合计为零" ([long]$c0.frozenMinor -eq 0) $c0.frozenMinor
Check "无账实差" ([long]$c0.unexplainedFrozenMinor -eq 0) $c0.unexplainedFrozenMinor
Check "可出款" ($c0.payable -eq $true) $c0.payable
Check "今日已出账为零" ([long]$c0.todayDebitMinor -eq 0) $c0.todayDebitMinor

Write-Host "== 余额构成：部分冻结 100 元 =="
$fz = Call Post "/api/bank/freezes" @{
  accountNo = $acct; freezeType = "PARTIAL"; reasonCode = "RISK"; amountMinor = 10000
  reason = "对账冒烟部分冻结"; operator = "chen"; expireDays = 1
}
Check "部分冻结成功" ($fz.code -eq 200) $fz.message
$fno = $fz.data.freezeNo

$c1 = Comp $acct
Check "可用减少 100 元" ([long]$c1.availableMinor -eq 90000) $c1.availableMinor
Check "账面对等不变" ([long]$c1.balanceMinor -eq 100000) $c1.balanceMinor
Check "冻结拆到部分冻结" ([long]$c1.partialFrozenMinor -eq 10000 -and [long]$c1.frozenMinor -eq 10000) "$($c1.partialFrozenMinor)/$($c1.frozenMinor)"
Check "账实差仍为零" ([long]$c1.unexplainedFrozenMinor -eq 0) $c1.unexplainedFrozenMinor
Check "明细带冻结号" (@($c1.details) | Where-Object freezeNo -eq $fno) $fno
Check "部分冻结下标可付" ($c1.payable -eq $true) $c1.payable

Write-Host "== 余额构成：全额冻结与止付 =="
$stop = Call Post "/api/bank/freezes" @{
  accountNo = $acct; freezeType = "STOP_PAY"; reasonCode = "ARREAR"; reason = "对账冒烟止付"; operator = "chen"
}
Check "止付登记成功" ($stop.code -eq 200) $stop.message
$stopNo = $stop.data.freezeNo
$c2 = Comp $acct
Check "止付计数为 1" ([long]$c2.stopPayCount -eq 1) $c2.stopPayCount
Check "止付即不可付" ($c2.payable -eq $false) $c2.payable
$rep = Call Post "/api/bank/freezes" @{
  accountNo = $acct; freezeType = "STOP_PAY"; reasonCode = "RISK"; reason = "重复登记"; operator = "chen"
}
Check "重复止付被拦" ($rep.code -eq 400) $rep.message

Write-Host "== 对账：三方一致 =="
$r0 = Recon $acct $today $today
Check "期初为零" ([long]$r0.openingMinor -eq 0) $r0.openingMinor
Check "入账合计等于入金" ([long]$r0.creditMinor -eq 100000) $r0.creditMinor
Check "期末与账面一致" ([long]$r0.balanceDiffMinor -eq 0 -and [long]$r0.closingByFlowMinor -eq 100000) "$($r0.closingByFlowMinor)/$($r0.balanceDiffMinor)"
Check "余额链无断点" ([int]$r0.breakCount -eq 0) $r0.breakCount
Check "分录两倍覆盖" ([int]$r0.entryCount -eq [int]$r0.expectEntryCount -and [long]$r0.entryAmountDiffMinor -eq 0) "$($r0.entryCount)/$($r0.expectEntryCount)"
Check "结论为一致" ($r0.balanced -eq $true) $r0.balanced

Write-Host "== 对账：区间与异常 =="
$rEmpty = Recon $acct "2026-01-05" "2026-01-06"
Check "无流水区间仍平衡" ($rEmpty.balanced -eq $true -and [int]$rEmpty.txnCount -eq 0) "txn=$($rEmpty.txnCount)"
$rev = Call Get "/api/bank/accounts/$acct/reconciliation?from=2026-12-10&to=2026-12-01" $null
Check "起止倒置被拦" ($rev.code -eq 400) $rev.message
$noSuch = Call Get "/api/bank/accounts/9999999999999999/reconciliation" $null
Check "账户不存在被拦" ($noSuch.code -eq 400) $noSuch.message

Write-Host "== 全行对账概览 =="
$ov = (Invoke-RestMethod "$Base/api/bank/reconciliations/overview?from=$today&to=$today").data
Check "覆盖全部账户" ([int]$ov.accountCount -gt 0) "accounts=$($ov.accountCount)"
Check "不一致账目可枚举" ($null -ne $ov.mismatchCount -and @($ov.rows).Count -eq [int]$ov.mismatchCount) "mismatch=$($ov.mismatchCount)"

Write-Host "== 收尾：解冻、解止付 =="
$rel1 = Call Post "/api/bank/freezes/$fno/release?operator=chen&reason=%E5%86%92%E7%83%9F%E8%A7%A3%E5%86%BB" $null
Check "部分冻结已解" ($rel1.code -eq 200) $rel1.message
$rel2 = Call Post "/api/bank/freezes/$stopNo/release?operator=chen&reason=%E5%86%92%E7%83%9F%E6%92%A4%E6%AD%A2%E4%BB%98" $null
Check "止付已撤销" ($rel2.code -eq 200) $rel2.message
$c3 = Comp $acct
Check "解冻后可用恢复" ([long]$c3.availableMinor -eq 100000 -and [long]$c3.frozenMinor -eq 0) "$($c3.availableMinor)/$($c3.frozenMinor)"
Check "撤销止付后恢复可付" ($c3.payable -eq $true) $c3.payable

Write-Host ""
Write-Host ("合计通过 {0} 项，失败 {1} 项" -f $ok, $bad) -ForegroundColor Cyan
if ($bad -gt 0) { exit 1 }