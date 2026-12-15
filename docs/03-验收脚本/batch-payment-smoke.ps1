# chai_bank 批量代发冒烟：明细解析 / 批次复核 / 逐笔执行 / 部分失败 / 回执 / 拦截
# 用法：pwsh -NoProfile -File batch-payment-smoke.ps1 [-Base http://localhost:8096]
param([string]$Base = "http://localhost:8096")

$ErrorActionPreference = "Stop"
$ok = 0
$bad = 0
$run = Get-Date -Format "HHmmss"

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

function TopUp($no, $amount, $tag) {
  $null = Call Post "/api/bank/deposits" @{
    accountNo = $no; amountMinor = $amount; bizType = "DEPOSIT"
    refNo = "BAT-$run-$tag"; remark = "批量代发冒烟补头寸"
  }
}

$payer = "6217000000000001"
$internal = "6217000000000004"

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 前置补头寸 =="
$floor = 2000000000
if ((Bal $payer) -lt $floor) { TopUp $payer ($floor - (Bal $payer)) "PRE" }
Check "付款户可用" ((Bal $payer) -ge 100000000) ("{0} 分" -f (Bal $payer))

Write-Host "== 明细解析 =="
$parsed = Call Post "/api/bank/batch-payments/parse" @{
  text = "户名,账号,开户行,金额`n张三,6217000000000011,中国工商银行长沙分行,1200.50`n李四,6217000000000019,中国工商银行长沙分行,300`n坏行,abc,某行,100`n空金额,6217000000000018,某行,0"
}
Check "解析可用" ($parsed.code -eq 200) "$(@($parsed.data).Count) 行"
$rows = @($parsed.data)
Check "跳过表头" ($rows[0].payeeName -eq "张三") $rows[0].payeeName
Check "元转分" ($rows[0].amountMinor -eq 120050) "$($rows[0].amountMinor)"
Check "账号非数字被拦" ($rows[2].valid -eq $false -and $rows[2].reason -like "*8~32*") $rows[2].reason
Check "零金额被拦" ($rows[3].valid -eq $false) $rows[3].reason
$blank = Call Post "/api/bank/batch-payments/parse" @{ text = "" }
Check "空文本返回空表" (@($blank.data).Count -eq 0) "0 行"

Write-Host "== 小额整批免复核，行内两腿 =="
$p0 = Bal $payer
$c0 = Bal $internal
$small = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; purpose = "冒烟工资"; maker = "chen"
  items = @(
    @{ payeeName = "营运户一"; payeeAccountNo = $internal; amountMinor = 10000 },
    @{ payeeName = "营运户二"; payeeAccountNo = $internal; amountMinor = 20000 }
  )
}
Check "批次受理" ($small.code -eq 200) $small.message
Check "小额直接完成" ($small.data.status -eq "DONE") $small.data.status
Check "成功两笔" ($small.data.successCount -eq 2) "$($small.data.successCount)"
Check "合计 300 元" ($small.data.totalAmountMinor -eq 30000) "$($small.data.totalAmountMinor)"
Check "付款户扣减" ((Bal $payer) -eq ($p0 - 30000)) ("{0} -> {1}" -f $p0, (Bal $payer))
Check "收款户增加" ((Bal $internal) -eq ($c0 + 30000)) ("{0} -> {1}" -f $c0, (Bal $internal))
$items = (Invoke-RestMethod "$Base/api/bank/batch-payments/$($small.data.batchNo)/items").data
Check "明细回写指令号" (@($items | Where-Object { $_.transferNo -like "TRF*" }).Count -eq 2) "$(@($items).Count) 行"

Write-Host "== 大额批次转复核 =="
$big = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYOUT"; purpose = "冒烟货款"; maker = "chen"
  items = @(@{ payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBankCode = "BK_ICBC"; amountMinor = 10000000 })
}
Check "大额待复核" ($big.data.status -eq "PENDING_APPROVAL") $big.data.status
Check "待复核可查" (@((Invoke-RestMethod "$Base/api/bank/batch-payments/pending").data | Where-Object batchNo -eq $big.data.batchNo).Count -eq 1) $big.data.batchNo
$self = Call Post "/api/bank/batch-payments/$($big.data.batchNo)/approve?checker=chen" $null
Check "同人复核被拦" ($self.code -eq 400 -and $self.message -like "*换人*") $self.message
$balanceBefore = Bal $payer
$ap = Call Post "/api/bank/batch-payments/$($big.data.batchNo)/approve?checker=li&comment=同意" $null
Check "换人复核通过" ($ap.data.status -eq "DONE") $ap.data.status
Check "复核后才动账" ((Bal $payer) -lt $balanceBefore) ("{0} -> {1}" -f $balanceBefore, (Bal $payer))
$again = Call Post "/api/bank/batch-payments/$($big.data.batchNo)/approve?checker=li" $null
Check "非待复核不可再批" ($again.code -eq 400) $again.message

Write-Host "== 部分失败：坏行不拖累好行 =="
$mix = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYOUT"; maker = "sun"
  items = @(
    @{ payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBankCode = "BK_ICBC"; amountMinor = 5000 },
    @{ payeeName = "坏户"; payeeAccountNo = "6217000000000999"; amountMinor = 5000 }
  )
}
Check "部分失败状态" ($mix.data.status -eq "PARTIAL_FAILED") $mix.data.status
Check "成功一笔" ($mix.data.successCount -eq 1) "$($mix.data.successCount)"
Check "失败一笔" ($mix.data.failCount -eq 1) "$($mix.data.failCount)"
$mixItems = (Invoke-RestMethod "$Base/api/bank/batch-payments/$($mix.data.batchNo)/items").data
Check "坏行写原因" (@($mixItems | Where-Object { $_.status -eq "FAILED" -and $_.failReason }).Count -eq 1) (@($mixItems | Where-Object status -eq "FAILED")[0].failReason)

Write-Host "== 退回与撤销 =="
$toReject = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; maker = "sun"
  items = @(@{ payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBankCode = "BK_ICBC"; amountMinor = 6000000 })
}
$noReason = Call Post "/api/bank/batch-payments/$($toReject.data.batchNo)/reject?checker=li" $null
Check "退回必须写原因" ($noReason.code -eq 400) $noReason.message
$rejected = Call Post "/api/bank/batch-payments/$($toReject.data.batchNo)/reject?checker=li&reason=名单有误" $null
Check "退回成功" ($rejected.data.status -eq "REJECTED") $rejected.data.status
Check "退回不动账" (@((Invoke-RestMethod "$Base/api/bank/batch-payments/$($toReject.data.batchNo)/items").data | Where-Object { $_.status -ne "PENDING" }).Count -eq 0) "明细全为待执行"

$toCancel = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; maker = "wang"
  items = @(@{ payeeName = "陈思远"; payeeAccountNo = "6217000000000011"; payeeBankCode = "BK_ICBC"; amountMinor = 7000000 })
}
$wrongCancel = Call Post "/api/bank/batch-payments/$($toCancel.data.batchNo)/cancel?operator=sun" $null
Check "非录入人不能撤" ($wrongCancel.code -eq 400) $wrongCancel.message
$cancelled = Call Post "/api/bank/batch-payments/$($toCancel.data.batchNo)/cancel?operator=wang&reason=不发了" $null
Check "撤销成功" ($cancelled.data.status -eq "CANCELLED") $cancelled.data.status
$cancelDone = Call Post "/api/bank/batch-payments/$($small.data.batchNo)/cancel?operator=chen" $null
Check "已执行不可撤" ($cancelDone.code -eq 400) $cancelDone.message

Write-Host "== 拦截口径 =="
$empty = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; maker = "chen"; items = @()
}
Check "空明细被拦" ($empty.code -eq 400) $empty.message
$zero = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; maker = "chen"
  items = @(@{ payeeName = "零"; payeeAccountNo = "6217000000000011"; amountMinor = 0 })
}
Check "零金额被拦" ($zero.code -eq 400) $zero.message
$over = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "PAYROLL"; maker = "chen"
  items = @(@{ payeeName = "超限"; payeeAccountNo = "6217000000000011"; amountMinor = 20000001 })
}
Check "超单笔上限被拦" ($over.code -eq 400 -and $over.message -like "*单笔上限*") $over.message
$typeErr = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = $payer; batchType = "UNKNOWN"; maker = "chen"
  items = @(@{ payeeName = "x"; payeeAccountNo = "6217000000000011"; amountMinor = 100 })
}
Check "非法批次类型被拦" ($typeErr.code -eq 400) $typeErr.message
$noAcct = Call Post "/api/bank/batch-payments" @{
  payerAccountNo = "6217000000009998"; batchType = "PAYROLL"; maker = "chen"
  items = @(@{ payeeName = "x"; payeeAccountNo = "6217000000000011"; amountMinor = 100 })
}
Check "付款户不存在被拦" ($noAcct.code -eq 400) $noAcct.message

Write-Host "== 分页 / 概览 / 回执 =="
$page = (Invoke-RestMethod "$Base/api/bank/batch-payments?page=1&size=5").data
Check "分页可用" ($page.records.Count -le 5) "共 $($page.total) 批"
$donePage = (Invoke-RestMethod "$Base/api/bank/batch-payments?status=DONE&page=1&size=5").data
Check "按状态过滤" (@($donePage.records | Where-Object { $_.status -ne "DONE" }).Count -eq 0) "$($donePage.total) 批成功"
$sum = (Invoke-RestMethod "$Base/api/bank/batch-payments/summary").data
Check "概览含今日批次" ($sum.todayBatchCount -ge 1) "$($sum.todayBatchCount) 批 / $($sum.todayItemCount) 笔"
Check "概览含状态分布" ($null -ne $sum.statusCount) (($sum.statusCount | ConvertTo-Json -Compress))
$csv = Invoke-WebRequest "$Base/api/bank/batch-payments/$($mix.data.batchNo)/receipt.csv" -UseBasicParsing
Check "回执可下载" ($csv.StatusCode -eq 200) "$($csv.RawContentLength) 字节"
$csvText = [string]$csv.Content
Check "回执含明细行" ($csvText -like "*陈思远*" -and $csvText -like "*坏户*") ("{0} 行" -f ($csvText -split "`n").Count)
Check "回执带失败原因" ($csvText -like "*已销户*") "含原因列"

Write-Host ""
Write-Host ("结果：PASS {0} / FAIL {1}" -f $ok, $bad)
if ($bad -gt 0) { exit 1 }