# 业务回单冒烟：金额大写口径、回单字段完整性、异常流水拦截。
# 用法：powershell -ExecutionPolicy Bypass -File receipt-smoke.ps1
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

function MoneyText($minor) {
    $r = Invoke-WebRequest "$base/api/bank/meta/money-text?minor=$minor" -SkipHttpErrorCheck
    return ($r.Content | ConvertFrom-Json).data
}

Write-Host "`n== 一、金额大写口径 ==" -ForegroundColor Cyan
$cases = @(
    @{ m = 0;        u = '零元整' },
    @{ m = 7;        u = '零元柒分' },
    @{ m = 70;       u = '零元柒角' },
    @{ m = 100;      u = '壹元整' },
    @{ m = 1234;     u = '壹拾贰元叁角肆分' },
    @{ m = 1000;     u = '壹拾元整' },
    @{ m = 1000000;  u = '壹万元整' },
    @{ m = 1000050;  u = '壹万元伍角' },
    @{ m = 100000000; u = '壹佰万元整' },
    @{ m = 8264500000; u = '捌仟贰佰陆拾肆万伍仟元整' },
    @{ m = 1626209579; u = '壹仟陆佰贰拾陆万贰仟零玖拾伍元柒角玖分' },
    @{ m = 100010001;  u = '壹佰万零壹佰元零壹分' }
    @{ m = 100100000;  u = '壹佰万零壹仟元整' }
    @{ m = 100000000000000; u = '壹万亿元整' }
)
foreach ($c in $cases) {
    $d = MoneyText $c.m
    Check "大写 $($d.yuan) → $($c.u)" ($d.upper -eq $c.u) "实际 $($d.upper)"
}

Write-Host "`n== 二、回单渲染 ==" -ForegroundColor Cyan
# 找一笔有金额的入账流水
$login = Invoke-RestMethod "$base/api/portal/login" -Method Post -ContentType 'application/json' -Body '{"username":"admin","password":"bank123"}'
$token = $login.data.token
$headers = @{ Authorization = "Bearer $token" }
$txns = Invoke-RestMethod "$base/api/portal/accounts/6217000000000001/txns?page=1&size=50" -Headers $headers
$txnList = @($txns.data.records)
Check '取到账户流水' ($txnList.Count -gt 0) "count=$($txnList.Count)"
$one = $txnList | Where-Object { $_.amountMinor -gt 0 } | Select-Object -First 1
Check '存在有金额的流水' ($null -ne $one)

$html = (Invoke-WebRequest "$base/api/bank/txns/$($one.txnNo)/receipt" -SkipHttpErrorCheck).Content
Check '回单可打开' ($html.Length -gt 800) "len=$($html.Length)"
Check '含标题「业务回单」' ($html -match '业 务 回 单')
Check '含回单编号' ($html -match "回单编号：$($one.txnNo)")
Check '含户名' ($html -match '<th>户名</th><td>')
Check '含账号' ($html -match "<th>账号</th><td>$($one.accountNo)</td>")
Check '含币种' ($html -match "<th>币种</th><td>$($one.currency)</td>")
Check '含交易方向' ($html -match '<th>交易方向</th><td class="(in|out)">(收入|支出)</td>')
Check '含大写金额' ($html -match '（[零壹贰叁肆伍陆柒捌玖拾佰仟万亿元角分整]+）')
Check '含验真码' ($html -match '验真码：[0-9]+-[0-9]{6}')
Check '含打印按钮' ($html -match 'window\.print\(\)')
Check '含打印样式' ($html -match '@media print')

# 方向与符号一致
$sign = if ($one.direction -eq 'CREDIT') { '+' } else { '-' }
Check '金额符号与方向一致' ($html -match [regex]::Escape("$sign "))

# 大写与金额自洽：取回单里的大写，跟试算接口比对
$m = [regex]::Match($html, '<span class="amount[^>]*>[^<]+</span> <span class="upper">（([^）]+)）</span>')
Check '回单大写可取' $m.Success
if ($m.Success) {
    $expect = (MoneyText $one.amountMinor).upper
    Check "回单大写与试算一致（$expect）" ($m.Groups[1].Value -eq $expect) "回单 $($m.Groups[1].Value)"
}

Write-Host "`n== 三、异常与边界 ==" -ForegroundColor Cyan
$bad = Invoke-WebRequest "$base/api/bank/txns/NOT_EXIST_0001/receipt" -SkipHttpErrorCheck
$badJson = $bad.Content | ConvertFrom-Json
Check '不存在的流水报错' ($badJson.code -eq 400) "code=$($badJson.code)"
Check '错误信息含流水号' ($badJson.message -match 'NOT_EXIST_0001') "msg=$($badJson.message)"

$neg = MoneyText -7
Check '负数带负号' ($neg.upper -like '负*') "实际 $($neg.upper)"
$big = MoneyText 999999999999
Check '百亿级可渲染' ($big.upper -eq '玖拾玖亿玖仟玖佰玖拾玖万玖仟玖佰玖拾玖元玖角玖分') "实际 $($big.upper)"

Write-Host "`n== 四、同一笔重复打印 ==" -ForegroundColor Cyan
$again = (Invoke-WebRequest "$base/api/bank/txns/$($one.txnNo)/receipt" -SkipHttpErrorCheck).Content
Check '重复打印内容稳定' ($again -match "回单编号：$($one.txnNo)")
Check '两次编号一致' ($again -match [regex]::Escape($one.txnNo))

Write-Host "`n---- 结果：通过 $pass，失败 $fail ----" -ForegroundColor Yellow
if ($fail -gt 0) { exit 1 }