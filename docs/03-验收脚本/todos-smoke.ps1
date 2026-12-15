# chai_bank 待办中心冒烟：聚合结构 / 计数口径 / 与业务接口对账 / 跳转路径合法
# 用法：pwsh -NoProfile -File todos-smoke.ps1 [-Base http://localhost:8096]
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

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 待办结构 =="
$t = (Invoke-RestMethod "$Base/api/bank/todos").data
$items = @($t.items)
Check "有总数" ($null -ne $t.total) "total=$($t.total)"
Check "有紧急数" ($null -ne $t.urgent) "urgent=$($t.urgent)"
Check "七类待办齐全" ($items.Count -eq 7) "count=$($items.Count)"

$keys = @($items | ForEach-Object { $_.key })
foreach ($k in @("transfer-approval", "batch-approval", "loan-overdue", "loan-due",
                 "deposit-matured", "ticket-open", "freeze-active")) {
  Check "含 $k" ($keys -contains $k) ""
}

Write-Host "== 计数口径 =="
$sum = 0
foreach ($i in $items) { $sum += [long]$i.count }
Check "总数等于各类之和" ([long]$t.total -eq $sum) "total=$($t.total) sum=$sum"
$urgentSum = 0
foreach ($i in $items) { if ([long]$i.count -gt 0 -and $i.level -ne "normal") { $urgentSum += [long]$i.count } }
Check "紧急数等于告警类之和" ([long]$t.urgent -eq $urgentSum) "urgent=$($t.urgent) expect=$urgentSum"
$neg = @($items | Where-Object { [long]$_.count -lt 0 })
Check "计数无负数" ($neg.Count -eq 0) "neg=$($neg.Count)"

Write-Host "== 与业务接口对账 =="
$page = (Invoke-RestMethod "$Base/api/bank/transfers?status=PENDING_APPROVAL&page=1&size=200").data
$realTransfer = @($page.records).Count
$todoTransfer = [long](@($items | Where-Object key -eq "transfer-approval")[0].count)
Check "转账待复核数与转账接口一致" ($todoTransfer -eq $realTransfer) "todo=$todoTransfer api=$realTransfer"

$loans = @((Invoke-RestMethod "$Base/api/bank/loans").data)
$realOverdue = @($loans | Where-Object status -eq "OVERDUE").Count
$todoOverdue = [long](@($items | Where-Object key -eq "loan-overdue")[0].count)
Check "逾期借据数与借据接口一致" ($todoOverdue -eq $realOverdue) "todo=$todoOverdue api=$realOverdue"

$deposits = @((Invoke-RestMethod "$Base/api/bank/time-deposits").data)
$realMatured = @($deposits | Where-Object status -eq "MATURED").Count
$todoMatured = [long](@($items | Where-Object key -eq "deposit-matured")[0].count)
Check "定期到期待支取数一致" ($todoMatured -eq $realMatured) "todo=$todoMatured api=$realMatured"

Write-Host "== 跳转路径 =="
$paths = @($items | ForEach-Object { $_.path })
$legal = @("/dashboard", "/accounts", "/transfers", "/batch", "/operators", "/freezes", "/fx",
           "/time-deposits", "/credits", "/payouts", "/statements", "/journals", "/cards",
           "/authorizations", "/network", "/clearing", "/chargebacks", "/ops", "/compliance", "/keys")
foreach ($p in $paths) {
  Check "路径 $p 有页面" ($legal -contains $p) ""
}

Write-Host "== 只读性 =="
$before = (Invoke-RestMethod "$Base/api/bank/todos").data.total
$null = (Invoke-RestMethod "$Base/api/bank/todos").data.total
$after = (Invoke-RestMethod "$Base/api/bank/todos").data.total
Check "连查两次总数不变" ([long]$before -eq [long]$after) "before=$before after=$after"

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }
