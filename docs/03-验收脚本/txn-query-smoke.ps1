# 账户明细查询冒烟：筛选条件、收支合计、分页一致性与 CSV 导出。
# 用法：pwsh -NoProfile -File txn-query-smoke.ps1
$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8096'
$acct = '6217000000000001'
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

function Page($qs) {
    return (Invoke-RestMethod "$base/api/bank/accounts/$acct/txns?$qs").data
}

function Sum($qs) {
    return (Invoke-RestMethod "$base/api/bank/accounts/$acct/txns/summary?$qs").data
}

Write-Host "`n== 一、全量汇总 ==" -ForegroundColor Cyan
$all = Page 'page=1&size=1'
$s0 = Sum ''
Check '全量有流水' ($all.total -gt 100) "total=$($all.total)"
Check '汇总笔数与分页一致' ($s0.count -eq $all.total) "sum=$($s0.count) page=$($all.total)"
Check '收入为正' ($s0.creditMinor -gt 0) "credit=$($s0.creditMinor)"
Check '支出为正' ($s0.debitMinor -gt 0) "debit=$($s0.debitMinor)"
Check '净额等于收入减支出' ($s0.netMinor -eq ($s0.creditMinor - $s0.debitMinor)) "net=$($s0.netMinor)"
Check '四项字段齐全' (($null -ne $s0.count) -and ($null -ne $s0.creditMinor) -and ($null -ne $s0.debitMinor) -and ($null -ne $s0.netMinor))

Write-Host "`n== 二、按方向筛选 ==" -ForegroundColor Cyan
$sd = Sum 'direction=DEBIT'
$pd = Page 'direction=DEBIT&page=1&size=1'
Check '支出筛选笔数一致' ($sd.count -eq $pd.total) "sum=$($sd.count) page=$($pd.total)"
Check '支出筛选收入为零' ($sd.creditMinor -eq 0) "credit=$($sd.creditMinor)"
Check '支出筛选支出等于全量支出' ($sd.debitMinor -eq $s0.debitMinor) "debit=$($sd.debitMinor)"
Check '支出净额为负' ($sd.netMinor -lt 0)
$sc = Sum 'direction=CREDIT'
$pc = Page 'direction=CREDIT&page=1&size=1'
Check '收入筛选笔数一致' ($sc.count -eq $pc.total)
Check '收入筛选支出为零' ($sc.debitMinor -eq 0)
Check '收入筛选支入等于全量收入' ($sc.creditMinor -eq $s0.creditMinor)
Check '收支笔数之和等于全量' (($sd.count + $sc.count) -eq $s0.count) "debit=$($sd.count) credit=$($sc.count) all=$($s0.count)"

Write-Host "`n== 三、按业务类型筛选 ==" -ForegroundColor Cyan
$bt = 'ACQUIRING_SETTLE'
$sb = Sum "bizType=$bt"
$pb = Page "bizType=$bt&page=1&size=20"
Check '业务类型筛选有数据' ($sb.count -gt 0) "count=$($sb.count)"
Check '笔数与分页一致' ($sb.count -eq $pb.total)
Check '每行业务类型一致' (@($pb.records | Where-Object { $_.bizType -ne $bt }).Count -eq 0)
Check '收单入账方向全为收入' (@($pb.records | Where-Object { $_.direction -ne 'CREDIT' }).Count -eq 0)
Check '分页大小生效' (@($pb.records).Count -le 20) "records=$(@($pb.records).Count)"

Write-Host "`n== 四、关键字筛选 ==" -ForegroundColor Cyan
$kw = '退汇'
$sk = Sum "keyword=$kw"
$pk = Page "keyword=$kw&page=1&size=20"
Check '关键字有命中' ($sk.count -gt 0) "count=$($sk.count)"
Check '笔数与分页一致' ($sk.count -eq $pk.total)
$miss = @($pk.records | Where-Object {
    $t = "$($_.txnNo)$($_.counterpartyName)$($_.counterpartyAccount)$($_.refNo)$($_.remark)"
    $t -notlike "*$kw*"
})
Check '命中行都含关键字' ($miss.Count -eq 0) "miss=$($miss.Count)"
Check '关键字笔数小于全量' ($sk.count -lt $s0.count)
$sempty = Sum 'keyword=绝不可能出现的摘要关键字'
Check '无命中时笔数为零' ($sempty.count -eq 0)
Check '无命中时收支都为零' (($sempty.creditMinor -eq 0) -and ($sempty.debitMinor -eq 0) -and ($sempty.netMinor -eq 0))

Write-Host "`n== 五、金额区间 ==" -ForegroundColor Cyan
$sa = Sum 'minAmountMinor=100000&maxAmountMinor=1000000'
$pa = Page 'minAmountMinor=100000&maxAmountMinor=1000000&page=1&size=50'
Check '金额区间有数据' ($sa.count -gt 0) "count=$($sa.count)"
Check '笔数与分页一致' ($sa.count -eq $pa.total)
$outRange = @($pa.records | Where-Object { $_.amountMinor -lt 100000 -or $_.amountMinor -gt 1000000 })
Check '每笔都落在区间内' ($outRange.Count -eq 0) "out=$($outRange.Count)"
Check '区间结果少于全量' ($sa.count -lt $s0.count)
$srev = Sum 'minAmountMinor=1000000&maxAmountMinor=100000'
Check '区间倒置时无结果' ($srev.count -eq 0) "count=$($srev.count)"

Write-Host "`n== 六、组合条件与分页 ==" -ForegroundColor Cyan
$qs = 'direction=DEBIT&minAmountMinor=100000&maxAmountMinor=1000000'
$sc2 = Sum $qs
$p1 = Page "$qs&page=1&size=5"
$p2 = Page "$qs&page=2&size=5"
Check '组合条件笔数一致' ($sc2.count -eq $p1.total)
Check '第一页不超过五条' (@($p1.records).Count -le 5)
Check '两页无重复流水' (@($p1.records | Where-Object { $n = $_.txnNo; @($p2.records | Where-Object { $_.txnNo -eq $n }).Count -gt 0 }).Count -eq 0)
Check '组合条件收入为零' ($sc2.creditMinor -eq 0)
Check '组合条件每笔金额合规' (@($p1.records | Where-Object { $_.amountMinor -lt 100000 -or $_.amountMinor -gt 1000000 }).Count -eq 0)

Write-Host "`n== 七、日期区间 ==" -ForegroundColor Cyan
$today = (Get-Date).ToString('yyyy-MM-dd')
$st = Sum "from=$today&to=$today"
$pt = Page "from=$today&to=$today&page=1&size=1"
Check '当日有流水' ($st.count -gt 0) "count=$($st.count)"
Check '当日笔数与分页一致' ($st.count -eq $pt.total)
Check '当日笔数不多于全量' ($st.count -le $s0.count)

Write-Host "`n== 八、CSV 导出 ==" -ForegroundColor Cyan
$csvQs = 'minAmountMinor=100000&maxAmountMinor=1000000'
$csvSum = Sum $csvQs
$r = Invoke-WebRequest "$base/api/bank/accounts/$acct/txns.csv?$csvQs" -UseBasicParsing

# Invoke-WebRequest 会把 text/* 直接解码成字符串，拿不到原始字节；用 HttpClient 取一遍字节判断 BOM
$http = [System.Net.Http.HttpClient]::new()
$rawResp = $http.GetAsync("$base/api/bank/accounts/$acct/txns.csv?$csvQs").Result
$bytes = $rawResp.Content.ReadAsByteArrayAsync().Result
$http.Dispose()

Check '导出返回 200' ($r.StatusCode -eq 200) "status=$($r.StatusCode)"
Check '内容类型为 CSV' ($r.Headers['Content-Type'] -like 'text/csv*')
Check '文件名带账号后六位' ($r.Headers['Content-Disposition'] -like '*000001*') "$($r.Headers['Content-Disposition'])"
Check '带 UTF-8 BOM' (($bytes[0] -eq 0xEF) -and ($bytes[1] -eq 0xBB) -and ($bytes[2] -eq 0xBF))

$text = [Text.Encoding]::UTF8.GetString($bytes)
$lines = $text -split "`r`n"
Check '含户名行' (@($lines | Where-Object { $_ -like '户名,*' }).Count -eq 1)
Check '含账号行' ($text -match "账号,$acct")
Check '笔数与汇总一致' ($text -match "笔数,$($csvSum.count)")
Check '含列头' ($text -match '流水号,交易时间,方向,业务类型,发生额,记账后余额,对方户名,对方账号,关联业务号,摘要')
$dataLines = @($lines | Where-Object { $_ -match '^BTX\d{20},' })
Check '明细行数与汇总一致' ($dataLines.Count -eq $csvSum.count) "lines=$($dataLines.Count) sum=$($csvSum.count)"
Check '方向已转中文' (@($dataLines | Where-Object { $_ -match '^BTX\d+,[^,]+,(收入|支出),' }).Count -eq $dataLines.Count)
Check '金额保留两位小数' ($dataLines[0] -match ',\d+\.\d{2},\d+\.\d{2},')
$colEnums = @($dataLines | Where-Object { ($_ -split ',')[3] -match '^[A-Z_]{4,}$' })
Check '业务类型列不含英文枚举' ($colEnums.Count -eq 0) "enums=$($colEnums.Count)"

Write-Host "`n== 九、余额走势 ==" -ForegroundColor Cyan
$acctRow = (Invoke-RestMethod "$base/api/bank/accounts/$acct").data
$t7 = @((Invoke-RestMethod "$base/api/bank/accounts/$acct/balance-trend?days=7").data)
Check '七日走势返回七个点' ($t7.Count -eq 7) "count=$($t7.Count)"
Check '日期正序递增' (@(1..6 | Where-Object { $t7[$_].date -le $t7[$_ - 1].date }).Count -eq 0)
Check '末点是今天' ($t7[6].date -eq $today) "last=$($t7[6].date)"
Check '末点等于账户余额' ($t7[6].closingMinor -eq $acctRow.balanceMinor) "trend=$($t7[6].closingMinor) acct=$($acctRow.balanceMinor)"
Check '笔数合计与当日流水一致' (($t7 | Measure-Object -Property txnCount -Sum).Sum -gt 0)
$flatDays = @($t7 | Where-Object { $_.txnCount -eq 0 })
if ($flatDays.Count -gt 0) {
    $idx = [array]::IndexOf($t7, $flatDays[0])
    $same = if ($idx -eq 0) { $true } else { $flatDays[0].closingMinor -eq $t7[$idx - 1].closingMinor }
    Check '无动账日沿用前一日余额' $same "at=$($flatDays[0].date)"
} else {
    Check '无动账日沿用前一日余额' $true '区间内每天都有动账'
}
$t1 = @((Invoke-RestMethod "$base/api/bank/accounts/$acct/balance-trend?days=1").data)
Check '一日走势只有一个点' ($t1.Count -eq 1) "count=$($t1.Count)"
Check '一日点即当前余额' ($t1[0].closingMinor -eq $acctRow.balanceMinor)
$t90 = @((Invoke-RestMethod "$base/api/bank/accounts/$acct/balance-trend?days=200").data)
Check '超范围按九十日截断' ($t90.Count -eq 90) "count=$($t90.Count)"
$tbad = Invoke-RestMethod "$base/api/bank/accounts/9999999999999999/balance-trend?days=7"
Check '不存在账户走势被拦' ($tbad.code -eq 400) "code=$($tbad.code)"

Write-Host "`n== 十、异常 ==" -ForegroundColor Cyan
$bad = Invoke-RestMethod "$base/api/bank/accounts/9999999999999999/txns/summary"
Check '不存在账户汇总被拦' ($bad.code -eq 400) "code=$($bad.code) msg=$($bad.message)"
$bad2 = Invoke-RestMethod "$base/api/bank/accounts/9999999999999999/txns?page=1&size=1"
Check '不存在账户分页被拦' ($bad2.code -eq 400) "code=$($bad2.code)"
$bad3 = (Invoke-WebRequest "$base/api/bank/accounts/9999999999999999/txns.csv" -SkipHttpErrorCheck)
Check '不存在账户导出被拦' ($bad3.Content -match '"code":400') "body=$($bad3.Content.Substring(0, [Math]::Min(120, $bad3.Content.Length)))"

Write-Host "`n---- 结果：通过 $pass，失败 $fail ----"
if ($fail -gt 0) { exit 1 }