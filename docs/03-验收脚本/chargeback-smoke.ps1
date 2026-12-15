# chai_bank 卡组织拒付冒烟：发起 / 接受 / 申驳 / 仲裁 / 逾额与在途拦截 / 监控
# 用法：pwsh -NoProfile -File chargeback-smoke.ps1 [-Base http://localhost:8096]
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

function Bal($no) {
  ((Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no).balanceMinor
}

function Avail($no) {
  ((Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no).availableMinor
}

$Acq = "6217000000000001"

$Login = Invoke-RestMethod "$Base/api/portal/login" -Method Post -ContentType "application/json" -Body '{"username":"admin","password":"bank123"}'
$H = @{ Authorization = "Bearer $($Login.data.token)" }

# 走 POS 渠道、金额 5000 元以内，保证授权直接批准
function NewAuth($amountMinor) {
  (Invoke-RestMethod "$Base/api/portal/cards/pre-auth" -Method Post -Headers $H -ContentType "application/json" -Body (@{
        requestId    = "SMOKE" + [DateTimeOffset]::Now.ToUnixTimeMilliseconds() + [random]::new().Next(100, 999)
        cardNo       = "4242420000000001"
        amountMinor  = $amountMinor
        currency     = "CNY"
        merchantName = "冒烟商户"
        channel      = "POS"
      } | ConvertTo-Json)).data
}

function Post($path, $body) {
  try {
    if ($body) {
      Invoke-RestMethod "$Base$path" -Method Post -ContentType "application/json" -Body $body
    } else {
      Invoke-RestMethod "$Base$path" -Method Post
    }
  } catch {
    $_.ErrorDetails.Message
  }
}

Write-Host "== 监控端点 =="
Check "health UP" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"
$metrics = (Invoke-WebRequest "$Base/actuator/prometheus").Content
Check "prometheus 出指标" ($metrics -match "jvm_memory_used_bytes") "jvm_memory_used_bytes"
Check "指标带应用标签" ($metrics -match 'application="chaibank-server"') "chaibank-server"

# 反复跑会持续做拒付出账，收单行可用头寸会被压成负数；先按需柜面入金补足，再走流程
$need = 30000 + 500000
$avail = Avail $Acq
if ($avail -lt $need) {
  $topUp = $need - $avail
  $null = Post "/api/bank/deposits" (@{
      accountNo   = $Acq
      amountMinor = $topUp
      bizType     = "DEPOSIT"
      refNo       = "TOPUP-CB-" + [DateTimeOffset]::Now.ToUnixTimeMilliseconds()
      remark      = "拒付冒烟前补头寸"
    } | ConvertTo-Json)
  Write-Host ("  [INFO] 收单行可用头寸 {0} 不足，柜面入金 {1} 分" -f $avail, $topUp) -ForegroundColor Yellow
}

Write-Host "== 准备一笔已批准授权 =="
$auth = NewAuth 30000
Check "授权批准" ($auth.result -eq "APPROVED") "$($auth.authNo) $($auth.amountMinor)"
$pool0 = Bal "6217000000000003"
$acqBal0 = Bal $Acq
$acqAvail0 = Avail $Acq

Write-Host "== 发起拒付 =="
$raise = (Post "/api/bank/cards/chargebacks" (@{
      authNo      = $auth.authNo
      amountMinor = 30000
      reasonCode  = "13.3"
      reasonText  = "持卡人否认交易"
    } | ConvertTo-Json)).data
Check "拒付状态 INITIATED" ($raise.status -eq "INITIATED") $raise.status
Check "阶段 FIRST" ($raise.stage -eq "FIRST") $raise.stage
Check "答复期限 7 天" ($raise.dueDate -eq (Get-Date).AddDays(7).ToString("yyyy-MM-dd")) $raise.dueDate
Check "报文 MAC 16 位" ($raise.mac.Length -eq 16) $raise.mac
Check "报文落库 1442" ($raise.payload -like "*1442*") "8583 域 JSON"
Check "发起不动账" ((Bal "6217000000000003") -eq $pool0) $pool0
Check "发起即冻结收单行头寸" ($raise.holdMinor -eq 30000) "hold=$($raise.holdMinor)"
Check "收单行可用头寸减少" (($acqAvail0 - (Avail $Acq)) -eq 30000) "$acqAvail0 -> $(Avail $Acq)"
Check "冻结不动账面余额" ((Bal $Acq) -eq $acqBal0) $acqBal0

Write-Host "== 拦截口径 =="
$dup = Post "/api/bank/cards/chargebacks" (@{ authNo = $auth.authNo; amountMinor = 100; reasonCode = "13.6" } | ConvertTo-Json)
Check "同授权在途拦截" ($dup -match "在途") "$dup"
$over = Post "/api/bank/cards/chargebacks" (@{ authNo = $auth.authNo; amountMinor = 40000; reasonCode = "13.6" } | ConvertTo-Json)
Check "超原授权金额拦截" ($over -match "超过原授权") "$over"
$none = Post "/api/bank/cards/chargebacks" (@{ authNo = "AUT0000000000000000"; amountMinor = 100; reasonCode = "13.6" } | ConvertTo-Json)
Check "原授权不存在拦截" ($none -match "原授权不存在") "$none"
$badCode = Post "/api/bank/cards/chargebacks" (@{ authNo = $auth.authNo; amountMinor = 100; reasonCode = "99.9" } | ConvertTo-Json)
Check "非法原因码拦截" ($badCode -match "不支持的拒付原因码") "$badCode"

Write-Host "== 收单行接受，资金回发卡行 =="
$acc = (Post "/api/bank/cards/chargebacks/$($raise.chargebackNo)/accept").data
Check "状态 ACCEPTED" ($acc.status -eq "ACCEPTED") $acc.status
Check "结算引用 settleRef" ($acc.settleRef -eq "CBK$($raise.chargebackNo)") $acc.settleRef
Check "清算资金池入账" (((Bal "6217000000000003") - $pool0) -eq 30000) "$pool0 -> $(Bal "6217000000000003")"
Check "收单行出账 300 元" (($acqBal0 - (Bal $Acq)) -eq 30000) "$acqBal0 -> $(Bal $Acq)"
Check "冻结已释放" ($acc.holdMinor -eq 0) "hold=$($acc.holdMinor)"
Check "收单行可用=拒付前可用-出账" ((Avail $Acq) -eq ($acqAvail0 - 30000)) "$acqAvail0 -> $(Avail $Acq)"
$again = Post "/api/bank/cards/chargebacks/$($raise.chargebackNo)/accept"
Check "重复接受被拦" ($again -match "不可操作|状态") "$again"

Write-Host "== 申驳 → 仲裁胜诉 =="
$auth2 = NewAuth 20000
$raise2 = (Post "/api/bank/cards/chargebacks" (@{ authNo = $auth2.authNo; amountMinor = 10000; reasonCode = "13.2" } | ConvertTo-Json)).data
$rej = (Post "/api/bank/cards/chargebacks/$($raise2.chargebackNo)/reject?reason=%E5%87%AD%E8%AF%81%E6%9C%89%E6%95%88").data
Check "申驳状态 REJECTED" ($rej.status -eq "REJECTED") $rej.status
Check "阶段转 REPRESENTMENT" ($rej.stage -eq "REPRESENTMENT") $rej.stage
Check "申驳不动账" (((Bal "6217000000000003") - $pool0) -eq 30000) "同前"
$arb = (Post "/api/bank/cards/chargebacks/$($raise2.chargebackNo)/arbitrate?issuerWin=true").data
Check "仲裁胜 ARBITRATED" ($arb.status -eq "ARBITRATED") $arb.status
Check "胜诉落账" (((Bal "6217000000000003") - $pool0) -eq 40000) "$pool0 -> $(Bal "6217000000000003")"

Write-Host "== 仲裁败诉不动账 =="
$before = Bal "6217000000000003"
$raise3 = (Post "/api/bank/cards/chargebacks" (@{ authNo = $auth2.authNo; amountMinor = 200; reasonCode = "13.7" } | ConvertTo-Json)).data
Post "/api/bank/cards/chargebacks/$($raise3.chargebackNo)/reject?reason=test" | Out-Null
$los = (Post "/api/bank/cards/chargebacks/$($raise3.chargebackNo)/arbitrate?issuerWin=false").data
Check "败诉 CLOSED" ($los.status -eq "CLOSED") $los.status
Check "败诉不动账" ((Bal "6217000000000003") -eq $before) $before

Write-Host "== 列表与过滤 =="
$list = (Invoke-RestMethod "$Base/api/bank/cards/chargebacks?status=ACCEPTED&limit=20").data
Check "按状态过滤" (@($list | Where-Object { $_.status -ne "ACCEPTED" }).Count -eq 0) "$($list.Count) 笔"
$all = (Invoke-RestMethod "$Base/api/bank/cards/chargebacks?limit=100").data
Check "列表含本次三单" (@($all | Where-Object { $_.chargebackNo -in @($raise.chargebackNo, $raise2.chargebackNo, $raise3.chargebackNo) }).Count -eq 3) "3 笔"
$detail = (Invoke-RestMethod "$Base/api/bank/cards/chargebacks/$($raise.chargebackNo)").data
Check "详情可取" ($detail.chargebackNo -eq $raise.chargebackNo) $detail.chargebackNo

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }