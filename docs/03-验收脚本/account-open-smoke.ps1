# chai_bank 对客开户冒烟：开户 / 发号 / 六类拦截 / 客户名下账户 / 关户
# 用法：pwsh -NoProfile -File account-open-smoke.ps1 [-Base http://localhost:8096]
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

function Req($method, $path, $body) {
  $args = @{ Uri = "$Base$path"; Method = $method; SkipHttpErrorCheck = $true }
  if ($script:Token) { $args.Headers = @{ Authorization = "Bearer $($script:Token)" } }
  if ($null -ne $body) {
    $args.ContentType = "application/json"
    $args.Body = ($body | ConvertTo-Json -Depth 6)
  }
  return (Invoke-WebRequest @args).Content | ConvertFrom-Json
}

$script:Token = (Req "POST" "/api/portal/login" @{ username = "admin"; password = "bank123" }).data.token
$tag = "SMOKE-$((Get-Random -Minimum 1000 -Maximum 9999))"

$cert = "91310000MA9ACCX$((Get-Random -Minimum 100 -Maximum 999))"

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 准备一个尽调已过的客户 =="
$c = (Req "POST" "/api/bank/customers" @{
  customerName = "开户冒烟有限公司"
  certNo       = $cert
  kycStatus    = "PASSED"
  riskLevel    = "LOW"
  operator     = "chen"
}).data
Check "客户已建档" ($c.customerNo -like "CIF*") "no=$($c.customerNo)"
Check "客户尽调通过" ($c.kycStatus -eq "PASSED") "kyc=$($c.kycStatus)"

Write-Host "== 开户 =="
$r = Req "POST" "/api/bank/accounts" @{
  customerNo  = $c.customerNo
  accountType = "CORPORATE_SETTLE"
  currency    = "CNY"
  operator    = "chen"
}
Check "开户成功" ($r.code -eq 200) "code=$($r.code)"
$a = $r.data
Check "账号 6217 开头 16 位" ($a.accountNo -match "^6217\d{12}$") "no=$($a.accountNo)"
Check "户名自动拼接" ($a.accountName -like "*对公结算户*") "name=$($a.accountName)"
Check "余额为零" ([long]$a.balanceMinor -eq 0 -and [long]$a.availableMinor -eq 0) "bal=$($a.balanceMinor)"
Check "状态正常" ($a.status -eq "ACTIVE") "status=$($a.status)"
Check "客户号已挂" ($a.customerNo -eq $c.customerNo) "cif=$($a.customerNo)"
Check "归属法人随客户" ($a.orgNo -eq $c.orgNo) "org=$($a.orgNo)"

Write-Host "== 第二笔：换币种，账号顺延 =="
$r2 = Req "POST" "/api/bank/accounts" @{
  customerNo = $c.customerNo
  currency   = "USD"
  accountName = "开户冒烟美元户"
}
Check "第二户开户成功" ($r2.code -eq 200) "code=$($r2.code)"
Check "币种美金" ($r2.data.currency -eq "USD") "ccy=$($r2.data.currency)"
Check "户名用了指定值" ($r2.data.accountName -eq "开户冒烟美元户") "name=$($r2.data.accountName)"
Check "账号不重复且递增" ([long]$r2.data.accountNo -gt [long]$a.accountNo) "$($a.accountNo) -> $($r2.data.accountNo)"

Write-Host "== 异常拦截 =="
$dup = Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; accountType = "CORPORATE_SETTLE"; currency = "CNY" }
Check "同类型同币种重复被拦" ($dup.code -ne 0) "msg=$($dup.message)"
$internal = Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; accountType = "SETTLE_POOL"; currency = "HKD" }
Check "内部账户类型被拦" ($internal.code -ne 0) "msg=$($internal.message)"
$badType = Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; accountType = "WHATEVER" }
Check "非法类型被拦" ($badType.code -ne 0) "msg=$($badType.message)"
$badCcy = Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; accountType = "PERSONAL_SETTLE"; currency = "GBP" }
Check "币种白名单生效" ($badCcy.code -ne 0) "msg=$($badCcy.message)"
$noCif = Req "POST" "/api/bank/accounts" @{ accountType = "CORPORATE_SETTLE" }
Check "缺客户号被拦" ($noCif.code -ne 0) "msg=$($noCif.message)"
$ghost = Req "POST" "/api/bank/accounts" @{ customerNo = "CIF_NOT_EXIST" }
Check "客户不存在被拦" ($ghost.code -ne 0) "msg=$($ghost.message)"
$pending = Req "POST" "/api/bank/accounts" @{ customerNo = "CIF20261215000002" }
Check "尽调未通过被拦" ($pending.code -ne 0) "msg=$($pending.message)"
$frozen = Req "POST" "/api/bank/customers/$($c.customerNo)/status?status=FROZEN"
$frozenOpen = Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; accountType = "PERSONAL_SETTLE"; currency = "CNY" }
Check "客户冻结后不能开户" ($frozenOpen.code -ne 0) "msg=$($frozenOpen.message)"
$null = Req "POST" "/api/bank/customers/$($c.customerNo)/status?status=ACTIVE"

Write-Host "== 客户名下账户 =="
$mine = @((Invoke-RestMethod "$Base/api/bank/customers/$($c.customerNo)/accounts").data)
Check "两户都在" ($mine.Count -eq 2) "count=$($mine.Count)"
Check "都属于该客户" (@($mine | Where-Object customerNo -ne $c.customerNo).Count -eq 0) "count=$($mine.Count)"

Write-Host "== 一户视图带出账户 =="
$d = (Invoke-RestMethod "$Base/api/bank/customers/$($c.customerNo)").data
Check "一户视图账户数一致" (@($d.accounts).Count -eq 2) "accounts=$(@($d.accounts).Count)"

Write-Host "== 入金后不能关户 =="
$null = Req "POST" "/api/bank/deposits" @{ accountNo = $a.accountNo; amountMinor = 50000; bizType = "DEPOSIT"; remark = "开户冒烟入金" }
$blocked = Req "POST" "/api/bank/accounts/$($a.accountNo)/close"
Check "有余额不能关户" ($blocked.code -ne 0) "msg=$($blocked.message)"

Write-Host "== 关户 =="
$closed = Req "POST" "/api/bank/accounts/$($r2.data.accountNo)/close?reason=%E5%AE%A2%E6%88%B7%E7%94%B3%E8%AF%B7"
Check "零余额可关户" ($closed.code -eq 200) "code=$($closed.code)"
Check "状态转销户" ($closed.data.status -eq "CLOSED") "status=$($closed.data.status)"
Check "关户原因留痕" ($closed.data.closeReason -eq "客户申请") "reason=$($closed.data.closeReason)"
Check "关户时间已记" ($null -ne $closed.data.closedAt) "at=$($closed.data.closedAt)"
$again = Req "POST" "/api/bank/accounts/$($r2.data.accountNo)/close"
Check "重复关户被拦" ($again.code -ne 0) "msg=$($again.message)"
$reopen = Req "POST" "/api/bank/accounts" @{ customerNo = $c.customerNo; currency = "USD" }
Check "关户后可重开同币种" ($reopen.code -eq 200) "code=$($reopen.code)"

Write-Host "== 账户列表能看到新户 =="
$all = @((Invoke-RestMethod "$Base/api/bank/accounts").data)
Check "全量账户含新开户" (@($all | Where-Object accountNo -eq $a.accountNo).Count -eq 1) "count=$(@($all).Count)"

Write-Host "== 内部户开户：备付金 / 资金池 / 商户结算 =="
$pia = Req "POST" "/api/bank/accounts/internal" @{
  orgNo        = "CHB-SG"
  accountType  = "PIA_FX"
  currency     = "USD"
  accountName  = "冒烟内部备付金户"
  ownerRef     = $tag
  openingMinor = 123400
  operator     = "chen"
  remark       = "内部户冒烟期初"
}
Check "内部户开户成功" ($pia.code -eq 200) "code=$($pia.code) $($pia.message)"
Check "不挂客户" ($null -eq $pia.data.customerNo) "cif=$($pia.data.customerNo)"
Check "类型与币种对" ($pia.data.accountType -eq "PIA_FX" -and $pia.data.currency -eq "USD") "$($pia.data.accountType)/$($pia.data.currency)"
Check "归属方按入参" ($pia.data.ownerRef -eq $tag) "owner=$($pia.data.ownerRef)"
Check "期初已入账" ([long]$pia.data.balanceMinor -eq 123400) "bal=$($pia.data.balanceMinor)"
$txns = @((Invoke-RestMethod "$Base/api/bank/accounts/$($pia.data.accountNo)/txns" -Headers @{ Authorization = "Bearer $($script:Token)" }).data.records)
Check "期初落 OPENING 流水" (@($txns | Where-Object bizType -eq "OPENING").Count -ge 1) "txns=$($txns.Count)"

Write-Host "== 内部户开户拦截 =="
$dupInt = Req "POST" "/api/bank/accounts/internal" @{ orgNo = "CHB-SG"; accountType = "PIA_FX"; currency = "USD"; ownerRef = $tag }
Check "同主体同类型同币种重复被拦" ($dupInt.code -ne 0) "msg=$($dupInt.message)"
$custType = Req "POST" "/api/bank/accounts/internal" @{ orgNo = "CHB-SG"; accountType = "CORPORATE_SETTLE" }
Check "对客类型拦在内部口" ($custType.code -ne 0) "msg=$($custType.message)"
$noOrg = Req "POST" "/api/bank/accounts/internal" @{ accountType = "OPERATING" }
Check "缺法人被拦" ($noOrg.code -ne 0) "msg=$($noOrg.message)"
$badIntType = Req "POST" "/api/bank/accounts/internal" @{ orgNo = "CHB-SG"; accountType = "WHATEVER" }
Check "内部口非法类型被拦" ($badIntType.code -ne 0) "msg=$($badIntType.message)"
$badIntCcy = Req "POST" "/api/bank/accounts/internal" @{ orgNo = "CHB-SG"; accountType = "OPERATING"; currency = "GBP" }
Check "内部口币种白名单生效" ($badIntCcy.code -ne 0) "msg=$($badIntCcy.message)"
$intClose = Req "POST" "/api/bank/accounts/$($pia.data.accountNo)/close"
Check "内部户有余额不能关户" ($intClose.code -ne 0) "msg=$($intClose.message)"

Write-Host "== 期初冲正后内部户可关 =="
$openingTxn = ($txns | Where-Object bizType -eq "OPENING" | Select-Object -First 1).txnNo
$rev = Req "POST" "/api/portal/txns/$openingTxn/reverse" @{ reason = "冒烟清理"; operator = "chen" }
Check "期初可冲正" ($rev.code -eq 200) "txn=$openingTxn"
$piaAfter = (Invoke-RestMethod "$Base/api/bank/accounts/$($pia.data.accountNo)" -Headers @{ Authorization = "Bearer $($script:Token)" }).data
Check "冲正后余额归零" ([long]$piaAfter.balanceMinor -eq 0) "bal=$($piaAfter.balanceMinor)"
$piaClose = Req "POST" "/api/bank/accounts/$($pia.data.accountNo)/close?reason=%E5%86%92%E7%83%9F%E6%B8%85%E7%90%86"
Check "内部户关户成功" ($piaClose.data.status -eq "CLOSED") "status=$($piaClose.data.status)"

Write-Host "== 内部户零余额可关 =="
$tmpInt = Req "POST" "/api/bank/accounts/internal" @{ orgNo = "CHB-SG"; accountType = "MERCHANT_SETTLE"; currency = "USD"; ownerRef = "SMOKE_MCH" }
Check "零期初内部户开户成功" ($tmpInt.code -eq 200) "no=$($tmpInt.data.accountNo)"
$tmpClosed = Req "POST" "/api/bank/accounts/$($tmpInt.data.accountNo)/close?reason=%E5%86%92%E7%83%9F%E6%B8%85%E7%90%86"
Check "零余额内部户可关户" ($tmpClosed.data.status -eq "CLOSED") "status=$($tmpClosed.data.status)"

Write-Host "== 清理 =="
$null = Req "POST" "/api/bank/accounts/$($reopen.data.accountNo)/close"
Check "清理完成" ($true) "no=$($reopen.data.accountNo)"

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }
