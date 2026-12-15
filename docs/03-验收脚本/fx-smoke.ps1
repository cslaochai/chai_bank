# chai_bank 结售汇冒烟：牌价 / 结汇 / 购汇 / 双币账户联动 / 异常拦截 / 汇总
# 用法：pwsh -NoProfile -File fx-smoke.ps1 [-Base http://localhost:8096]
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

function Account($no) {
  return ((Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no)
}

$fxAcc = "6217000000000002"
$cnyAcc = "6217000000000001"

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 牌价 =="
$rates = (Invoke-RestMethod "$Base/api/bank/fx/rates").data
Check "牌价有 USD/CNY" (($rates | Where-Object pairCode -eq "USD/CNY").Count -ge 1) "共 $($rates.Count) 个币对"
$usd = $rates | Where-Object pairCode -eq "USD/CNY" | Select-Object -First 1
Check "买入价低于中间价" ([decimal]$usd.spotBuy -lt [decimal]$usd.midRate) "buy=$($usd.spotBuy) mid=$($usd.midRate)"
Check "卖出价高于中间价" ([decimal]$usd.spotSell -gt [decimal]$usd.midRate) "sell=$($usd.spotSell) mid=$($usd.midRate)"
$hist = (Invoke-RestMethod "$Base/api/bank/fx/rates/USD-CNY/history?limit=10").data
Check "牌价历史可查" ($hist.Count -ge 1) "count=$($hist.Count)"
$cfg = (Invoke-RestMethod "$Base/api/bank/fx/config").data
Check "口径配置下发" ($cfg.feeBps -ge 0 -and $cfg.defaultPair -eq "USD/CNY") "feeBps=$($cfg.feeBps) pair=$($cfg.defaultPair)"

Write-Host "== 结汇：外币出、人民币进 =="
$feeBps = [decimal]$cfg.feeBps
$buyFx = Account $fxAcc
$buyCny = Account $cnyAcc
if ($buyFx.availableMinor -lt 500000) {
  $null = Call Post "/api/bank/deposits" @{ accountNo = $fxAcc; amountMinor = 5000000; bizType = "DEPOSIT"; refNo = "FXSMOKE-" + (Get-Date -Format "HHmmss"); remark = "冒烟备金" }
  $buyFx = Account $fxAcc
}
$fxBefore = [long]$buyFx.balanceMinor
$cnyBefore = [long]$buyCny.balanceMinor

$settleBody = @{ dealType = "SETTLE"; pairCode = "USD/CNY"; fxAccountNo = $fxAcc; cnyAccountNo = $cnyAcc; fxAmountMinor = 20000; operator = "chen"; remark = "冒烟结汇" }
$settle = Call Post "/api/bank/fx/deals" $settleBody
Check "结汇成交" ($settle.code -eq 200) "code=$($settle.code) msg=$($settle.message)"
$d = $settle.data
$expectCny = [long][Math]::Round([decimal]$d.fxAmountMinor * [decimal]$usd.spotBuy)
$expectFee = [long][Math]::Round([decimal]$expectCny * $feeBps / 10000)
Check "折算金额与牌价一致" ([long]$d.cnyAmountMinor -eq $expectCny) "得 $($d.cnyAmountMinor) 期望 $expectCny"
Check "手续费按万分比计收" ([long]$d.feeMinor -eq $expectFee) "得 $($d.feeMinor) 期望 $expectFee"
Check "到手金额扣手续费" ([long]$d.settleMinor -eq ($expectCny - $expectFee)) "得 $($d.settleMinor)"
Check "成交状态 DONE" ($d.status -eq "DONE") "status=$($d.status)"
Check "成交编号带前缀" ($d.dealNo -like "FX*") "no=$($d.dealNo)"

$fxAfter = [long](Account $fxAcc).balanceMinor
$cnyAfter = [long](Account $cnyAcc).balanceMinor
Check "外币户扣减" (($fxBefore - $fxAfter) -eq 20000) "差 $($fxBefore - $fxAfter)"
Check "人民币户入账" (($cnyAfter - $cnyBefore) -eq [long]$d.settleMinor) "差 $($cnyAfter - $cnyBefore)"

Write-Host "== 购汇：人民币出、外币进 =="
$fxBefore2 = [long](Account $fxAcc).balanceMinor
$cnyBefore2 = [long](Account $cnyAcc).balanceMinor
$purchaseBody = @{ dealType = "PURCHASE"; pairCode = "USD/CNY"; fxAccountNo = $fxAcc; cnyAccountNo = $cnyAcc; fxAmountMinor = 10000; operator = "chen"; remark = "冒烟购汇" }
$buy = Call Post "/api/bank/fx/deals" $purchaseBody
Check "购汇成交" ($buy.code -eq 200) "code=$($buy.code)"
$p = $buy.data
$expectCny2 = [long][Math]::Round([decimal]$p.fxAmountMinor * [decimal]$usd.spotSell)
$expectFee2 = [long][Math]::Round([decimal]$expectCny2 * $feeBps / 10000)
Check "购汇折算用卖出价" ([long]$p.cnyAmountMinor -eq $expectCny2) "得 $($p.cnyAmountMinor) 期望 $expectCny2"
Check "购汇付出含手续费" ([long]$p.settleMinor -eq ($expectCny2 + $expectFee2)) "得 $($p.settleMinor)"

$fxAfter2 = [long](Account $fxAcc).balanceMinor
$cnyAfter2 = [long](Account $cnyAcc).balanceMinor
Check "外币户入账" (($fxAfter2 - $fxBefore2) -eq 10000) "差 $($fxAfter2 - $fxBefore2)"
Check "人民币户扣减含费" (($cnyBefore2 - $cnyAfter2) -eq [long]$p.settleMinor) "差 $($cnyBefore2 - $cnyAfter2)"

Write-Host "== 异常拦截 =="
$low = Call Post "/api/bank/fx/deals" @{ dealType = "SETTLE"; pairCode = "USD/CNY"; fxAccountNo = $fxAcc; cnyAccountNo = $cnyAcc; fxAmountMinor = 10; operator = "chen" }
Check "低于最小起做金额" ($low.code -ne 200 -and $low.message -like "*最小起做*") "msg=$($low.message)"
$same = Call Post "/api/bank/fx/deals" @{ dealType = "SETTLE"; fxAccountNo = $fxAcc; cnyAccountNo = $fxAcc; fxAmountMinor = 10000; operator = "chen" }
Check "同户被拦" ($same.code -ne 200 -and $same.message -like "*同一个账户*") "msg=$($same.message)"
$wrongCcy = Call Post "/api/bank/fx/deals" @{ dealType = "SETTLE"; fxAccountNo = $cnyAcc; cnyAccountNo = $fxAcc; fxAmountMinor = 10000; operator = "chen" }
Check "币种不符被拦" ($wrongCcy.code -ne 200 -and $wrongCcy.message -like "*币种*") "msg=$($wrongCcy.message)"
$badType = Call Post "/api/bank/fx/deals" @{ dealType = "BUY"; fxAmountMinor = 10000; operator = "chen" }
Check "方向非法被拦" ($badType.code -ne 200 -and $badType.message -like "*结售汇方向*") "msg=$($badType.message)"
$noOp = Call Post "/api/bank/fx/deals" @{ dealType = "SETTLE"; fxAmountMinor = 10000 }
Check "缺经办人被拦" ($noOp.code -ne 200) "code=$($noOp.code)"
$huge = Call Post "/api/bank/fx/deals" @{ dealType = "SETTLE"; pairCode = "USD/CNY"; fxAccountNo = $fxAcc; cnyAccountNo = $cnyAcc; fxAmountMinor = [long]$fxAfter2 + 100000000; operator = "chen" }
Check "可用不足被拦" ($huge.code -ne 200 -and $huge.message -like "*余额不足*") "msg=$($huge.message)"
$over = Call Post "/api/bank/fx/deals" @{ dealType = "SETTLE"; fxAccountNo = $fxAcc; cnyAccountNo = $cnyAcc; fxAmountMinor = 900000000; operator = "chen" }
Check "超单笔上限被拦" ($over.code -ne 200 -and $over.message -like "*单笔上限*") "msg=$($over.message)"

Write-Host "== 汇总与列表 =="
$sum = (Invoke-RestMethod "$Base/api/bank/fx/summary").data
Check "汇总有成交笔数" ($sum.count -ge 2) "count=$($sum.count)"
Check "汇总手续费非负" ([long]$sum.feeMinor -ge 0) "fee=$($sum.feeMinor)"
$deals = (Invoke-RestMethod "$Base/api/bank/fx/deals?limit=20").data
Check "成交列表可用" ($deals.Count -ge 2) "count=$($deals.Count)"
$settleOnly = (Invoke-RestMethod "$Base/api/bank/fx/deals?dealType=SETTLE&limit=50").data
Check "按方向过滤" (($settleOnly | Where-Object { $_.dealType -ne "SETTLE" }).Count -eq 0) "count=$($settleOnly.Count)"
$dealsNo = $deals[0].dealNo
Check "列表按时间倒序" ($deals[0].createdAt -ge $deals[-1].createdAt) "首 $($deals[0].createdAt) 末 $($deals[-1].createdAt)"

Write-Host "== 字典 =="
$dicts = (Invoke-RestMethod "$Base/api/bank/meta/dicts").data
$fxTypes = @($dicts.FxDealType.items)
Check "结售汇方向进字典" ($fxTypes.Count -eq 2) "count=$($fxTypes.Count)"
Check "字典带中文名" (($fxTypes | Where-Object { $_.code -eq "SETTLE" }).label -eq "结汇") "label=$(($fxTypes | Where-Object { $_.code -eq 'SETTLE' }).label)"

Write-Host ""
Write-Host ("== 汇总：PASS {0} / FAIL {1} ==" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }