# 存款类凭证冒烟：定期存单与存款证明的字段、金额大写、状态文案与异常。
# 用法：pwsh -NoProfile -File certificate-smoke.ps1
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

function Html($url) {
    return (Invoke-WebRequest $url -SkipHttpErrorCheck).Content
}

function Upper($minor) {
    return (Invoke-RestMethod "$base/api/bank/meta/money-text?minor=$minor").data.upper
}

Write-Host "`n== 一、定期存单 ==" -ForegroundColor Cyan
$list = Invoke-RestMethod "$base/api/bank/time-deposits?limit=50"
$all = @($list.data)
Check '取到存单列表' ($all.Count -gt 0) "count=$($all.Count)"
$active = $all | Where-Object { $_.status -eq 'ACTIVE' } | Select-Object -First 1
$finished = $all | Where-Object { $_.status -ne 'ACTIVE' } | Select-Object -First 1

if ($active) {
    $h = Html "$base/api/bank/time-deposits/$($active.depositNo)/certificate"
    Check '存单页可打开' ($h.Length -gt 800) "len=$($h.Length)"
    Check '含标题' ($h -match '单 位 定 期 存 单')
    Check '含存单号' ($h -match "存单号：$($active.depositNo)")
    Check '含存款人' ($h -match '<th>存款人</th><td>[^<]+</td>')
    Check '含结算账号' ($h -match "<th>结算账号</th><td>$($active.accountNo)</td>")
    Check '含存期' ($h -match "<th>存期</th><td>$($active.termMonths) 个月</td>")
    Check '含利率' ($h -match '<th>利率</th><td>[0-9.]+%</td>')
    Check '含起息与到期日' (($h -match '<th>起息日</th><td>\d{4}-\d{2}-\d{2}</td>') -and ($h -match '<th>到期日</th><td>\d{4}-\d{2}-\d{2}</td>'))
    Check '含自动转存' ($h -match '<th>自动转存</th><td>(是|否)</td>')
    Check '状态为中文' ($h -match '<th>状态</th><td>存续</td>')
    Check '存续存单标「预计到期利息」' ($h -match '<th>预计到期利息</th><td>')
    $m = [regex]::Match($h, '存入金额</th><td><span class="amount">([^<]+)</span>（([^）]+)）')
    Check '金额与大写同现' $m.Success
    Check '大写与试算一致' ($m.Groups[2].Value -eq (Upper $active.amountMinor)) "实际 $($m.Groups[2].Value)"
    Check '含打印样式与按钮' (($h -match '@media print') -and ($h -match 'window\.print\(\)'))
    Check '含凭证声明' ($h -match '不得转让')
}

if ($finished) {
    $hf = Html "$base/api/bank/time-deposits/$($finished.depositNo)/certificate"
    Check '结束存单标「到期利息」' ($hf -match '<th>到期利息</th><td>')
    Check '结束存单状态为中文' ($hf -match '<th>状态</th><td>(已到期|已支取)</td>')
}

Write-Host "`n== 二、存款证明 ==" -ForegroundColor Cyan
$accounts = Invoke-RestMethod "$base/api/bank/accounts"
$acc = @($accounts.data) | Where-Object { $_.status -eq 'ACTIVE' -and $_.balanceMinor -gt 0 } | Select-Object -First 1
Check '取到有余额的账户' ($null -ne $acc) ""
$c = Html "$base/api/bank/accounts/$($acc.accountNo)/balance-certificate"
Check '证明页可打开' ($c.Length -gt 800) "len=$($c.Length)"
Check '含标题' ($c -match '存 款 证 明')
Check '含证明编号' ($c -match '证明编号：CDC\d{8}\d{6}')
Check '含账户名称' ($c -match "<th>账户名称</th><td>[^<]+</td>")
Check '含账号' ($c -match "<th>账号</th><td>$($acc.accountNo)</td>")
Check '含币种' ($c -match "<th>币种</th><td>$($acc.currency)</td>")
Check '含账户性质中文' ($c -match '<th>账户性质</th><td>[^<]+户</td>')
Check '其中文变量不出现' (-not ($c -match 'CORPORATE_SETTLE|PERSONAL_SETTLE|RESERVE'))
Check '含账户状态中文' ($c -match '<th>账户状态</th><td>正常</td>')
$cm = [regex]::Match($c, '账户余额</th><td><span class="amount">([^<]+)</span>（([^）]+)）')
Check '余额与账户一致' ([long]([decimal]$cm.Groups[1].Value * 100) -eq [long]$acc.balanceMinor) "$($cm.Groups[1].Value)/$($acc.balanceMinor)"
Check '余额大写与试算一致' ($cm.Groups[2].Value -eq (Upper $acc.balanceMinor)) "实际 $($cm.Groups[2].Value)"
Check '含可用余额' ($c -match '<th>可用余额</th><td>[-\d.,]+</td>')
Check '含有效期声明' ($c -match '有效期自发文之日起 30 日')
Check '含打印样式与按钮' (($c -match '@media print') -and ($c -match 'window\.print\(\)'))

Write-Host "`n== 三、异常 ==" -ForegroundColor Cyan
$bad1 = (Invoke-WebRequest "$base/api/bank/time-deposits/TD_NONE/certificate" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '存单不存在报错' ($bad1.code -eq 400 -and $bad1.message -match '存单不存在') "$($bad1.message)"
$bad2 = (Invoke-WebRequest "$base/api/bank/accounts/6217000000009/balance-certificate" -SkipHttpErrorCheck).Content | ConvertFrom-Json
Check '账户不存在报错' ($bad2.code -eq 400 -and $bad2.message -match '账户不存在') "$($bad2.message)"

Write-Host "`n== 四、零余额账户 ==" -ForegroundColor Cyan
$zero = @($accounts.data) | Where-Object { $_.status -eq 'ACTIVE' -and $_.balanceMinor -eq 0 } | Select-Object -First 1
if ($zero) {
    $hz = Html "$base/api/bank/accounts/$($zero.accountNo)/balance-certificate"
    Check '零余额出「零元整」' ($hz -match '0\.00</span>（零元整）')
} else {
    Write-Host "  (跳过：没有零余额活期户)" -ForegroundColor DarkGray
}

Write-Host "`n---- 结果：通过 $pass，失败 $fail ----" -ForegroundColor Yellow
if ($fail -gt 0) { exit 1 }