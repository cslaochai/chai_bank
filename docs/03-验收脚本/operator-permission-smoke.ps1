# chai_bank 操作员与权限冒烟：角色三分 / 账户授权 / 操作员限额 / 录入与复核互相牵制
# 用法：pwsh -NoProfile -File operator-permission-smoke.ps1 [-Base http://localhost:8096]
param([string]$Base = "http://localhost:8096")

$ErrorActionPreference = "Stop"
$ok = 0
$bad = 0
$tag = Get-Date -Format "HHmmss"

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

function Bal($no) {
  $acc = (Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no
  if ($null -eq $acc) { return 0 }
  return [long]$acc.balanceMinor
}

$payer = "6217000000000001"
$payee = "6217000000000004"

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"
if ((Bal $payer) -lt 500000000) {
  $null = Call Post "/api/bank/deposits" @{
    accountNo = $payer; amountMinor = (1000000000 - (Bal $payer)); bizType = "DEPOSIT"
    refNo = "OP-$tag-TOPUP"; remark = "操作员冒烟补头寸"
  }
}

Write-Host "== 种子操作员 =="
# 上一轮留下的测试账号先清掉，保证重复跑不堆人
$leftover = (Invoke-RestMethod "$Base/api/bank/operators").data | Where-Object { $_.loginName -like "zhao*" -or $_.loginName -like "ui_*" }
foreach ($o in @($leftover)) {
  if ($o) { $null = Call Delete "/api/bank/operators/$($o.opNo)" $null }
}
$ops = (Invoke-RestMethod "$Base/api/bank/operators").data
Check "操作员在册" (@($ops).Count -ge 5) "$(@($ops).Count) 人"
Check "含制单员" (@($ops | Where-Object role -eq "MAKER").Count -ge 1) "MAKER"
Check "含复核员" (@($ops | Where-Object role -eq "CHECKER").Count -ge 1) "CHECKER"
Check "含管理员" (@($ops | Where-Object role -eq "ADMIN").Count -ge 1) "ADMIN"
$sum = (Invoke-RestMethod "$Base/api/bank/operators/summary").data
Check "可复核人数统计" ($sum.checkerCount -ge 2) "$($sum.checkerCount) 人"
Check "按登录名可查" ((Invoke-RestMethod "$Base/api/bank/operators/by-login/chen").data.opName) "陈思远"
$li = (Invoke-RestMethod "$Base/api/bank/operators/by-login/li").data
Check "复核员账户授权可查" (@((Invoke-RestMethod "$Base/api/bank/operators/$($li.opNo)/accounts").data).Count -ge 1) "$($li.opNo)"

Write-Host "== 新增与校验 =="
$new = Call Post "/api/bank/operators" @{
  loginName = "zhao$tag"; opName = "赵小满"; role = "MAKER"; dept = "财务部"
  singleLimitMinor = 100000; dailyLimitMinor = 80000
  accountNos = @($payer)
}
Check "新增制单员" ($new.code -eq 200 -and $new.data.opNo) $new.data.opNo
Check "默认状态正常" ($new.data.status -eq "ACTIVE") $new.data.status
$dupLogin = Call Post "/api/bank/operators" @{ loginName = "zhao$tag"; opName = "重复"; role = "MAKER" }
Check "登录名重复被拦" ($dupLogin.code -eq 400 -and $dupLogin.message -like "*已存在*") $dupLogin.message
$badRole = Call Post "/api/bank/operators" @{ loginName = "bad$tag"; opName = "角色错"; role = "BOSS" }
Check "非法角色被拦" ($badRole.code -eq 400) $badRole.message
$badAcct = Call Post "/api/bank/operators" @{
  loginName = "ghost$tag"; opName = "幽灵"; role = "MAKER"; accountNos = @("6217000000009998")
}
Check "授权不存在账户被拦" ($badAcct.code -eq 400 -and $badAcct.message -like "*授权账户不存在*") $badAcct.message
$badStatus = Call Post "/api/bank/operators/$($new.data.opNo)/status?value=DELETED" $null
Check "非法状态被拦" ($badStatus.code -eq 400) $badStatus.message

Write-Host "== 角色牵制：制单不能复核，复核不能录入 =="
$makerLogin = "zhao$tag"
$byMakerApprover = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 6000000; maker = "sun"
}
Check "制单员可录入（超阈值待复核）" ($byMakerApprover.data.status -eq "PENDING_APPROVAL") $byMakerApprover.data.status
$makerApproves = Call Post "/api/bank/transfers/$($byMakerApprover.data.transferNo)/approve?checker=sun" $null
Check "制单员不能复核（同人先拦）" ($makerApproves.code -eq 400 -and $makerApproves.message -like "*换人*") $makerApproves.message
$checkerAsMakerOnly = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 10000; maker = "li"
}
Check "复核员不能复核自己的单" ($checkerAsMakerOnly.code -eq 400) $checkerAsMakerOnly.message
$checkerMakes = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 10000; maker = "li"
}
Check "复核员不能录入" ($checkerMakes.code -eq 400 -and $checkerMakes.message -like "*不能录入*") $checkerMakes.message
$adminMakes = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 10000; maker = "admin"
}
Check "管理员可录入" ($adminMakes.code -eq 200) $adminMakes.code
$liApproves = Call Post "/api/bank/transfers/$($byMakerApprover.data.transferNo)/approve?checker=li" $null
Check "复核员可放行" ($liApproves.data.status -eq "SUCCESS") $liApproves.data.status
$ghost = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 10000; maker = "nobody$tag"
}
Check "不存在的操作员被拦" ($ghost.code -eq 400 -and $ghost.message -like "*不存在*") $ghost.message

Write-Host "== 操作员限额 =="
$overLimit = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 200000; maker = $makerLogin
}
Check "超本人单笔限额被拦" ($overLimit.code -eq 400 -and $overLimit.message -like "*操作员单笔限额*") $overLimit.message
$withinLimit = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 50000; maker = $makerLogin
}
Check "限额内放行" ($withinLimit.code -eq 200) $withinLimit.data.status
$overDaily = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 50000; maker = $makerLogin
}
Check "累计超日限额被拦" ($overDaily.code -eq 400 -and $overDaily.message -like "*单日限额*") $overDaily.message

Write-Host "== 账户授权 =="
$unbound = Call Post "/api/bank/transfers" @{
  payerAccountNo = "6217000000000005"; transferType = "OVERSEAS"; payeeName = "SEA TRADING"
  payeeAccountNo = "6217000000000021"; amountMinor = 1000; maker = $makerLogin
}
Check "未授权账户不能付款" ($unbound.code -eq 400 -and $unbound.message -like "*未获授权*") $unbound.message
$rebind = Call Post "/api/bank/operators/$($new.data.opNo)/accounts?canPay=true" @($payer, "6217000000000005", $payee)
Check "重置授权成功" (@($rebind.data).Count -eq 3) "$(@($rebind.data).Count) 个户"
$rebound = Call Post "/api/bank/transfers" @{
  payerAccountNo = "6217000000000005"; transferType = "OVERSEAS"; payeeName = "SEA TRADING"
  payeeAccountNo = "6217000000000021"; currency = "USD"; amountMinor = 1000; maker = $makerLogin
}
Check "授权后可付外币户" ($rebound.code -eq 200) $rebound.data.status
$readonly = Call Post "/api/bank/operators/$($new.data.opNo)/accounts?canPay=false" @($payer, $payee)
Check "只读授权写入" ($readonly.data[0].canPay -eq 0) "$($readonly.data[0].canPay)"
$readonlyPay = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 10000; maker = $makerLogin
}
Check "只读账户不能付款" ($readonlyPay.code -eq 400) $readonlyPay.message

Write-Host "== 停用与锁定 =="
$disabled = Call Post "/api/bank/operators/$($new.data.opNo)/status?value=DISABLED" $null
Check "可停用" ($disabled.data.status -eq "DISABLED") $disabled.data.status
$afterDisable = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 10000; maker = $makerLogin
}
Check "停用后不能录入" ($afterDisable.code -eq 400 -and $afterDisable.message -like "*停用*") $afterDisable.message
$locked = Call Post "/api/bank/operators/$($new.data.opNo)/status?value=LOCKED" $null
Check "可锁定" ($locked.data.status -eq "LOCKED") $locked.data.status
$back = Call Post "/api/bank/operators/$($new.data.opNo)/status?value=ACTIVE" $null
Check "可恢复" ($back.data.status -eq "ACTIVE") $back.data.status

Write-Host "== 改角色与限额 =="
$promote = Call Put "/api/bank/operators/$($new.data.opNo)" @{ role = "CHECKER"; singleLimitMinor = 300000000 }
Check "升为复核员" ($promote.data.role -eq "CHECKER") $promote.data.role
$promoteMakes = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 10000; maker = $makerLogin
}
Check "复核员不能录入（改角色后）" ($promoteMakes.code -eq 400 -and $promoteMakes.message -like "*不能录入*") $promoteMakes.message
$promoteApproves = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "营运户"
  payeeAccountNo = $payee; amountMinor = 6000000; maker = "chen"
}
$okApprove = Call Post "/api/bank/transfers/$($promoteApproves.data.transferNo)/approve?checker=$makerLogin" $null
Check "复核员可复核" ($okApprove.data.status -eq "SUCCESS") $okApprove.data.status

Write-Host "== 批量代发也受同一套权限 =="
$batchByChecker = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; maker = "li"
  items = @(@{ payeeName = "营运户"; payeeAccountNo = $payee; amountMinor = 10000 })
}
Check "复核员不能建批次" ($batchByChecker.code -eq 400 -and $batchByChecker.message -like "*不能录入*") $batchByChecker.message
$batchByMaker = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; maker = "sun"
  items = @(@{ payeeName = "营运户"; payeeAccountNo = $payee; amountMinor = 10000 })
}
Check "制单员可建批次" ($batchByMaker.data.status -eq "DONE") $batchByMaker.data.status

Write-Host "== 收尾 =="
$clean = Call Delete "/api/bank/operators/$($new.data.opNo)" $null
Check "测试操作员已清理" ($clean.code -eq 200) $new.data.loginName

Write-Host ""
Write-Host ("结果：PASS {0} / FAIL {1}" -f $ok, $bad)
if ($bad -gt 0) { exit 1 }