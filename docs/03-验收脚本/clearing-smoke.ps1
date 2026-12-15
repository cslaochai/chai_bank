# chai_bank 跨境清算与轧差冒烟：成员机构 / pacs.008 / pacs.002 / camt.056 / 多边净额
# 用法：pwsh -NoProfile -File clearing-smoke.ps1 [-Base http://localhost:8096]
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
$health = Invoke-RestMethod "$Base/actuator/health"
Check "actuator" ($health.status -eq "UP") $health.status

Write-Host "== 成员机构 =="
$ps = (Invoke-RestMethod "$Base/api/bank/clearing/participants").data
Check "成员数" ($ps.Count -ge 6) "$($ps.Count) 家"
Check "含 ChaiPay" (($ps | Where-Object participantNo -eq "PAY_CP01").Count -eq 1) "PAY_CP01"

Write-Host "== pacs.008 客户汇款 =="
function Bal($no) {
  ((Invoke-RestMethod "$Base/api/bank/accounts").data | Where-Object accountNo -eq $no).balanceMinor
}
$payer0 = Bal "6217000000000001"
$payee0 = Bal "6217000000000003"
$body = @{
  senderNo        = "PAY_CP01"
  receiverNo      = "CHAI_CN"
  amountMinor     = 123456
  currency        = "CNY"
  debtorName      = "深圳市跨境电子商务有限公司"
  debtorAccount   = "6222000000000001"
  creditorName    = "ChaiBank 境内法人"
  creditorAccount = "6217000000000003"
  remark          = "冒烟：跨境货款"
} | ConvertTo-Json
$send = (Invoke-RestMethod "$Base/api/bank/clearing/messages" -Method Post -ContentType "application/json" -Body $body).data
Check "受理状态 ACSC" ($send.message.status -eq "ACSC") $send.message.status
Check "报文类型 pacs.008" ($send.message.msgType -eq "pacs.008") $send.message.msgType
Check "报文含 MsgId" ($send.payloadXml -like "*pacs.008.001.08*") "ISO 20022 XML"
Check "MAC 16 位" ($send.mac.Length -eq 16) $send.mac
Check "回执 pacs.002" ($send.ack.msgType -eq "pacs.002" -and $send.ack.status -eq "ACSC") $send.ack.msgId

Write-Host "== 清算落账（付款腿扣、收款腿入）=="
$payer1 = Bal "6217000000000001"
$payee1 = Bal "6217000000000003"
Check "付款账户扣账" (($payer0 - $payer1) -eq 123456) "$payer0 -> $payer1"
Check "收款账户入账" (($payee1 - $payee0) -eq 123456) "$payee0 -> $payee1"

Write-Host "== 额度不足进排队 =="
$poor = @{
  senderNo = "PAY_CP01"; receiverNo = "CHAI_CN"; amountMinor = 900000000000000; currency = "CNY"
  debtorName = "超额"; debtorAccount = "6222000000000001"; creditorName = "收款人"; creditorAccount = "6217000000000003"
} | ConvertTo-Json
$am = (Invoke-RestMethod "$Base/api/bank/clearing/messages" -Method Post -ContentType "application/json" -Body $poor).data
Check "报文挂起 PDNG" ($am.message.status -eq "PDNG") $am.message.rejectReason
Check "回执 PDNG" ($am.ack.status -eq "PDNG") $am.ack.status
Check "余额未动" ((Bal "6217000000000001") -eq $payer1) "PAY_CP01"
$queued = (Invoke-RestMethod "$Base/api/bank/clearing/queue?limit=50").data
Check "进入清算队列" (@($queued | Where-Object { $_.msgId -eq $am.message.msgId -and $_.status -eq "QUEUED" }).Count -eq 1) "queue"
$x = (Invoke-RestMethod "$Base/api/bank/clearing/queue/release" -Method Post).data
Check "额度仍不足未放行" ((Invoke-RestMethod "$Base/api/bank/clearing/messages/$($am.message.msgId)").data.status -eq "PDNG") "release=$x"

Write-Host "== 拒绝路径（收款账号 999 结尾）=="
$bad1 = @{
  senderNo = "PAY_CP01"; receiverNo = "CHAI_CN"; amountMinor = 5000; currency = "CNY"
  debtorName = "测试"; debtorAccount = "6222000000000001"; creditorName = "账户异常"; creditorAccount = "6222999999"
} | ConvertTo-Json
$rj = (Invoke-RestMethod "$Base/api/bank/clearing/messages" -Method Post -ContentType "application/json" -Body $bad1).data
Check "拒绝状态 RJCT" ($rj.message.status -eq "RJCT") $rj.message.rejectCode

Write-Host "== camt.056 退汇 =="
$ret = (Invoke-RestMethod "$Base/api/bank/clearing/messages/$($send.message.msgId)/return?reasonCode=AC04" -Method Post).data
Check "退汇报文 camt.056" ($ret.msgType -eq "camt.056") $ret.msgId
$after = (Invoke-RestMethod "$Base/api/bank/clearing/messages/$($send.message.msgId)").data
Check "原报文转 RJCT" ($after.status -eq "RJCT") $after.rejectReason
Check "退汇回到付款账户" ((Bal "6217000000000001") -eq $payer0) "PAY_CP01 复原"
Check "退汇扣回收款账户" ((Bal "6217000000000003") -eq $payee0) "CHAI_CN 复原"
$rel = (Invoke-RestMethod "$Base/api/bank/clearing/messages/$($ret.msgId)/related").data
Check "回调查结果 camt.029" (@($rel | Where-Object { $_.msgType -eq "camt.029" -and $_.status -eq "ACSC" }).Count -eq 1) "related"

Write-Host "== 多边净额轧差 =="
# 轧差只认当日 ACSC 报文：先补一笔不被退汇的汇款，作为轧差标的
$keep = @{
  senderNo = "PAY_CP01"; receiverNo = "CHAI_CN"; amountMinor = 50000; currency = "CNY"
  debtorName = "轧差测试"; debtorAccount = "6222000000000001"; creditorName = "ChaiBank 境内法人"; creditorAccount = "6217000000000003"
} | ConvertTo-Json
$keepVo = (Invoke-RestMethod "$Base/api/bank/clearing/messages" -Method Post -ContentType "application/json" -Body $keep).data
Check "轧差标的 ACSC" ($keepVo.message.status -eq "ACSC") $keepVo.message.msgId
$run = (Invoke-RestMethod "$Base/api/bank/netting/run?currency=CNY" -Method Post).data
Check "轧差平衡" ($run.balanced -eq $true -and $run.netSum -eq 0) "netSum=$($run.netSum)"
Check "有成员净额" ($run.items.Count -ge 2) "$($run.items.Count) 家"
Check "贷记=借记" ($run.batch.grossCreditMinor -eq $run.batch.grossDebitMinor) "$($run.batch.grossCreditMinor)"
$sumNet = ($run.items | Measure-Object -Property netMinor -Sum).Sum
Check "净额之和为零" ($sumNet -eq 0) "sum=$sumNet"
$localItems = $run.items | Where-Object { $_.settleAccountNo }
# 反复跑脚本会不断累积待结净额，付款方头寸终有不够的一天：先按需做一笔柜面入金补头寸，再验结算
$debitItems = $run.items | Where-Object { $_.netMinor -lt 0 }
foreach ($i in $debitItems) {
  $need = -1 * $i.netMinor
  $acc = (Invoke-RestMethod "$Base/api/bank/accounts/$($i.settleAccountNo)").data
  if ($acc.availableMinor -lt $need) {
    $topUp = $need - $acc.availableMinor + 100000
    $body = @{
      accountNo   = $i.settleAccountNo
      amountMinor = $topUp
      bizType     = "DEPOSIT"
      refNo       = "TOPUP-" + $run.batch.batchNo + "-" + $i.participantNo
      remark      = "冒烟前补头寸"
    } | ConvertTo-Json
    $null = Invoke-RestMethod "$Base/api/bank/deposits" -Method Post -ContentType "application/json" -Body $body
    Write-Host ("  [INFO] 头寸不足，柜面入金 {0} 分补足 {1}" -f $topUp, $i.participantNo) -ForegroundColor Yellow
  }
}
$beforeMap = @{}
foreach ($i in $localItems) { $beforeMap[$i.settleAccountNo] = Bal $i.settleAccountNo }
$st = (Invoke-RestMethod "$Base/api/bank/netting/batches/$($run.batch.batchNo)/settle" -Method Post).data
Check "结算置 SETTLED" ($st.status -eq "SETTLED") $st.batchNo
foreach ($i in $localItems) {
  $delta = (Bal $i.settleAccountNo) - $beforeMap[$i.settleAccountNo]
  Check "净额划拨 $($i.participantNo)" ($delta -eq $i.netMinor) "delta=$delta net=$($i.netMinor)"
}

Write-Host "== 旧域回归 =="
$echo = (Invoke-RestMethod "$Base/api/bank/network/0800" -Method Post -ContentType "application/json" -Body (@{ manageCode = "001301" } | ConvertTo-Json)).data
Check "0800 应答 00" ($echo.responseCode -eq "00" -and $echo.macValid) "MAC 通过"
$files = (Invoke-RestMethod "$Base/api/bank/settle/files?limit=5").data
Check "清算文件可查" ($null -ne $files) "VSS"

Write-Host "== 自动差错单与额度维护 =="
$returnTickets = (Invoke-RestMethod "$Base/api/bank/tickets?category=RETURN&limit=20").data
Check "退汇自动开单" (@($returnTickets | Where-Object { $_.sourceRef -like "CAMT*" }).Count -ge 1) "$(@($returnTickets).Count) 单"
$chargebackTickets = (Invoke-RestMethod "$Base/api/bank/tickets?category=CHARGEBACK&limit=20").data
Check "拒付自动开单" (@($chargebackTickets).Count -ge 1) "$(@($chargebackTickets).Count) 单"
$od = (Invoke-RestMethod "$Base/api/bank/clearing/participants/CHAI_CN/overdraft?limitMinor=50000000" -Method Post).data
Check "额度可维护" ($od.overdraftLimitMinor -eq 50000000) "$($od.overdraftLimitMinor)"
$neg = Invoke-RestMethod "$Base/api/bank/clearing/participants/CHAI_CN/overdraft?limitMinor=-100" -Method Post
Check "负额度被拦" ($neg.code -eq 400) $neg.message

Write-Host ""
Write-Host ("结果：PASS {0} / FAIL {1}" -f $ok, $bad)
if ($bad -gt 0) { exit 1 }
