# chai_bank 账户限额冒烟：设置/清空 / 单笔拦截 / 日累计拦截 / 批量整批口径 / 出款与转账共用
# 用法：pwsh -NoProfile -File limit-smoke.ps1 [-Base http://localhost:8096]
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

# 统一取业务码，失败也返回 message，不抛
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

function Bal($no) {
  $acc = (Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no
  if ($null -eq $acc) { return 0 }
  return [long]$acc.balanceMinor
}

Write-Host "== 健康检查 =="
$health = Invoke-RestMethod "$Base/actuator/health"
Check "actuator" ($health.status -eq "UP") $health.status

Write-Host "== 前置：建客户并开户 =="
$cust = Call Post "/api/bank/customers" @{
  customerName = "限额冒烟客户$stamp"
  certNo       = "9131$stamp"
  industry     = "批发业"
  legalPerson  = "张三"
  riskLevel    = "LOW"
  kycStatus    = "PASSED"
  operator     = "chen"
}
Check "建档成功" ($cust.code -eq 200) $cust.message
$cif = $cust.data.customerNo

$open = Call Post "/api/bank/accounts" @{
  customerNo  = $cif
  accountType = "CORPORATE_SETTLE"
  currency    = "CNY"
  operator    = "chen"
}
Check "开户成功" ($open.code -eq 200) $open.message
$acct = $open.data.accountNo

$top = Call Post "/api/bank/deposits" @{
  accountNo   = $acct
  amountMinor = 100000
  bizType     = "DEPOSIT"
  refNo       = "LIMIT-$stamp"
  remark      = "限额冒烟补头寸"
}
Check "补头寸 1000 元" ($top.code -eq 200 -and (Bal $acct) -eq 100000) ("{0} 分" -f (Bal $acct))

# 转账与批量代发要先有操作员并授权能付款，出款接口不校验这一层。
# 单开一个临时操作员，跑完删掉，避免动到种子操作员已有的授权。
$maker = "limit$stamp"
$op = Call Post "/api/bank/operators" @{
  loginName = $maker; opName = "限额冒烟经办"; role = "MAKER"; dept = "财务部"
  accountNos = @("$acct")
}
Check "临时经办已授权新户" ($op.code -eq 200 -and @($op.data.accounts).Count -ge 1) $op.message

Write-Host "== 初始状态与设置限额 =="
$l0 = (Invoke-RestMethod "$Base/api/bank/accounts/$acct/limits").data
Check "初始无单笔限额" ($null -eq $l0.singleLimitMinor) "single=$($l0.singleLimitMinor)"
Check "初始无日限额" ($null -eq $l0.dailyLimitMinor) "daily=$($l0.dailyLimitMinor)"
Check "初始今日出账为零" ([long]$l0.todayDebitMinor -eq 0) "$($l0.todayDebitMinor)"

$set = Call Put "/api/bank/accounts/$acct/limits?singleLimitMinor=10000&dailyLimitMinor=30000" $null
Check "设置单笔 100 元 / 日 300 元" ($set.code -eq 200 -and [long]$set.data.singleLimitMinor -eq 10000 -and [long]$set.data.dailyLimitMinor -eq 30000) "single=$($set.data.singleLimitMinor) daily=$($set.data.dailyLimitMinor)"

$l1 = (Invoke-RestMethod "$Base/api/bank/accounts/$acct/limits").data
Check "读回限额一致" ([long]$l1.singleLimitMinor -eq 10000 -and [long]$l1.dailyLimitMinor -eq 30000) "single=$($l1.singleLimitMinor) daily=$($l1.dailyLimitMinor)"
Check "今日剩余 300 元" ([long]$l1.dailyRemainingMinor -eq 30000) "$($l1.dailyRemainingMinor)"

$badOrder = Call Put "/api/bank/accounts/$acct/limits?singleLimitMinor=40000&dailyLimitMinor=30000" $null
Check "单笔大于日累计被拦" ($badOrder.code -eq 400 -and $badOrder.message -like "*不能大于*") $badOrder.message
$badZero = Call Put "/api/bank/accounts/$acct/limits?singleLimitMinor=0" $null
Check "零限额被拦" ($badZero.code -eq 400) $badZero.message
$ghost = Call Get "/api/bank/accounts/6217000000009998/limits" $null
Check "不存在账户被拦" ($ghost.code -eq 400) $ghost.message

Write-Host "== 单笔限额拦截 =="
$over = Call Post "/api/bank/payouts" @{
  payoutNo = "PY-LIMIT-$stamp-1"; payerAccountNo = $acct
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBank = "中国工商银行长沙分行"
  amountMinor = 15000; remark = "超单笔冒烟"
}
Check "出款 150 元被单笔限额拦" ($over.code -eq 400 -and $over.message -like "*单笔限额*") $over.message
Check "被拦后余额不动" ((Bal $acct) -eq 100000) ("{0} 分" -f (Bal $acct))

Write-Host "== 转账与出款共用同一套口径 =="
$tr = Call Post "/api/bank/transfers" @{
  payerAccountNo = $acct; transferType = "INTERNAL"
  payeeName = "营运户"; payeeAccountNo = "6217000000000004"
  amountMinor = 10000; purpose = "限额冒烟行内"; maker = $maker
}
Check "转账 100 元（等于单笔上限）放行" ($tr.code -eq 200 -and $tr.data.status -eq "SUCCESS") $tr.message

$p2 = Call Post "/api/bank/payouts" @{
  payoutNo = "PY-LIMIT-$stamp-2"; payerAccountNo = $acct
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBank = "中国工商银行长沙分行"
  amountMinor = 5000; remark = "限额内出款"
}
Check "出款 50 元成功" ($p2.code -eq 200) $p2.message

$l2 = (Invoke-RestMethod "$Base/api/bank/accounts/$acct/limits").data
Check "今日已出账累计 150 元" ([long]$l2.todayDebitMinor -eq 15000) "$($l2.todayDebitMinor)"
Check "今日剩余 150 元" ([long]$l2.dailyRemainingMinor -eq 15000) "$($l2.dailyRemainingMinor)"

Write-Host "== 日累计限额拦截 =="
$p3 = Call Post "/api/bank/payouts" @{
  payoutNo = "PY-LIMIT-$stamp-3"; payerAccountNo = $acct
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBank = "中国工商银行长沙分行"
  amountMinor = 10000; remark = "累计内出款"
}
Check "出款 100 元成功（累计 250 元）" ($p3.code -eq 200) $p3.message
$p4 = Call Post "/api/bank/payouts" @{
  payoutNo = "PY-LIMIT-$stamp-4"; payerAccountNo = $acct
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBank = "中国工商银行长沙分行"
  amountMinor = 6000; remark = "超日累计冒烟"
}
Check "出款 60 元被日累计拦" ($p4.code -eq 400 -and $p4.message -like "*日累计*") $p4.message

Write-Host "== 批量代发整批口径 =="
$batchSingle = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $acct; batchType = "PAYROLL"; purpose = "限额批量"; maker = $maker
  items = @(@{ payeeName = "营运户"; payeeAccountNo = "6217000000000004"; amountMinor = 12000 })
}
Check "批量单行 120 元被单笔限额拦" ($batchSingle.code -eq 400 -and $batchSingle.message -like "*超过单笔限额*") $batchSingle.message
$batchTotal = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $acct; batchType = "PAYROLL"; purpose = "限额批量"; maker = $maker
  items = @(
    @{ payeeName = "营运户"; payeeAccountNo = "6217000000000004"; amountMinor = 4000 },
    @{ payeeName = "营运户"; payeeAccountNo = "6217000000000004"; amountMinor = 4000 }
  )
}
Check "批量合计 80 元撞日累计被拦" ($batchTotal.code -eq 400 -and $batchTotal.message -like "*日累计*") $batchTotal.message
Check "批量被拦后未动账" ((Bal $acct) -eq 75000) ("{0} 分" -f (Bal $acct))

Write-Host "== 取消限额后放行 =="
$clear = Call Put "/api/bank/accounts/$acct/limits" $null
Check "清空限额返回空值" ($null -eq $clear.data.singleLimitMinor -and $null -eq $clear.data.dailyLimitMinor) "single=$($clear.data.singleLimitMinor) daily=$($clear.data.dailyLimitMinor)"
$l3 = (Invoke-RestMethod "$Base/api/bank/accounts/$acct/limits").data
Check "清空后库内确实为空" ($null -eq $l3.singleLimitMinor -and $null -eq $l3.dailyLimitMinor) "single=$($l3.singleLimitMinor) daily=$($l3.dailyLimitMinor)"
Check "清空后剩余额度不限" ($null -eq $l3.dailyRemainingMinor) "$($l3.dailyRemainingMinor)"

$p5 = Call Post "/api/bank/payouts" @{
  payoutNo = "PY-LIMIT-$stamp-5"; payerAccountNo = $acct
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBank = "中国工商银行长沙分行"
  amountMinor = 15000; remark = "取消限额后出款"
}
Check "取消限额后 150 元出款放行" ($p5.code -eq 200) $p5.message
Check "余额扣减至 600 元" ((Bal $acct) -eq 60000) ("{0} 分" -f (Bal $acct))

Write-Host "== 收尾：余额清零后关户 =="
$flush = Call Post "/api/bank/transfers" @{
  payerAccountNo = $acct; transferType = "INTERNAL"
  payeeName = "营运户"; payeeAccountNo = "6217000000000004"
  amountMinor = 60000; purpose = "限额冒烟清零"; maker = $maker
}
Check "余额划回营运户" ($flush.code -eq 200) $flush.message
$closed = Call Post "/api/bank/accounts/$acct/close?reason=%E5%86%92%E7%83%9F%E6%B8%85%E7%90%86" $null
Check "关户完成" ($closed.code -eq 200 -and $closed.data.status -eq "CLOSED") "status=$($closed.data.status)"

$delOp = Call Delete "/api/bank/operators/$($op.data.opNo)" $null
Check "临时经办已清理" ($delOp.code -eq 200) $delOp.message

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }