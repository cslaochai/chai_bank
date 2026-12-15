# chai_bank 账户利率冒烟：档位增改停 / 协议签订截断 / 执行利率来源 / 计息取价联动 / 类型与停用拦截
# 用法：pwsh -NoProfile -File rate-smoke.ps1 [-Base http://localhost:8096]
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

function Effective($no, $date) {
  $q = if ($date) { "?date=$date" } else { "" }
  return (Invoke-RestMethod "$Base/api/bank/rates/accounts/$no/effective$q").data
}

$today = (Get-Date -Format "yyyy-MM-dd")
$later = (Get-Date).AddDays(3).ToString("yyyy-MM-dd")
$laterMinus1 = (Get-Date).AddDays(2).ToString("yyyy-MM-dd")
$code = "RP_SMOKE_$stamp"
$rate = "RP_$stamp"

Write-Host "== 健康检查 =="
$health = Invoke-RestMethod "$Base/actuator/health"
Check "actuator" ($health.status -eq "UP") $health.status

Write-Host "== 档位：概览与种子 =="
$sum = (Invoke-RestMethod "$Base/api/bank/rates/summary").data
Check "概览有档位" ($sum.productCount -ge 3) "productCount=$($sum.productCount)"
Check "概览含币种挂牌" (@($sum.listedRates).Count -ge 1) "listed=$(@($sum.listedRates).Count)"
$list = (Invoke-RestMethod "$Base/api/bank/rates/products").data
$std = @($list.records) | Where-Object productCode -eq "RP_DEMAND_STD"
Check "标准活期档位存在" ($null -ne $std) "std=$($std.annualRate)"
Check "标准活期与挂牌同价" ([decimal]$std.annualRate -eq 0.35) "$($std.annualRate)"

Write-Host "== 档位：新建 / 校验 / 改价 =="
$new = Call Post "/api/bank/rates/products" @{
  productCode = $code; productName = "冒烟档位$stamp"; accountType = "CORPORATE_SETTLE"
  currency = "CNY"; annualRate = 1.10; minBalanceMinor = 10000; operator = "admin"; remark = "冒烟用"
}
Check "新建档位" ($new.code -eq 200 -and $new.data.productCode -eq $code) $new.message
Check "新建档位年化与起存" ([decimal]$new.data.annualRate -eq 1.10 -and [long]$new.data.minBalanceMinor -eq 10000) "$($new.data.annualRate)/$($new.data.minBalanceMinor)"

$dup = Call Post "/api/bank/rates/products" @{
  productCode = $code; productName = "重复"; accountType = "CORPORATE_SETTLE"; annualRate = 1.0
}
Check "档位代码重复被拦" ($dup.code -eq 400) $dup.message

$badRate = Call Post "/api/bank/rates/products" @{
  productCode = "RP_BAD_$stamp"; productName = "越界"; accountType = "CORPORATE_SETTLE"; annualRate = 25
}
Check "年化超 20 被拦" ($badRate.code -eq 400) $badRate.message

$edit = Call Put "/api/bank/rates/products/$code" @{
  productCode = $code; productName = "冒烟档位$stamp"; accountType = "CORPORATE_SETTLE"
  currency = "CNY"; annualRate = 1.15; operator = "admin"; remark = "冒烟改价"
}
Check "改价 1.10 -> 1.15" ($edit.code -eq 200 -and [decimal]$edit.data.annualRate -eq 1.15) "$($edit.data.annualRate)"
Check "改价不动起存额" ([long]$edit.data.minBalanceMinor -eq 10000) "$($edit.data.minBalanceMinor)"

Write-Host "== 前置：建客户并开人民币备付金户 =="
$cust = Call Post "/api/bank/customers" @{
  customerName = "利率冒烟客户$stamp"; certNo = "9131$stamp"; industry = "批发业"
  legalPerson = "张三"; riskLevel = "LOW"; kycStatus = "PASSED"; operator = "chen"
}
Check "建档成功" ($cust.code -eq 200) $cust.message
$cif = $cust.data.customerNo

$open = Call Post "/api/bank/accounts" @{
  customerNo = $cif; accountType = "CORPORATE_SETTLE"; currency = "CNY"; operator = "chen"
}
Check "开户成功" ($open.code -eq 200) $open.message
$acct = $open.data.accountNo

$bal = ([long]((Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $acct).balanceMinor)
Check "新户零余额" ($bal -eq 0) "$bal"

Write-Host "== 协议：签约与执行利率 =="
$before = Effective $acct $null
Check "未签约回币种挂牌" ($before.source -eq "LISTED") "$($before.annualRate)/$($before.sourceLabel)"

$sign = Call Post "/api/bank/rates/agreements" @{
  accountNo = $acct; productCode = $code; effectiveFrom = $today; operator = "admin"; remark = "冒烟首签"
}
Check "签约成功" ($sign.code -eq 200 -and $sign.data.status -eq "ACTIVE") $sign.message
Check "协议价取档位价" ([decimal]$sign.data.annualRate -eq 1.15) "$($sign.data.annualRate)"
$first = $sign.data.agreementNo

$eff = Effective $acct $null
Check "执行利率改按协议" ($eff.source -eq "AGREEMENT" -and [decimal]$eff.annualRate -eq 1.15) "$($eff.annualRate)/$($eff.sourceLabel)"
Check "执行利率带档位与协议号" ($eff.productCode -eq $code -and $eff.agreementNo -eq $first) "$($eff.productCode)"
Check "历史日期回挂牌" ((Effective $acct "2026-01-05").source -eq "LISTED") "2026-01-05"

$accs = (Invoke-RestMethod "$Base/api/bank/interest/accounts").data | Where-Object accountNo -eq $acct
Check "计息取协议价" ([decimal]$accs.annualRate -eq 1.15 -and $accs.rateSource -eq "AGREEMENT") "$($accs.annualRate)/$($accs.rateSource)"

Write-Host "== 协议：同日重签拦截 / 续签截断 =="
$same = Call Post "/api/bank/rates/agreements" @{
  accountNo = $acct; productCode = $code; effectiveFrom = $today; operator = "admin"
}
Check "同日重签被拦" ($same.code -eq 400) $same.message

$next = Call Post "/api/bank/rates/agreements" @{
  accountNo = $acct; productCode = $code; annualRate = 1.30; effectiveFrom = $later; operator = "admin"; remark = "冒烟续签"
}
Check "晚于旧协议可续签" ($next.code -eq 200 -and [decimal]$next.data.annualRate -eq 1.30) $next.message
$second = $next.data.agreementNo

$hist = (Invoke-RestMethod "$Base/api/bank/rates/agreements?accountNo=$acct").data
$old = @($hist) | Where-Object agreementNo -eq $first
Check "旧协议被截到前一天" ($old.effectiveTo -eq $laterMinus1) "$($old.effectiveFrom)~$($old.effectiveTo)"
Check "旧协议仍保留在执行" ($old.status -eq "ACTIVE") $old.status
Check "续签当日按新价" ([decimal](Effective $acct $later).annualRate -eq 1.30) "$((Effective $acct $later).annualRate)"
Check "续签前一日仍按旧价" ([decimal](Effective $acct $laterMinus1).annualRate -eq 1.15) "$((Effective $acct $laterMinus1).annualRate)"

Write-Host "== 协议：类型不匹配 / 档位停用拦截 =="

$mismatch = Call Post "/api/bank/rates/agreements" @{
  accountNo = $acct; productCode = "RP_PIA_PREF"; effectiveFrom = $today
}
Check "备付金档位签结算户被拦" ($mismatch.code -eq 400) $mismatch.message

$stop = Call Post "/api/bank/rates/products/$code/status?value=CLOSED" $null
Check "档位挂着协议不能停用" ($stop.code -eq 400) $stop.message

Write-Host "== 协议：解约与恢复挂牌 =="
$t1 = Call Post "/api/bank/rates/agreements/$second/terminate?operator=admin&reason=%E5%86%92%E7%83%9F%E8%A7%A3%E7%BA%A6" $null
Check "解约成功" ($t1.code -eq 200 -and $t1.data.status -eq "CLOSED") $t1.message
Check "解约当日失效" ($t1.data.effectiveTo -eq $today) "$($t1.data.effectiveTo)"

$t2 = Call Post "/api/bank/rates/agreements/$first/terminate?operator=admin&reason=%E5%86%92%E7%83%9F%E6%B8%85%E7%90%86" $null
Check "旧协议一并解约" ($t2.code -eq 200) $t2.message

$after = Effective $acct $null
Check "解约后回币种挂牌" ($after.source -eq "LISTED" -and [decimal]$after.annualRate -eq 0.35) "$($after.annualRate)/$($after.sourceLabel)"

$stop2 = Call Post "/api/bank/rates/products/$code/status?value=CLOSED" $null
Check "无协议后档位可停用" ($stop2.code -eq 200 -and $stop2.data.status -eq "CLOSED") $stop2.message
$start = Call Post "/api/bank/rates/products/$code/status?value=ACTIVE" $null
Check "档位可重新启用" ($start.code -eq 200 -and $start.data.status -eq "ACTIVE") $start.message

Write-Host "== 收尾：关户 =="
$close = Call Post "/api/bank/accounts/$acct/close?reason=%E5%86%92%E7%83%9F%E6%94%B6%E5%B0%BE" $null
Check "冒烟户关户" ($close.code -eq 200) $close.message

Write-Host ""
Write-Host ("合计通过 {0} 项，失败 {1} 项" -f $ok, $bad) -ForegroundColor Cyan
if ($bad -gt 0) { exit 1 }