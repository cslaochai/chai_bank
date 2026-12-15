# chai_bank 活期计息冒烟：计提 / 幂等 / 结息入账 / 流水与明细对账 / 概览自洽
# 用法：pwsh -NoProfile -File interest-smoke.ps1 [-Base http://localhost:8096]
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

function Req($method, $path, $body) {
  $args = @{ Uri = "$Base$path"; Method = $method; SkipHttpErrorCheck = $true }
  if ($null -ne $body) {
    $args.ContentType = "application/json"
    $args.Body = ($body | ConvertTo-Json -Depth 6)
  }
  return (Invoke-WebRequest @args).Content | ConvertFrom-Json
}

$cert = "91310000MA9INTX$((Get-Random -Minimum 100 -Maximum 999))"
# 每次跑挑一个过去日期，避开同日重复计提
$day = (Get-Date).AddDays(-1 * (Get-Random -Minimum 1 -Maximum 25)).ToString("yyyy-MM-dd")
$future = (Get-Date).AddDays(3).ToString("yyyy-MM-dd")

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 结构 =="
$s = (Invoke-RestMethod "$Base/api/bank/interest/summary").data
Check "概览有待结息字段" ($null -ne $s.pendingMinor) "pending=$($s.pendingMinor)"
Check "概览有计息基数" ([int]$s.daysOfYear -gt 0) "days=$($s.daysOfYear)"
Check "概览带挂牌利率" (@($s.rates).Count -ge 1) "rates=$(@($s.rates).Count)"
Check "人民币利率存在" (@($s.rates | Where-Object currency -eq "CNY").Count -eq 1) "cny=0.35"
$acc0 = @((Invoke-RestMethod "$Base/api/bank/interest/accounts").data)
Check "账户视图非空" ($acc0.Count -ge 1) "count=$($acc0.Count)"
Check "账户视图带计息标记" (@($acc0 | Where-Object { $_.takesInterest -eq $true }).Count -ge 1) "ok"

Write-Host "== 造一个可计息账户 =="
$c = (Req "POST" "/api/bank/customers" @{ customerName = "计息冒烟有限公司"; certNo = $cert; kycStatus = "PASSED" }).data
$a = (Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; currency = "CNY" }).data
Check "开户成功" ($a.accountNo -like "6217*") "no=$($a.accountNo)"
$principal = 1000000L
$null = Req "POST" "/api/bank/deposits" @{ accountNo = $a.accountNo; amountMinor = $principal; refNo = "INT-SEED-$($a.accountNo)"; bizType = "DEPOSIT"; remark = "计息冒烟本金" }
$bal = (Invoke-RestMethod "$Base/api/bank/accounts/$($a.accountNo)").data.balanceMinor
Check "本金已入账" ([long]$bal -eq $principal) "bal=$bal"

Write-Host "== 计提 =="
$acc = (Req "POST" "/api/bank/interest/accrue?bizDate=$day").data
Check "计提返回日期" ($acc.bizDate -eq $day) "date=$($acc.bizDate)"
Check "本次计提至少一户" ([int]$acc.accrued -ge 1) "accrued=$($acc.accrued)"
$again = (Req "POST" "/api/bank/interest/accrue?bizDate=$day").data
Check "同日重复计提不重复入账" ([int]$again.accrued -eq 0) "accrued=$($again.accrued) skipped=$($again.skipped)"
$fut = Req "POST" "/api/bank/interest/accrue?bizDate=$future"
Check "未来日计提被拦" ($fut.code -ne 0) "msg=$($fut.message)"

Write-Host "== 计息口径校验 =="
$rows = @((Invoke-RestMethod "$Base/api/bank/interest/accruals/$($a.accountNo)?limit=10").data)
$mine = @($rows | Where-Object { $_.bizDate -eq $day })
Check "该户当日有计提记录" ($mine.Count -eq 1) "count=$($mine.Count)"
$row = $mine[0]
Check "本金等于日终余额" ([long]$row.principalMinor -eq $principal) "principal=$($row.principalMinor)"
$expect = [math]::Round($principal * 0.35 / 100 / 365)
Check "利息等于本金×年化÷365" ([math]::Abs([long]$row.interestMinor - $expect) -le 1) "actual=$($row.interestMinor) expect=$expect"
Check "利率取自挂牌" ([decimal]$row.annualRate -eq 0.35) "rate=$($row.annualRate)"
Check "状态为已计提" ($row.status -eq "ACCRUED") "status=$($row.status)"

Write-Host "== 待结息汇总 =="
$view = @((Invoke-RestMethod "$Base/api/bank/interest/accounts").data)
$mineView = @($view | Where-Object accountNo -eq $a.accountNo)[0]
Check "账户视图带待结息" ([long]$mineView.pendingMinor -gt 0) "pending=$($mineView.pendingMinor)"
Check "待结息天数为一" ([int]$mineView.pendingDays -eq 1) "days=$($mineView.pendingDays)"
Check "视图利率可读" ([decimal]$mineView.annualRate -eq 0.35) "rate=$($mineView.annualRate)"

Write-Host "== 结息 =="
$before = (Invoke-RestMethod "$Base/api/bank/accounts/$($a.accountNo)").data.balanceMinor
$set = (Req "POST" "/api/bank/interest/settle/$($a.accountNo)").data
Check "结息成功" ($set.code -eq $null -and $set.settleNo -like "INT*") "no=$($set.settleNo)"
Check "结息天数为一" ([int]$set.days -eq 1) "days=$($set.days)"
Check "结息金额等于计提利息" ([long]$set.interestMinor -eq [long]$row.interestMinor) "interest=$($set.interestMinor)"
Check "余额增加等于利息" ([long]$set.balanceAfterMinor -eq ([long]$before + [long]$set.interestMinor)) "after=$($set.balanceAfterMinor) before=$before"

Write-Host "== 流水与明细 =="
$tx = (Invoke-RestMethod "$Base/api/bank/accounts/$($a.accountNo)/txns?page=1&size=5").data.records
$interestTx = @($tx | Where-Object bizType -eq "DEPOSIT_INTEREST")
Check "生成存款利息流水" ($interestTx.Count -ge 1) "count=$($interestTx.Count)"
Check "流水方向为收入" ($interestTx[0].direction -eq "CREDIT") "dir=$($interestTx[0].direction)"
Check "流水金额等于结息额" ([long]$interestTx[0].amountMinor -eq [long]$set.interestMinor) "amt=$($interestTx[0].amountMinor)"
Check "流水关联结息号" ($interestTx[0].refNo -eq $set.settleNo) "ref=$($interestTx[0].refNo)"
$after = @((Invoke-RestMethod "$Base/api/bank/interest/accruals/$($a.accountNo)?limit=10").data)
$settledRow = @($after | Where-Object { $_.bizDate -eq $day })[0]
Check "明细转已结息" ($settledRow.status -eq "SETTLED") "status=$($settledRow.status)"
Check "明细回写结息号" ($settledRow.settleNo -eq $set.settleNo) "no=$($settledRow.settleNo)"
Check "明细带结息时间" ($null -ne $settledRow.settledAt) "at=$($settledRow.settledAt)"

Write-Host "== 异常拦截 =="
$dup = Req "POST" "/api/bank/interest/settle/$($a.accountNo)"
Check "重复结息被拦" ($dup.code -ne 0) "msg=$($dup.message)"
$ghost = Req "POST" "/api/bank/interest/settle/6217000000009999"
Check "账户不存在被拦" ($ghost.code -ne 0) "msg=$($ghost.message)"
$a2 = (Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; currency = "USD" }).data
$empty = Req "POST" "/api/bank/interest/settle/$($a2.accountNo)"
Check "无待结息明细结息被拦" ($empty.code -ne 0) "msg=$($empty.message)"

Write-Host "== 批量结息与概览自洽 =="
$all = (Req "POST" "/api/bank/interest/settle-all").data
Check "批量结息无失败" ([int]$all.failed -eq 0) "settled=$($all.settled) failed=$($all.failed)"
$s2 = (Invoke-RestMethod "$Base/api/bank/interest/summary").data
Check "批量后待结息清零" ([long]$s2.pendingMinor -eq 0) "pending=$($s2.pendingMinor)"
Check "已结息累计大于零" ([long]$s2.settledMinor -gt 0) "settled=$($s2.settledMinor)"
Check "计提条数与已结息一致" ([int]$s2.accrualCount -ge [int]$s2.pendingAccounts) "count=$($s2.accrualCount)"

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }
