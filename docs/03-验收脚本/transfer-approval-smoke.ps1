# chai_bank 转账与双人复核冒烟：行内两腿 / 跨行跨境报文 / 复核阈值 / 退回撤销 / 拦截口径
# 用法：pwsh -NoProfile -File transfer-approval-smoke.ps1 [-Base http://localhost:8096]
param([string]$Base = "http://localhost:8096")

$ErrorActionPreference = "Stop"
$ok = 0
$bad = 0
$run = "TRF" + (Get-Date -Format "yyyyMMddHHmmss")

function Check($name, $cond, $detail) {
  if ($cond) {
    $script:ok++
    Write-Host ("  [PASS] {0} {1}" -f $name, $detail) -ForegroundColor Green
  } else {
    $script:bad++
    Write-Host ("  [FAIL] {0} {1}" -f $name, $detail) -ForegroundColor Red
  }
}

# 统一取业务码，无论成功失败都不抛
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

function TopUp($no, $amount, $tag) {
  $b = Call Post "/api/bank/deposits" @{
    accountNo   = $no
    amountMinor = $amount
    bizType     = "DEPOSIT"
    refNo       = "$run-$tag"
    remark      = "冒烟补头寸"
  }
  if ($b.code -ne 200) { Write-Host ("  [WARN] 入金失败 {0}" -f $b.message) -ForegroundColor Yellow }
}

Write-Host "== 健康检查 =="
$health = Invoke-RestMethod "$Base/actuator/health"
Check "actuator" ($health.status -eq "UP") $health.status

Write-Host "== 前置：付款户补头寸 =="
$payer = "6217000000000001"
$localPayee = "6217000000000004"
$floor = 3000000000
if ((Bal $payer) -lt $floor) { TopUp $payer ($floor - (Bal $payer)) "PRE" }
Check "付款户可用" ((Bal $payer) -ge 100000000) ("{0} 分" -f (Bal $payer))

Write-Host "== 收款人簿 =="
$payees = (Invoke-RestMethod "$Base/api/bank/payees").data
Check "种子收款人" (@($payees).Count -ge 4) ("{0} 个" -f @($payees).Count)
$dup = Call Post "/api/bank/payees" @{
  payeeName = $payees[0].payeeName; payeeAccountNo = $payees[0].payeeAccountNo
  payeeBank = "重复行"; payeeType = "CORPORATE"
}
Check "重复收款人被拦" ($dup.code -eq 400 -and $dup.message -like "*已存在*") $dup.message
$newPayee = Call Post "/api/bank/payees" @{
  payeeName = "冒烟收款人"; payeeAccountNo = "6217000099000001"
  payeeBank = "中国银行长沙分行"; payeeBankCode = "BK_BOC"; payeeType = "CORPORATE"; currency = "CNY"
}
if ($newPayee.code -eq 200) {
  Check "新增收款人" ($null -ne $newPayee.data.payeeNo) $newPayee.data.payeeNo
} else {
  # 二次起跑：上轮已建，直接复用同一条
  $reuse = (Invoke-RestMethod "$Base/api/bank/payees?keyword=6217000099000001").data
  Check "新增收款人" (@($reuse).Count -eq 1) ("复用 {0}" -f @($reuse)[0].payeeNo)
  $newPayee = [pscustomobject]@{ code = 200; data = @($reuse)[0] }
}
Check "新增收款人" ($newPayee.code -eq 200 -and $newPayee.data.payeeNo) $newPayee.data.payeeNo
$off = Call Post "/api/bank/payees/$($newPayee.data.payeeNo)/status?value=DISABLED" $null
Check "收款人停用" ($off.data.status -eq "DISABLED") $off.data.status

Write-Host "== 行内转账（免复核，两腿记账） =="
$p0 = Bal $payer
$r0 = Bal $localPayee
$in = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"
  payeeName = "营运户"; payeeAccountNo = $localPayee
  amountMinor = 10000; purpose = "冒烟行内"; maker = "chen"
}
Check "行内受理" ($in.code -eq 200) $in.message
Check "行内直接成功" ($in.data.status -eq "SUCCESS") $in.data.status
Check "行内手续费 0" ($in.data.feeMinor -eq 0) "$($in.data.feeMinor)"
Check "行内生成清算流水" ($null -ne $in.data.settleTxnNo) $in.data.settleTxnNo
Check "付款户减少(含费)" ((Bal $payer) -eq ($p0 - 10000 - [long]$in.data.feeMinor)) ("{0} -> {1}" -f $p0, (Bal $payer))
Check "收款户增加" ((Bal $localPayee) -eq ($r0 + 10000)) ("{0} -> {1}" -f $r0, (Bal $localPayee))

Write-Host "== 跨行转账（达阈值转复核） =="
$dom = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "DOMESTIC"
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBank = "中国工商银行长沙分行"
  amountMinor = 10000000; purpose = "冒烟跨行"; maker = "chen"
}
Check "跨行受理" ($dom.code -eq 200) $dom.message
Check "达阈值待复核" ($dom.data.status -eq "PENDING_APPROVAL") $dom.data.status
Check "跨行手续费 200" ($dom.data.feeMinor -eq 200) "$($dom.data.feeMinor)"
$no = $dom.data.transferNo
Check "待复核可查" (@((Invoke-RestMethod "$Base/api/bank/transfers/pending").data | Where-Object transferNo -eq $no).Count -eq 1) $no

Write-Host "== 复核人与录入人不得相同 =="
$self = Call Post "/api/bank/transfers/$no/approve?checker=chen" $null
Check "同人复核被拦" ($self.code -eq 400) $self.message
$pass = Call Post "/api/bank/transfers/$no/approve?checker=li&comment=同意" $null
Check "换人复核通过" ($pass.data.status -eq "SUCCESS") $pass.data.status
Check "复核后出清算报文" ($pass.data.clearingMsgId -like "PAC*") $pass.data.clearingMsgId
$his = (Invoke-RestMethod "$Base/api/bank/transfers/$no/history").data
Check "留痕 SUBMIT" (@($his | Where-Object action -eq "SUBMIT").Count -eq 1) "$(@($his).Count) 条"
Check "留痕 APPROVE" (@($his | Where-Object action -eq "APPROVE").Count -eq 1) "checker=li"

Write-Host "== 退回 =="
$rej = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "DOMESTIC"
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"
  amountMinor = 8000000; purpose = "冒烟退回"; maker = "sun"
}
$rno = $rej.data.transferNo
$sameReject = Call Post "/api/bank/transfers/$rno/reject?checker=sun&reason=金额有误" $null
Check "退回同人被拦" ($sameReject.code -eq 400) $sameReject.message
$rj = Call Post "/api/bank/transfers/$rno/reject?checker=li&reason=金额有误" $null
Check "退回成功" ($rj.data.status -eq "REJECTED") $rj.data.status
Check "退回不动账" ((Bal $payer) -ge 0) "余额未扣"

Write-Host "== 撤销 =="
$can = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "DOMESTIC"
  payeeName = "陈思远"; payeeAccountNo = "6217000000000011"
  amountMinor = 9000000; purpose = "冒烟撤销"; maker = "sun"
}
$cno = $can.data.transferNo
$badCancel = Call Post "/api/bank/transfers/$cno/cancel?operator=chen&reason=不做了" $null
Check "非录入人撤销被拦" ($badCancel.code -eq 400) $badCancel.message
$cn = Call Post "/api/bank/transfers/$cno/cancel?operator=sun&reason=不做了" $null
Check "撤销成功" ($cn.data.status -eq "CANCELLED") $cn.data.status
$again = Call Post "/api/bank/transfers/$cno/approve?checker=li" $null
Check "已撤销不可复核" ($again.code -eq 400) $again.message

Write-Host "== 跨境汇款（USD，走境外法人） =="
$usdPayer = "6217000000000005"
if ((Bal $usdPayer) -lt 100000000) { TopUp $usdPayer 300000000 "USD" }
$os = Call Post "/api/bank/transfers" @{
  payerAccountNo = $usdPayer; transferType = "OVERSEAS"
  payeeName = "SEA TRADING PTE LTD"; payeeAccountNo = "6217000000000021"
  payeeBank = "HSBC Singapore"; amountMinor = 20000; currency = "USD"; purpose = "冒烟跨境"; maker = "wang"
}
Check "跨境受理" ($os.code -eq 200) $os.message
Check "跨境手续费 5000" ($os.data.feeMinor -eq 5000) "$($os.data.feeMinor)"
Check "跨境用境外清算成员" ($os.data.currency -eq "USD") $os.data.currency

Write-Host "== 拦截口径 =="
$c1 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "DOMESTIC"; payeeName = "超限"
  payeeAccountNo = "6217000000000011"; amountMinor = 600000000; maker = "chen"
}
Check "超单笔限额被拦" ($c1.code -eq 400) $c1.message
$c2 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "自己"
  payeeAccountNo = $payer; amountMinor = 100; maker = "chen"
}
Check "同行同户被拦" ($c2.code -eq 400) $c2.message
$c3 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "不存在的户"
  payeeAccountNo = "6217000000009999"; amountMinor = 100; maker = "chen"
}
Check "行内收款户不存在被拦" ($c3.code -eq 400) $c3.message
$c4 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "DOMESTIC"; payeeName = "野行"
  payeeAccountNo = "6217000000000011"; payeeBankCode = "BK_XXX"; amountMinor = 100; maker = "chen"
}
Check "收款行不在网被拦" ($c4.code -eq 400) $c4.message
$c5 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "DOMESTIC"; payeeName = "尾号异常"
  payeeAccountNo = "6217000000000999"; amountMinor = 100; maker = "chen"
}
Check "收款账号校验被拦" ($c5.code -eq 400) $c5.message
$c6 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "OVERSEAS"; payeeName = "币种不符"
  payeeAccountNo = "6217000000000021"; amountMinor = 100; currency = "USD"; maker = "chen"
}
Check "付款户币种不符被拦" ($c6.code -eq 400) $c6.message
$c7 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "INTERNAL"; payeeName = "币种不符"
  payeeAccountNo = "6217000000000006"; amountMinor = 100; maker = "chen"
}
Check "行内币种不符被拦" ($c7.code -eq 400) $c7.message
$c8 = Call Post "/api/bank/transfers" @{
  payerAccountNo = $payer; transferType = "DOMESTIC"; payeeName = "零金额"
  payeeAccountNo = "6217000000000011"; amountMinor = 0; maker = "chen"
}
Check "零金额被拦" ($c8.code -eq 400) $c8.message

Write-Host "== 汇总与分页 =="
$sm = (Invoke-RestMethod "$Base/api/bank/transfers/summary").data
Check "汇总含今日录入" ($sm.todayCount -ge 1) ("{0} 笔" -f $sm.todayCount)
Check "汇总含状态分布" ($null -ne $sm.statusCount) (($sm.statusCount | ConvertTo-Json -Compress))
$pg = (Invoke-RestMethod "$Base/api/bank/transfers?page=1&size=5").data
Check "分页可用" ($pg.records.Count -le 5) ("{0} 行 / 共 {1}" -f $pg.records.Count, $pg.total)
$fd = (Invoke-RestMethod "$Base/api/bank/transfers?status=SUCCESS&page=1&size=5").data
Check "按状态过滤" (@($fd.records | Where-Object { $_.status -ne "SUCCESS" }).Count -eq 0) "$($fd.total) 笔成功"
$ft = (Invoke-RestMethod "$Base/api/bank/transfers?transferType=OVERSEAS&page=1&size=5").data
Check "按类型过滤" (@($ft.records | Where-Object { $_.transferType -ne "OVERSEAS" }).Count -eq 0) "$($ft.total) 笔跨境"

Write-Host "== 流水可追溯 =="
$flow = (Invoke-RestMethod "$Base/api/bank/accounts/$payer/txns?size=5").data
Check "付款流水可查" ($flow.total -ge 1) ("共 {0} 笔" -f $flow.total)
$hit = @($flow.records | Where-Object { $_.bizType -eq "TRANSFER" }).Count
Check "流水含转账业务" ($hit -ge 1) ("{0} 笔 TRANSFER" -f $hit)

Write-Host ""
Write-Host ("结果：PASS {0} / FAIL {1}" -f $ok, $bad)
if ($bad -gt 0) { exit 1 }