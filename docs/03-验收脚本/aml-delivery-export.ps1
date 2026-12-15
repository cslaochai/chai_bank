# chai_bank 冒烟：清算文件投递回执 / 反洗钱拆分规则 / CSV 导出
# 用法：pwsh -NoProfile -File aml-delivery-export.ps1 [-Base http://localhost:8096]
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

$Login = Invoke-RestMethod "$Base/api/portal/login" -Method Post -ContentType "application/json" -Body '{"username":"admin","password":"bank123"}'
$H = @{ Authorization = "Bearer $($Login.data.token)" }

function Get2($path) { (Invoke-RestMethod "$Base$path" -Headers $H).data }
function Post2($path, $body) {
  try {
    if ($body) {
      Invoke-RestMethod "$Base$path" -Method Post -Headers $H -ContentType "application/json" -Body $body
    } else {
      Invoke-RestMethod "$Base$path" -Method Post -Headers $H
    }
  } catch {
    $_.ErrorDetails.Message
  }
}

Write-Host "== 1. 清算文件更正重出" -ForegroundColor Cyan
# 每次跑都重出一版更正文件，既验证版本机制，也保证投递从 PENDING 起步
$Before = Get2 "/api/bank/settle/files?limit=20"
$New = (Post2 "/api/bank/settle/files?orgNo=CHB-CN&currency=CNY&force=true" $null).data
Check "重出-生成新文件号" ([bool]$New.fileNo -and ($Before | Where-Object fileNo -eq $New.fileNo).Count -eq 0) $New.fileNo
Check "重出-版本号递增" ([int]$New.revision -ge 2) ("v" + $New.revision)
Check "重出-批次号带版本后缀" ($New.batchNo -like "*-R*") $New.batchNo
$Old = Get2 "/api/bank/settle/files?limit=20" | Where-Object { $_.fileNo -eq $New.fileNo -or $_.revision -lt [int]$New.revision }
$Super = Get2 "/api/bank/settle/files?limit=50" | Where-Object { $_.status -eq "SUPERSEDED" }
Check "重出-旧版置 SUPERSEDED" (@($Super).Count -gt 0) ("共 " + @($Super).Count + " 份")

Write-Host "== 2. 清算文件投递与回执" -ForegroundColor Cyan
$D = (Post2 ("/api/bank/settle/deliveries/files/" + $New.fileNo) $null).data
$File = $New
Check "投递-有可用清算文件" ([bool]$File.fileNo) ($File.fileNo + " " + $File.recordCount + " 笔")
Check "投递-登记待投" ($D.status -eq "PENDING") ($D.deliveryNo + " " + $D.status)
Check "投递-带文件名与大小" ($D.fileName -like "VSS_*" -and $D.fileSize -gt 0) ($D.fileName + " " + $D.fileSize + "B")
Check "投递-带校验值" ([bool]$D.checksum) $D.checksum

$Dup = (Post2 ("/api/bank/settle/deliveries/files/" + $File.fileNo) $null).data
Check "投递-同文件不重复登记" ($Dup.deliveryNo -eq $D.deliveryNo) $Dup.deliveryNo

$Sent = (Post2 ("/api/bank/settle/deliveries/" + $D.deliveryNo + "/send") $null).data
Check "投递-已投递" ($Sent.status -eq "SENT") ($Sent.status + " " + $Sent.sentAt)

$Again = Post2 ("/api/bank/settle/deliveries/" + $D.deliveryNo + "/send") $null
Check "投递-重复投递被拦" ($Again -match "待投或失败") "$Again"

$Fail = (Post2 ("/api/bank/settle/deliveries/" + $D.deliveryNo + "/fail?reason=" + [uri]::EscapeDataString("对端 SFTP 超时")) $null).data
Check "投递-置失败带原因" ($Fail.status -eq "FAILED" -and $Fail.remark) ($Fail.remark)

$Retry = (Post2 ("/api/bank/settle/deliveries/" + $D.deliveryNo + "/retry") $null).data
Check "投递-重投计数" ($Retry.status -eq "SENT" -and $Retry.retryCount -ge 1) ("retry=" + $Retry.retryCount)

$Ack = (Post2 ("/api/bank/settle/deliveries/" + $D.deliveryNo + "/ack") $null).data
Check "投递-对方回执" ($Ack.status -eq "ACKED" -and $Ack.ackedAt) ($Ack.ackedAt)

$AckAgain = Post2 ("/api/bank/settle/deliveries/" + $D.deliveryNo + "/ack") $null
Check "投递-重复回执被拦" ($AckAgain -match "已投递") "$AckAgain"

$Sum = Get2 "/api/bank/settle/deliveries/summary"
Check "投递-汇总有回执数" ($Sum.ACKED -ge 1) ("ACKED=" + $Sum.ACKED)

Write-Host "== 3. 反洗钱拆分规则" -ForegroundColor Cyan
# 同一付款账号当天 5 笔、每笔低于大额阈值、合计过阈值
1..5 | ForEach-Object {
  $null = Post2 "/api/bank/clearing/messages" (@{
    senderNo = "PAY_CP01"; receiverNo = "CHAI_CN"; amountMinor = 50000000; currency = "CNY"
    debtorName = "拆分冒烟"; debtorAccount = "6217000000000001"
    creditorName = "收款方"; creditorAccount = "6217000000000003"; remark = "拆分汇款冒烟 $_"
  } | ConvertTo-Json)
}
$Scan1 = (Post2 "/api/bank/clearing/aml/scan" $null).data
Check "规则-扫描可执行" ($null -ne $Scan1.created) ("本轮登记 " + $Scan1.created + " 条")

$Sus = (Get2 "/api/bank/compliance/reports?type=SUSPICIOUS&limit=100") |
  Where-Object { $_.refNo -like "AML*" } | Select-Object -First 1
Check "规则-命中生成可疑报送" ($null -ne $Sus) ($Sus.reportNo)
Check "规则-来源记拆分" ($Sus.remark -like "*疑似拆分*") $Sus.refNo
Check "规则-自动待报" ($Sus.status -eq "PENDING") $Sus.status

$Scan2 = (Post2 "/api/bank/clearing/aml/scan" $null).data
Check "规则-同账号同日不重复" ($Scan2.created -eq 0) ("第二轮登记 " + $Scan2.created)

Write-Host "== 4. CSV 导出" -ForegroundColor Cyan
$Exports = @(
  @{ path = "/api/bank/clearing/messages.csv?limit=10"; head = "报文号"; name = "清算报文" },
  @{ path = "/api/bank/export/tickets.csv?limit=10"; head = "工单号"; name = "差错工单" },
  @{ path = "/api/bank/export/reports.csv?limit=10"; head = "报送编号"; name = "监管报送" }
)
foreach ($e in $Exports) {
  $r = Invoke-WebRequest "$Base$($e.path)" -Headers $H
  $text = [System.Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray())
  Check ("导出-" + $e.name) ($r.StatusCode -eq 200 -and $text.Contains($e.head)) ("字节 " + $r.RawContentLength)
}
$CsvType = (Invoke-WebRequest "$Base/api/bank/clearing/messages.csv?limit=1" -Headers $H).Headers.'Content-Type'
Check "导出-CSV 类型" ($CsvType -match "text/csv") $CsvType

Write-Host ""
Write-Host ("合计 通过 {0} / 失败 {1}" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }