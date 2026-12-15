# chai_bank 授信与流动资金贷款冒烟：开立授信 / 提款占额度 / 回拨改到期 / 逾期扫描 / 结清释放额度 / 异常拦截
# 用法：pwsh -NoProfile -File loan-smoke.ps1 [-Base http://localhost:8096]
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

function Bal($no) {
  $acc = (Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no
  if ($null -eq $acc) { return 0 }
  return [long]$acc.balanceMinor
}

$acc = "6217000000000003"

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 字典 =="
$dicts = (Invoke-RestMethod "$Base/api/bank/meta/dicts").data
$cs = @($dicts.CreditStatus.items)
$ls = @($dicts.LoanStatus.items)
Check "授信状态字典三档" ($cs.Count -eq 3) "count=$($cs.Count)"
Check "授信状态含结清关闭" (@($cs | Where-Object code -eq "CLOSED").Count -eq 1) "CLOSED=结清关闭"
Check "借据状态字典三档" ($ls.Count -eq 3) "count=$($ls.Count)"
Check "借据状态含逾期" (@($ls | Where-Object code -eq "OVERDUE").Count -eq 1) "OVERDUE=逾期"

Write-Host "== 开立授信 =="
$credit = (Call "POST" "/api/bank/credits" @{
    customerName = "冒烟测试企业有限公司"
    totalMinor   = 50000000
    annualRate   = 4.35
    operator     = "chen"
    remark       = "冒烟授信"
  }).data
Check "授信已开立" ($null -ne $credit.creditNo) "no=$($credit.creditNo)"
Check "授信状态生效" ($credit.status -eq "ACTIVE") "status=$($credit.status)"
Check "已用额度为零" ([long]$credit.usedMinor -eq 0) "used=$($credit.usedMinor)"
Check "额度到期日晚于今天" ([datetime]$credit.expireDate -gt (Get-Date)) "expire=$($credit.expireDate)"

Write-Host "== 提款放款 =="
$before = Bal $acc
$loan = (Call "POST" "/api/bank/loans" @{
    creditNo    = $credit.creditNo
    accountNo   = $acc
    amountMinor = 10000000
    termDays    = 60
    operator    = "chen"
    remark      = "冒烟放款"
  }).data
Check "借据已生成" ($null -ne $loan.loanNo) "no=$($loan.loanNo)"
Check "放款入账到活期户" ((Bal $acc) -eq ($before + 10000000)) "before=$before after=$(Bal $acc)"
Check "到期日为放款日加 60 天" (([datetime]$loan.dueDate - [datetime]$loan.drawdownDate).Days -eq 60) "due=$($loan.dueDate)"
$creditAfter = (Invoke-RestMethod "$Base/api/bank/credits").data | Where-Object creditNo -eq $credit.creditNo | Select-Object -First 1
Check "额度占用 10000000" ([long]$creditAfter.usedMinor -eq 10000000) "used=$($creditAfter.usedMinor)"

$page = (Invoke-RestMethod "$Base/api/bank/accounts/$acc/txns?page=1&size=10").data.records
$drawTxn = @($page) | Where-Object bizType -eq "LOAN_DRAW" | Select-Object -First 1
Check "流水业务类型为贷款放款" ($null -ne $drawTxn) "bizType=LOAN_DRAW"

Write-Host "== 异常拦截：提款 =="
$over = Call "POST" "/api/bank/loans" @{ creditNo = $credit.creditNo; accountNo = $acc; amountMinor = 99000000; termDays = 30 }
Check "超额提款被拦" ($over.code -ne 0) "code=$($over.code) msg=$($over.message)"
$small = Call "POST" "/api/bank/loans" @{ creditNo = $credit.creditNo; accountNo = $acc; amountMinor = 100; termDays = 30 }
Check "低于起点被拦" ($small.code -ne 0) "code=$($small.code) msg=$($small.message)"
$longTerm = Call "POST" "/api/bank/loans" @{ creditNo = $credit.creditNo; accountNo = $acc; amountMinor = 200000; termDays = 999 }
Check "期限超限被拦" ($longTerm.code -ne 0) "code=$($longTerm.code) msg=$($longTerm.message)"
$noCredit = Call "POST" "/api/bank/loans" @{ creditNo = "CR_NOT_EXIST"; accountNo = $acc; amountMinor = 200000; termDays = 30 }
Check "授信不存在被拦" ($noCredit.code -ne 0) "code=$($noCredit.code) msg=$($noCredit.message)"
$usd = Call "POST" "/api/bank/loans" @{ creditNo = $credit.creditNo; accountNo = "6217000000000002"; amountMinor = 200000; termDays = 30 }
Check "币种不符被拦" ($usd.code -ne 0) "code=$($usd.code) msg=$($usd.message)"

Write-Host "== 冻结授信后不可提款 =="
$frozen = (Call "POST" "/api/bank/credits/$($credit.creditNo)/status?status=FROZEN").data
Check "授信已冻结" ($frozen.status -eq "FROZEN") "status=$($frozen.status)"
$blocked = Call "POST" "/api/bank/loans" @{ creditNo = $credit.creditNo; accountNo = $acc; amountMinor = 200000; termDays = 30 }
Check "冻结后提款被拦" ($blocked.code -ne 0) "code=$($blocked.code) msg=$($blocked.message)"
$restored = (Call "POST" "/api/bank/credits/$($credit.creditNo)/status?status=ACTIVE").data
Check "授信已恢复" ($restored.status -eq "ACTIVE") "status=$($restored.status)"

Write-Host "== 有在贷借据不能关闭授信 =="
$closeBlocked = Call "POST" "/api/bank/credits/$($credit.creditNo)/status?status=CLOSED"
Check "关闭被拦" ($closeBlocked.code -ne 0) "code=$($closeBlocked.code) msg=$($closeBlocked.message)"

Write-Host "== 回拨 + 逾期扫描 =="
$back = (Call "POST" "/api/bank/loans/$($loan.loanNo)/backdate?days=100").data
Check "到期日前移到过去" ([datetime]$back.dueDate -lt (Get-Date)) "due=$($back.dueDate)"
Check "回拨不动本金" ([long]$back.amountMinor -eq 10000000) "amount=$($back.amountMinor)"
$marked = (Call "POST" "/api/bank/loans/overdue").data
Check "逾期扫描有命中" ([int]$marked.marked -ge 1) "marked=$($marked.marked)"
$overdueLoan = (Invoke-RestMethod "$Base/api/bank/loans").data | Where-Object loanNo -eq $loan.loanNo | Select-Object -First 1
Check "借据转逾期" ($overdueLoan.status -eq "OVERDUE") "status=$($overdueLoan.status)"

Write-Host "== 结清：本息扣款 + 额度释放 =="
$expect = [math]::Round(10000000 * 4.35 * 100 / (100 * 365), 0)
$beforeRepay = Bal $acc
$repaid = (Call "POST" "/api/bank/loans/$($loan.loanNo)/repay?operator=chen&remark=冒烟结清").data
Check "借据已结清" ($repaid.status -eq "REPAID") "status=$($repaid.status)"
Check "利息按实际天数算" ([long]$repaid.paidInterestMinor -eq $expect) "paid=$($repaid.paidInterestMinor) expect=$expect"
Check "本金利息一起扣" ((Bal $acc) -eq ($beforeRepay - 10000000 - $expect)) "before=$beforeRepay after=$(Bal $acc)"
Check "结清时间已记" ($null -ne $repaid.repaidAt) "at=$($repaid.repaidAt)"
$creditFree = (Invoke-RestMethod "$Base/api/bank/credits").data | Where-Object creditNo -eq $credit.creditNo | Select-Object -First 1
Check "额度已释放" ([long]$creditFree.usedMinor -eq 0) "used=$($creditFree.usedMinor)"

Write-Host "== 异常拦截：还款 =="
$again = Call "POST" "/api/bank/loans/$($loan.loanNo)/repay"
Check "重复结清被拦" ($again.code -ne 0) "code=$($again.code) msg=$($again.message)"

Write-Host "== 结清后可关闭授信 =="
$closed = (Call "POST" "/api/bank/credits/$($credit.creditNo)/status?status=CLOSED").data
Check "授信已关闭" ($closed.status -eq "CLOSED") "status=$($closed.status)"

Write-Host "== 概览 =="
$s = (Invoke-RestMethod "$Base/api/bank/loans/summary").data
Check "概览含可用额度字段" ($null -ne $s.creditFreeMinor) "free=$($s.creditFreeMinor)"
Check "概览在贷余额非负" ([long]$s.outstandingMinor -ge 0) "outstanding=$($s.outstandingMinor)"

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }