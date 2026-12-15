# chai_bank 定期存款冒烟：利率档 / 开立扣款 / 提前支取 / 到期支取 / 自动转存 / 异常拦截
# 用法：pwsh -NoProfile -File time-deposit-smoke.ps1 [-Base http://localhost:8096]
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

Write-Host "== 利率档 =="
$rates = @((Invoke-RestMethod "$Base/api/bank/time-deposits/rates").data)
Check "在售档位五档" ($rates.Count -eq 5) "count=$($rates.Count)"
Check "期限升序" ($rates[0].termMonths -lt $rates[-1].termMonths) "首 $($rates[0].termMonths) 末 $($rates[-1].termMonths)"
$r3 = $rates | Where-Object termMonths -eq 3 | Select-Object -First 1
Check "三个月档存在" ($null -ne $r3) "rate=$($r3.annualRate)"
Check "提前支取利率低于约定期" ([decimal]$r3.earlyRate -lt [decimal]$r3.annualRate) "early=$($r3.earlyRate) term=$($r3.annualRate)"
$allRates = @((Invoke-RestMethod "$Base/api/bank/time-deposits/rates/all").data)
Check "含停售档查询可用" ($allRates.Count -ge 5) "count=$($allRates.Count)"

Write-Host "== 开立：本金从活期转出 =="
$before = Bal $acc
$openBody = @{ accountNo = $acc; amountMinor = 3000000; termMonths = 3; operator = "chen"; autoRenew = $false; remark = "冒烟定期" }
$open = Call Post "/api/bank/time-deposits" $openBody
Check "开立成功" ($open.code -eq 200) "code=$($open.code) msg=$($open.message)"
$d = $open.data
$expectInterest = [long][Math]::Round(3000000 * [decimal]$d.annualRate * 90 / 100 / 365)
Check "存单编号带前缀" ($d.depositNo -like "TD*") "no=$($d.depositNo)"
Check "状态存续" ($d.status -eq "ACTIVE") "status=$($d.status)"
Check "到期日三个月后" ($d.maturityDate -eq ([datetime]$d.startDate).AddMonths(3).ToString("yyyy-MM-dd")) "maturity=$($d.maturityDate)"
Check "利息预估符合公式" ([Math]::Abs([long]$d.interestMinor - $expectInterest) -le 1) "得 $($d.interestMinor) 期望 $expectInterest"
$after = Bal $acc
Check "活期本金已扣" (($before - $after) -eq 3000000) "差 $($before - $after)"

Write-Host "== 开立异常 =="
$low = Call Post "/api/bank/time-deposits" @{ accountNo = $acc; amountMinor = 1000; termMonths = 3; operator = "chen" }
Check "低于起存被拦" ($low.code -ne 200 -and $low.message -like "*起存*") "msg=$($low.message)"
$noTerm = Call Post "/api/bank/time-deposits" @{ accountNo = $acc; amountMinor = 3000000; termMonths = 13; operator = "chen" }
Check "没有该期限被拦" ($noTerm.code -ne 200 -and $noTerm.message -like "*在售*") "msg=$($noTerm.message)"
$fxAcc = "6217000000000002"
$fxTry = Call Post "/api/bank/time-deposits" @{ accountNo = $fxAcc; amountMinor = 3000000; termMonths = 3; operator = "chen" }
Check "外币户被拦" ($fxTry.code -ne 200 -and $fxTry.message -like "*人民币*") "msg=$($fxTry.message)"
$tooMuch = Call Post "/api/bank/time-deposits" @{ accountNo = $acc; amountMinor = 900000000000; termMonths = 3; operator = "chen" }
Check "可用不足被拦" ($tooMuch.code -ne 200 -and $tooMuch.message -like "*余额不足*") "msg=$($tooMuch.message)"

Write-Host "== 提前支取：按活期利率 =="
$before2 = Bal $acc
$null = Call Post "/api/bank/time-deposits/$($d.depositNo)/backdate?days=10" $null
$w1 = Call Post "/api/bank/time-deposits/$($d.depositNo)/withdraw?operator=li&remark=冒烟提前支取" $null
Check "提前支取成功" ($w1.code -eq 200) "code=$($w1.code)"
$w1d = $w1.data
$expectEarly = [long][Math]::Round(3000000 * [decimal]$r3.earlyRate * 10 / 100 / 365)
Check "提前支取按活期计息" ([Math]::Abs([long]$w1d.paidInterestMinor - $expectEarly) -le 2) "得 $($w1d.paidInterestMinor) 期望约 $expectEarly"
Check "状态置为已支取" ($w1d.status -eq "WITHDRAWN") "status=$($w1d.status)"
$after2 = Bal $acc
Check "本金利息回活期" (($after2 - $before2) -eq (3000000 + [long]$w1d.paidInterestMinor)) "差 $($after2 - $before2)"
$again = Call Post "/api/bank/time-deposits/$($d.depositNo)/withdraw?operator=li" $null
Check "重复支取被拦" ($again.code -ne 200 -and $again.message -like "*已支取*") "msg=$($again.message)"

Write-Host "== 到期：按约定期利率结息 =="
$mOpen = (Call Post "/api/bank/time-deposits" @{ accountNo = $acc; amountMinor = 2000000; termMonths = 6; operator = "chen"; autoRenew = $false }).data
$null = Call Post "/api/bank/time-deposits/$($mOpen.depositNo)/backdate?days=200" $null
$matureRun = Call Post "/api/bank/time-deposits/mature" $null
Check "到期处理可调用" ($matureRun.code -eq 200) "处理 $($matureRun.data) 笔"
$mList = @((Invoke-RestMethod "$Base/api/bank/time-deposits?status=MATURED&limit=200").data)
$mRow = $mList | Where-Object depositNo -eq $mOpen.depositNo
Check "存单转已到期" ($null -ne $mRow) "status=$($mRow.status)"
$before3 = Bal $acc
$w2 = (Call Post "/api/bank/time-deposits/$($mOpen.depositNo)/withdraw?operator=li&remark=冒烟到期支取").data
$dueDays = ([datetime]$mOpen.maturityDate - [datetime]$mOpen.startDate).Days
$expectDue = [long][Math]::Round(2000000 * [decimal]$mOpen.annualRate * $dueDays / 100 / 365)
Check "到期按约定利率计息" ([Math]::Abs([long]$w2.paidInterestMinor - $expectDue) -le 2) "得 $($w2.paidInterestMinor) 期望约 $expectDue（$dueDays 天）"
$after3 = Bal $acc
Check "到期本息回活期" (($after3 - $before3) -eq (2000000 + [long]$w2.paidInterestMinor)) "差 $($after3 - $before3)"

Write-Host "== 自动转存 =="
$rOpen = (Call Post "/api/bank/time-deposits" @{ accountNo = $acc; amountMinor = 2000000; termMonths = 3; operator = "chen"; autoRenew = $true }).data
$null = Call Post "/api/bank/time-deposits/$($rOpen.depositNo)/backdate?days=100" $null
$null = Call Post "/api/bank/time-deposits/mature" $null
$all = @((Invoke-RestMethod "$Base/api/bank/time-deposits?limit=200").data)
$renewed = $all | Where-Object { $_.remark -like "*自动转存自 $($rOpen.depositNo)*" }
Check "生成续存单" ($null -ne $renewed) "renew=$($renewed.depositNo)"
Check "续存单为存续" ($renewed.status -eq "ACTIVE") "status=$($renewed.status)"
Check "续存本金一致" ([long]$renewed.amountMinor -eq 2000000) "amount=$($renewed.amountMinor)"
Check "原单转已到期" (($all | Where-Object depositNo -eq $rOpen.depositNo).status -eq "MATURED") "ok"

Write-Host "== 回拨校验 =="
$badDays = Call Post "/api/bank/time-deposits/$($renewed.depositNo)/backdate?days=0" $null
Check "回拨天数必须为正" ($badDays.code -ne 200) "msg=$($badDays.message)"
$noSuch = Call Post "/api/bank/time-deposits/TD-NOT-EXIST/withdraw?operator=li" $null
Check "存单不存在被拦" ($noSuch.code -ne 200 -and $noSuch.message -like "*不存在*") "msg=$($noSuch.message)"

Write-Host "== 概览与字典 =="
$sum = (Invoke-RestMethod "$Base/api/bank/time-deposits/summary").data
Check "存续笔数非负" ($sum.activeCount -ge 0) "count=$($sum.activeCount)"
Check "存续本金非负" ([long]$sum.activePrincipalMinor -ge 0) "principal=$($sum.activePrincipalMinor)"
$dicts = (Invoke-RestMethod "$Base/api/bank/meta/dicts").data
$st = @($dicts.TimeDepositStatus.items)
Check "存单状态进字典" ($st.Count -eq 3) "count=$($st.Count)"
Check "状态中文名" (($st | Where-Object { $_.code -eq "MATURED" }).label -eq "已到期") "label=$(($st | Where-Object { $_.code -eq 'MATURED' }).label)"

Write-Host ""
Write-Host ("== 汇总：PASS {0} / FAIL {1} ==" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }