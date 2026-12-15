# chai_bank 冒烟：卡组织字典 / 差错冲正 / 多币种清算汇总
# 用法：pwsh -NoProfile -File dictionary-reversal-report.ps1 [-Base http://localhost:8096]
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

Write-Host "== 1. ISO 8583 域字典" -ForegroundColor Cyan
$All = Get2 "/api/bank/network/fields"
$Sum = Get2 "/api/bank/network/fields/summary"
Check "域字典-可读取" (@($All).Count -gt 30) (@($All).Count.ToString() + " 个域")
Check "域字典-含域 2 主账号" (@($All | Where-Object fieldNo -eq 2).Count -eq 1) (($All | Where-Object fieldNo -eq 2).fieldName)
Check "域字典-含域 128 MAC" (@($All | Where-Object fieldNo -eq 128).Count -eq 1) (($All | Where-Object fieldNo -eq 128).fieldName)
$Req = @($All | Where-Object { $_.requiredFlag -eq 1 }).Count
Check "域字典-必填数与汇总一致" ($Req -eq $Sum.required) ("必填 " + $Req)
Check "域字典-汇总总数一致" ($Sum.total -eq @($All).Count) ("汇总 " + $Sum.total)
Check "域字典-最大域号" ($Sum.maxFieldNo -eq 128) ("最大 " + $Sum.maxFieldNo)
$Net = Get2 "/api/bank/network/fields?scope=NETMGMT"
$OffScope = @($Net | Where-Object { $_.usageScope -ne "ALL" -and $_.usageScope -ne "NETMGMT" })
Check "域字典-按场景过滤" ($OffScope.Count -eq 0 -and @($Net).Count -lt @($All).Count) (@($Net).Count.ToString() + " 个域属于网管")

Write-Host "== 2. 拒付原因码字典" -ForegroundColor Cyan
$Up = Get2 "/api/bank/cards/chargebacks/reasons?brand=UNIONPAY"
$Vi = Get2 "/api/bank/cards/chargebacks/reasons?brand=VISA"
$AllReason = Get2 "/api/bank/cards/chargebacks/reasons"
Check "原因码-银联有字典" (@($Up).Count -ge 10) (@($Up).Count.ToString() + " 条")
Check "原因码-含 13.1" (@($Up | Where-Object code -eq "13.1").Count -eq 1) (($Up | Where-Object code -eq "13.1").name)
Check "原因码-VISA 有字典" (@($Vi).Count -ge 10) (@($Vi).Count.ToString() + " 条")
Check "原因码-VISA 含 10.1" (@($Vi | Where-Object code -eq "10.1").Count -eq 1) (($Vi | Where-Object code -eq "10.1").name)
Check "原因码-答复时限都有值" (@($AllReason | Where-Object { $_.dueDays -le 0 }).Count -eq 0) ("默认 " + ($AllReason | Select-Object -First 1).dueDays + " 天")
Check "原因码-12.6 不可申驳" (($Up | Where-Object code -eq "12.6").representable -eq 0) "representable=0"
Check "原因码-缺品牌返回全量" (@($AllReason).Count -eq (@($Up).Count + @($Vi).Count)) (@($AllReason).Count.ToString() + " 条")
$Dup = @($AllReason | Group-Object { $_.brand + "|" + $_.code } | Where-Object Count -gt 1)
Check "原因码-品牌加码不重复" ($Dup.Count -eq 0) ("重复 " + $Dup.Count)

Write-Host "== 3. 差错冲正（红字）" -ForegroundColor Cyan
$Acc = "6217000000000001"
$Before = Get2 "/api/bank/accounts/$Acc"
$Page = Get2 "/api/portal/accounts/$Acc/txns?page=1&size=50"
# 原流水冲正后仍留在账上，所以要先排除「已经有红字流水指向它」的那些
$Reversed = @($Page.records | Where-Object { $_.bizType -eq "REVERSAL" } | ForEach-Object { $_.refNo })
$Txn = @($Page.records | Where-Object {
    $_.direction -eq "CREDIT" -and $_.bizType -ne "REVERSAL" -and $Reversed -notcontains $_.txnNo
  })[0]
Check "冲正-找到可冲流水" ($null -ne $Txn) ($Txn.txnNo + " " + $Txn.amountMinor)
if ($null -eq $Txn) { throw "近 50 笔流水已全部冲正，先跑几笔入账再测" }

$Rev = (Post2 ("/api/portal/txns/" + $Txn.txnNo + "/reverse?reason=" + [uri]::EscapeDataString("清算差错冲正")) $null).data
Check "冲正-生成红字流水" ($null -ne $Rev.txnNo -and $Rev.txnNo -ne $Txn.txnNo) $Rev.txnNo
Check "冲正-方向相反" ($Rev.direction -eq "DEBIT") ($Txn.direction + " -> " + $Rev.direction)
Check "冲正-金额相同" ($Rev.amountMinor -eq $Txn.amountMinor) ($Rev.amountMinor.ToString())
Check "冲正-业务类型为 REVERSAL" ($Rev.bizType -eq "REVERSAL") $Rev.bizType
Check "冲正-带原因" ($Rev.remark -like "*清算差错冲正*") $Rev.remark

$After = Get2 "/api/bank/accounts/$Acc"
Check "冲正-余额扣回" (($After.balanceMinor) -eq ($Before.balanceMinor - $Txn.amountMinor)) ("差额 " + (($After.balanceMinor) - ($Before.balanceMinor)))
Check "冲正-关联原流水" ($Rev.refNo -eq $Txn.txnNo) $Rev.refNo

$Again = Post2 ("/api/portal/txns/" + $Txn.txnNo + "/reverse") $null
Check "冲正-重复冲正被拦" ($Again -match "已冲正") "$Again"
$RevAgain = Post2 ("/api/portal/txns/" + $Rev.txnNo + "/reverse") $null
Check "冲正-红字流水不能再冲" ($RevAgain -match "不能再冲正") "$RevAgain"

$null = Post2 "/api/portal/ledger/post" $null
$Entries = Get2 ("/api/portal/ledger/entries?accountNo=" + $Acc + "&limit=50")
$Red = @($Entries | Where-Object { $_.txnNo -eq $Rev.txnNo })
Check "冲正-生成红字分录" ($Red.Count -eq 2) ("分录 " + $Red.Count + " 条")
$Totals = Get2 "/api/portal/ledger/totals"
Check "冲正-试算仍平衡" ($Totals.creditTotal -eq $Totals.debitTotal) ($Totals.creditTotal.ToString() + " = " + $Totals.debitTotal)

Write-Host "== 4. 多币种清算汇总" -ForegroundColor Cyan
$Report = Get2 "/api/bank/clearing/report/currencies"
Check "汇总-有币种行" (@($Report).Count -ge 1) (@($Report).Count.ToString() + " 个币种")
$Cny = @($Report | Where-Object currency -eq "CNY")[0]
Check "汇总-含人民币行" ($null -ne $Cny) ("CNY " + $Cny.total + " 笔")
Check "汇总-笔数自洽" (($Cny.cleared + $Cny.pending + $Cny.rejected) -eq $Cny.total) ($Cny.cleared.ToString() + "+" + $Cny.pending + "+" + $Cny.rejected + "=" + $Cny.total)
Check "汇总-金额自洽" (($Cny.clearedMinor + $Cny.pendingMinor + $Cny.rejectedMinor) -eq $Cny.totalMinor) ($Cny.totalMinor.ToString())
Check "汇总-已清算有金额" ($Cny.clearedMinor -gt 0) ($Cny.clearedMinor.ToString())
$Day = (Get-Date).ToString("yyyy-MM-dd")
$Today = Get2 ("/api/bank/clearing/report/currencies?bizDate=" + $Day)
Check "汇总-指定日期可用" (@($Today).Count -ge 1) ($Day + " " + @($Today).Count + " 个币种")

Write-Host ""
Write-Host ("合计 通过 {0} / 失败 {1}" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }