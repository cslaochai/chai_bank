# 对账单打印冒烟：页面字段、金额自洽、明细行数与单头一致、空日与异常。
# 用法：pwsh -NoProfile -File statement-print-smoke.ps1
$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8096'
$pass = 0
$fail = 0

function Check($name, $ok, $detail = '') {
    if ($ok) {
        $script:pass++
        Write-Host "  [OK]   $name" -ForegroundColor Green
    } else {
        $script:fail++
        Write-Host "  [FAIL] $name  $detail" -ForegroundColor Red
    }
}

function GetHtml($url) {
    $r = Invoke-WebRequest $url -SkipHttpErrorCheck
    return $r.Content
}

$login = Invoke-RestMethod "$base/api/portal/login" -Method Post -ContentType 'application/json' -Body '{"username":"admin","password":"bank123"}'
$headers = @{ Authorization = "Bearer $($login.data.token)" }

Write-Host "`n== 一、取一张已有对账单 ==" -ForegroundColor Cyan
$list = Invoke-RestMethod "$base/api/bank/statements?accountNo=6217000000000001&limit=10" -Headers $headers
$stmt = @($list.data) | Where-Object { $_.txnCount -gt 0 } | Select-Object -First 1
Check '存在有交易的对账单' ($null -ne $stmt)

# 先按同一日期重算，让单头与流水对齐，再验打印页
$regen = (Invoke-WebRequest "$base/api/bank/statements/generate?accountNo=$($stmt.accountNo)&date=$($stmt.statementDate)" -Method Post -Headers $headers -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '对账单可按同一日期重算' ($regen.code -eq 200) "code=$($regen.code)"
$stmt = $regen.data

$html = GetHtml "$base/api/bank/statements/$($stmt.statementNo)/print"
Check '打印页可打开' ($html.Length -gt 1000) "len=$($html.Length)"
Check '含标题' ($html -match '账 户 对 账 单')
Check '含对账单号' ($html -match "对账单号：$($stmt.statementNo)")
Check '含户名' ($html -match '<th>户名</th><td>[^<]+</td>')
Check '含账号' ($html -match "<th>账号</th><td>$($stmt.accountNo)</td>")
Check '含对账日' ($html -match "<th>对账日</th><td>$($stmt.statementDate)</td>")
Check '含笔数' ($html -match "<th>笔数</th><td>$($stmt.txnCount)</td>")
Check '含明细表头' ($html -match '<th>记账后余额</th>')
Check '含 A4 横向打印样式' ($html -match 'A4 landscape')
Check '含打印按钮' ($html -match 'window\.print\(\)')
Check '含制单与打印时间' (($html -match '制单：系统自动') -and ($html -match '打印时间：\d{4}-\d{2}-\d{2}'))
Check '单头与流水一致时无过期提示' (-not ($html -match '本页四项金额与明细已按打印时流水重算'))

Write-Host "`n== 二、金额自洽 ==" -ForegroundColor Cyan
$opening = [regex]::Match($html, '期初余额 <b>([-\d.]+)</b>').Groups[1].Value
$credit = [regex]::Match($html, '收入合计 <b class="in">([-\d.]+)</b>').Groups[1].Value
$debit = [regex]::Match($html, '支出合计 <b class="out">([-\d.]+)</b>').Groups[1].Value
$closing = [regex]::Match($html, '期末余额 <b>([-\d.]+)</b>').Groups[1].Value
Check '四项金额都能取到' (($opening -ne '') -and ($credit -ne '') -and ($debit -ne '') -and ($closing -ne '')) "$opening/$credit/$debit/$closing"
$calc = [decimal]$opening + [decimal]$credit - [decimal]$debit
Check "期初+收入-支出=期末（$calc）" ($calc -eq [decimal]$closing) "期末 $closing"
Check '期初与单头一致' ([long]([decimal]$opening * 100) -eq [long]$stmt.openingMinor) "单头 $($stmt.openingMinor)"
Check '期末与单头一致' ([long]([decimal]$closing * 100) -eq [long]$stmt.closingMinor) "单头 $($stmt.closingMinor)"
Check '收入与单头一致' ([long]([decimal]$credit * 100) -eq [long]$stmt.creditMinor) "单头 $($stmt.creditMinor)"
Check '支出与单头一致' ([long]([decimal]$debit * 100) -eq [long]$stmt.debitMinor) "单头 $($stmt.debitMinor)"

Write-Host "`n== 三、明细行数 ==" -ForegroundColor Cyan
$rowCount = ([regex]::Matches($html, '<tr><td class="num">\d+</td>')).Count
Check "明细行数等于单头笔数（$rowCount）" ($rowCount -eq $stmt.txnCount) "单头 $($stmt.txnCount)"
$firstRow = [regex]::Match($html, '<tr><td class="num">1</td><td>([^<]+)</td><td>(收入|支出)</td><td class="num (in|out)">([+-][\d.]+)</td>')
Check '首行结构完整' $firstRow.Success
Check '方向与符号一致' (($firstRow.Groups[2].Value -eq '收入' -and $firstRow.Groups[4].Value.StartsWith('+')) -or ($firstRow.Groups[2].Value -eq '支出' -and $firstRow.Groups[4].Value.StartsWith('-')))

Write-Host "`n== 四点五、单头过期提示 ==" -ForegroundColor Cyan
$dep = Invoke-WebRequest "$base/api/bank/deposits" -Method Post -ContentType 'application/json' -SkipHttpErrorCheck -Body (@{
    accountNo = '6217000000000001'; amountMinor = 100; currency = 'CNY'
    refNo = "STMTSTALE$([DateTime]::Now.ToString('HHmmss'))"; bizType = 'DEPOSIT'
    counterpartyName = '对账单校验入金'; remark = '打印过期校验'
} | ConvertTo-Json)
$depJson = $dep.Content | ConvertFrom-Json
Check '入金一笔用于造过期' ($depJson.code -eq 200) "code=$($depJson.code) msg=$($depJson.message)"
$staleHtml = GetHtml "$base/api/bank/statements/$($stmt.statementNo)/print"
Check '有新增流水时出现过期提示' ($staleHtml -match '本页四项金额与明细已按打印时流水重算')
$staleRows = ([regex]::Matches($staleHtml, '<tr><td class="num">\d+</td>')).Count
Check "过期后笔数随之增加（$staleRows）" ($staleRows -eq $stmt.txnCount + 1) "原 $($stmt.txnCount)"
$staleOpen = [regex]::Match($staleHtml, '期初余额 <b>([-\d.]+)</b>').Groups[1].Value
$staleIn = [regex]::Match($staleHtml, '收入合计 <b class="in">([-\d.]+)</b>').Groups[1].Value
$staleOut = [regex]::Match($staleHtml, '支出合计 <b class="out">([-\d.]+)</b>').Groups[1].Value
$staleClose = [regex]::Match($staleHtml, '期末余额 <b>([-\d.]+)</b>').Groups[1].Value
Check '过期页金额仍自洽' (([decimal]$staleOpen + [decimal]$staleIn - [decimal]$staleOut) -eq [decimal]$staleClose) "$staleOpen+$staleIn-$staleOut=$staleClose"
Check '过期后收入增加一元' ([long]([decimal]$staleIn * 100) -eq [long]$stmt.creditMinor + 100) "原 $($stmt.creditMinor)"

Write-Host "`n== 四、空日与异常 ==" -ForegroundColor Cyan
$emptyDay = '2026-01-05'
$gen = Invoke-WebRequest "$base/api/bank/statements/generate?accountNo=6217000000000001&date=$emptyDay" -Method Post -Headers $headers -SkipHttpErrorCheck
$genJson = $gen.Content | ConvertFrom-Json
Check '空日可生成对账单' ($genJson.code -eq 200) "code=$($genJson.code)"
if ($genJson.code -eq 200) {
    $emptyNo = $genJson.data.statementNo
    Check '空日笔数为零' ($genJson.data.txnCount -eq 0) "count=$($genJson.data.txnCount)"
    $emptyHtml = GetHtml "$base/api/bank/statements/$emptyNo/print"
    Check '空日打印提示无交易' ($emptyHtml -match '当日无交易')
    Check '空日明细表仍在' ($emptyHtml -match '<th>记账后余额</th>')
}

$bad = Invoke-WebRequest "$base/api/bank/statements/NOT_EXIST_01/print" -SkipHttpErrorCheck
$badJson = $bad.Content | ConvertFrom-Json
Check '不存在的对账单报错' ($badJson.code -eq 400) "code=$($badJson.code)"
Check '错误信息含单号' ($badJson.message -match 'NOT_EXIST_01') "msg=$($badJson.message)"

Write-Host "`n== 五、CSV 仍可用 ==" -ForegroundColor Cyan
$csv = Invoke-WebRequest "$base/api/bank/statements/$($stmt.statementNo)/csv" -SkipHttpErrorCheck
Check 'CSV 可下载' ($csv.StatusCode -eq 200)
Check 'CSV 带表头' ($csv.Content -match '流水号,发生时间,方向')

Write-Host "`n---- 结果：通过 $pass，失败 $fail ----" -ForegroundColor Yellow
if ($fail -gt 0) { exit 1 }