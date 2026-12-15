# 还款计划冒烟：三种方式的本金利息摊法、合计自洽、边界与试算参数校验。
# 用法：pwsh -NoProfile -File loan-schedule-smoke.ps1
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

function Plan($loanNo, $method) {
    $url = if ($method) { "$base/api/bank/loans/$loanNo/schedule?method=$method" } else { "$base/api/bank/loans/$loanNo/schedule" }
    $r = Invoke-WebRequest $url -SkipHttpErrorCheck
    return $r.Content | ConvertFrom-Json
}

$loans = Invoke-RestMethod "$base/api/bank/loans"
$loanList = @($loans.data)
Check '取到借据列表' ($loanList.Count -gt 0) "count=$($loanList.Count)"
$loan = $loanList | Sort-Object { $_.termMonths } -Descending | Select-Object -First 1
Check '借据带期限月数' ($loan.termMonths -ge 1) "termMonths=$($loan.termMonths)"

Write-Host "`n== 一、借据默认计划 ==" -ForegroundColor Cyan
$p = Plan $loan.loanNo $null
Check '接口返回成功' ($p.code -eq 200) "code=$($p.code)"
$d = $p.data
Check '还款方式有中文名' ([string]::IsNullOrEmpty($d.repayMethodLabel) -eq $false) "$($d.repayMethodLabel)"
Check '期数等于借据期限' ($d.installments.Count -eq $d.termMonths) "$($d.installments.Count)/$($d.termMonths)"
Check '本金与借据一致' ($d.principalMinor -eq $loan.amountMinor) "$($d.principalMinor)/$($loan.amountMinor)"

$sumPrincipal = ($d.installments | Measure-Object -Property principalMinor -Sum).Sum
$sumInterest = ($d.installments | Measure-Object -Property interestMinor -Sum).Sum
Check '各期本金合计等于本金' ($sumPrincipal -eq $d.principalMinor) "$sumPrincipal"
Check '利息合计等于各期之和' ($sumInterest -eq $d.totalInterestMinor) "$sumInterest"
Check '本息合计等于本金加利息' ($d.totalRepayMinor -eq ($d.principalMinor + $d.totalInterestMinor))
Check '末期剩余本金归零' ($d.installments[-1].remainPrincipalMinor -eq 0) "$($d.installments[-1].remainPrincipalMinor)"
Check '每期合计等于本金加利息' (@($d.installments | Where-Object { $_.totalMinor -ne ($_.principalMinor + $_.interestMinor) }).Count -eq 0)
Check '期次连续' ((($d.installments | ForEach-Object { $_.period }) -join ',') -eq ((1..$d.termMonths) -join ','))
Check '应还日逐月递增' (@(1..($d.termMonths - 1) | Where-Object { $d.installments[$_].dueDate -le $d.installments[$_ - 1].dueDate }).Count -eq 0)

Write-Host "`n== 二、等额本息 ==" -ForegroundColor Cyan
$eqi = (Plan $loan.loanNo 'EQUAL_INSTALLMENT').data
Check '方式代码正确' ($eqi.repayMethod -eq 'EQUAL_INSTALLMENT') "$($eqi.repayMethod)"
Check '中文名为等额本息' ($eqi.repayMethodLabel -eq '等额本息') "$($eqi.repayMethodLabel)"
$firstInterest = [long][Math]::Round($eqi.principalMinor * [double]$eqi.annualRate / 1200)
Check "首期利息按全额本金算（$firstInterest）" ($eqi.installments[0].interestMinor -eq $firstInterest) "实际 $($eqi.installments[0].interestMinor)"
if ($eqi.termMonths -gt 2) {
    $mid = @($eqi.installments | Select-Object -First ($eqi.termMonths - 1) | ForEach-Object { $_.totalMinor } | Select-Object -Unique)
    Check '各期合计基本相等' ($mid.Count -le 2) "distinct=$($mid.Count)"
}
Check '本金合计等于本金' ((($eqi.installments | Measure-Object -Property principalMinor -Sum).Sum) -eq $eqi.principalMinor)

Write-Host "`n== 三、等额本金 ==" -ForegroundColor Cyan
$eqp = (Plan $loan.loanNo 'EQUAL_PRINCIPAL').data
Check '方式代码正确' ($eqp.repayMethod -eq 'EQUAL_PRINCIPAL')
$principals = @($eqp.installments | Select-Object -First ($eqp.termMonths - 1) | ForEach-Object { $_.principalMinor } | Select-Object -Unique)
Check '除末期外本金均摊' ($principals.Count -eq 1) "distinct=$($principals.Count)"
Check '本金合计等于本金' ((($eqp.installments | Measure-Object -Property principalMinor -Sum).Sum) -eq $eqp.principalMinor)
Check '利息逐期递减' (@(1..($eqp.termMonths - 1) | Where-Object { $eqp.installments[$_].interestMinor -gt $eqp.installments[$_ - 1].interestMinor }).Count -eq 0)
Check '总利息不高于等额本息' ($eqp.totalInterestMinor -le $eqi.totalInterestMinor) "$($eqp.totalInterestMinor)/$($eqi.totalInterestMinor)"

Write-Host "`n== 四、按月付息到期还本 ==" -ForegroundColor Cyan
$io = (Plan $loan.loanNo 'INTEREST_ONLY').data
Check '方式代码正确' ($io.repayMethod -eq 'INTEREST_ONLY')
$before = @($io.installments | Select-Object -First ($io.termMonths - 1))
Check '前期不还本金' (@($before | Where-Object { $_.principalMinor -ne 0 }).Count -eq 0)
Check '末期一次还本' ($io.installments[-1].principalMinor -eq $io.principalMinor) "$($io.installments[-1].principalMinor)"
Check '每期利息相同' ((@($io.installments | ForEach-Object { $_.interestMinor } | Select-Object -Unique)).Count -eq 1)

Write-Host "`n== 五、状态标记 ==" -ForegroundColor Cyan
$paidCount = @($d.installments | Where-Object { $_.paid }).Count
$expectPaid = if ($loan.repaidMinor -ge $loan.amountMinor) { $d.termMonths } else { $paidCount }
Check "已结清期数与已还本金匹配（$paidCount）" ($paidCount -eq $expectPaid) "repaid=$($loan.repaidMinor)"
Check '已结清期不带逾期标记' (@($d.installments | Where-Object { $_.paid -and $_.overdue }).Count -eq 0)

Write-Host "`n== 六、试算接口 ==" -ForegroundColor Cyan
$sim = Invoke-RestMethod "$base/api/bank/loans/schedule/simulate?method=EQUAL_INSTALLMENT&principalMinor=100000000&annualRate=4.35&termMonths=12"
Check '试算成功' ($sim.code -eq 200) "code=$($sim.code)"
Check '试算期数正确' ($sim.data.installments.Count -eq 12)
Check '试算本金一致' ($sim.data.principalMinor -eq 100000000)
Check '试算月供约 85309.90 元' ([Math]::Abs($sim.data.installments[0].totalMinor - 8530990) -le 2) "实际 $($sim.data.installments[0].totalMinor)"
$simZero = Invoke-RestMethod "$base/api/bank/loans/schedule/simulate?method=EQUAL_INSTALLMENT&principalMinor=120000&annualRate=0&termMonths=12"
Check '零利率退化为本金均摊' ($simZero.data.installments[0].principalMinor -eq 10000) "$($simZero.data.installments[0].principalMinor)"
Check '零利率无利息' ($simZero.data.totalInterestMinor -eq 0)

Write-Host "`n== 七、异常 ==" -ForegroundColor Cyan
$bad1 = (Invoke-WebRequest "$base/api/bank/loans/$($loan.loanNo)/schedule?method=FOO" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '非法还款方式报错' ($bad1.code -eq 400 -and $bad1.message -match '不支持的还款方式') "$($bad1.message)"
$bad2 = (Invoke-WebRequest "$base/api/bank/loans/LN000000/schedule" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '借据不存在报错' ($bad2.code -eq 400 -and $bad2.message -match '借据不存在') "$($bad2.message)"
$bad3 = (Invoke-WebRequest "$base/api/bank/loans/schedule/simulate?method=EQUAL_INSTALLMENT&principalMinor=1000&annualRate=4&termMonths=0" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '期数为零报错' ($bad3.code -eq 400 -and $bad3.message -match '期数') "$($bad3.message)"
$bad4 = (Invoke-WebRequest "$base/api/bank/loans/schedule/simulate?method=EQUAL_INSTALLMENT&principalMinor=1000&annualRate=4&termMonths=361" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '期数超上限报错' ($bad4.code -eq 400) "$($bad4.message)"
$bad5 = (Invoke-WebRequest "$base/api/bank/loans/schedule/simulate?method=EQUAL_INSTALLMENT&principalMinor=1000&annualRate=-1&termMonths=12" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '负利率报错' ($bad5.code -eq 400 -and $bad5.message -match '利率') "$($bad5.message)"
$bad6 = (Invoke-WebRequest "$base/api/bank/loans/schedule/simulate?method=EQUAL_INSTALLMENT&principalMinor=0&annualRate=4&termMonths=12" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '本金为零报错' ($bad6.code -eq 400 -and $bad6.message -match '本金') "$($bad6.message)"

Write-Host "`n---- 结果：通过 $pass，失败 $fail ----" -ForegroundColor Yellow
if ($fail -gt 0) { exit 1 }