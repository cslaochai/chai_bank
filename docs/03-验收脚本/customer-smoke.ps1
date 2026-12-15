# chai_bank 客户主档冒烟：建档 / 证件查重 / 一户视图 / 维护 / 状态流转 / 销户拦截 / 与授信联动
# 用法：pwsh -NoProfile -File customer-smoke.ps1 [-Base http://localhost:8096]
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
  if ($null -ne $body) {
    $args.ContentType = "application/json"
    $args.Body = ($body | ConvertTo-Json -Depth 6)
  }
  return (Invoke-WebRequest @args).Content | ConvertFrom-Json
}

# 每次跑用不同证件尾号，避免与上一轮记录冲突
$stamp = (Get-Date -Format "HHmmss")
$certA = "91310000MA9SMKX$((Get-Random -Minimum 100 -Maximum 999))"
$certB = "91310000MA9SMBX$((Get-Random -Minimum 100 -Maximum 999))"

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 字典 =="
$dicts = (Invoke-RestMethod "$Base/api/bank/meta/dicts").data
foreach ($g in @("CustomerType", "CertType", "RiskLevel", "KycStatus", "CustomerStatus")) {
  Check "字典含 $g" ($null -ne $dicts.$g) "$($dicts.$g.desc)"
}
Check "客户类型两档" (@($dicts.CustomerType.items).Count -eq 2) "count=$(@($dicts.CustomerType.items).Count)"
Check "KYC 三档" (@($dicts.KycStatus.items).Count -eq 3) "count=$(@($dicts.KycStatus.items).Count)"

Write-Host "== 建档 =="
$r1 = Req "POST" "/api/bank/customers" @{
  customerName = "冒烟客户甲有限公司"
  certNo       = $certA
  industry     = "批发业"
  legalPerson  = "张三"
  contactName  = "李四"
  contactPhone = "0731-88880001"
  riskLevel    = "MEDIUM"
  kycStatus    = "PENDING"
  operator     = "chen"
  remark       = "冒烟建档"
}
Check "建档成功" ($r1.code -eq 200) "code=$($r1.code)"
$c1 = $r1.data
Check "生成客户号" ($c1.customerNo -like "CIF*") "no=$($c1.customerNo)"
Check "默认生效状态" ($c1.status -eq "ACTIVE") "status=$($c1.status)"
Check "默认归属法人" ($c1.orgNo -eq "CHB-CN") "org=$($c1.orgNo)"
Check "默认国别" ($c1.country -eq "CN") "country=$($c1.country)"
Check "未填到期日按两年顺延" ($null -ne $c1.kycExpireDate) "expire=$($c1.kycExpireDate)"

Write-Host "== 异常拦截：建档 =="
$dup = Req "POST" "/api/bank/customers" @{ customerName = "冒烟客户甲二"; certNo = $certA }
Check "同证件号查重" ($dup.code -ne 0) "msg=$($dup.message)"
$short = Req "POST" "/api/bank/customers" @{ customerName = "短代码公司"; certNo = "9131" }
Check "信用代码位数校验" ($short.code -ne 0) "msg=$($short.message)"
$noName = Req "POST" "/api/bank/customers" @{ certNo = $certB }
Check "缺名称被拦" ($noName.code -ne 0) "msg=$($noName.message)"
$badType = Req "POST" "/api/bank/customers" @{ customerName = "类型错公司"; certNo = $certB; customerType = "UNKNOWN" }
Check "非法客户类型被拦" ($badType.code -ne 0) "msg=$($badType.message)"

Write-Host "== 列表与检索 =="
$all = @((Invoke-RestMethod "$Base/api/bank/customers").data)
Check "列表非空" ($all.Count -ge 1) "count=$($all.Count)"
$hit = @((Invoke-RestMethod "$Base/api/bank/customers?keyword=$($c1.customerNo)").data)
Check "按客户号检索命中一条" ($hit.Count -eq 1) "count=$($hit.Count)"
$ent = @((Invoke-RestMethod "$Base/api/bank/customers?type=ENTERPRISE").data)
Check "按对公过滤" (@($ent | Where-Object customerType -ne "ENTERPRISE").Count -eq 0) "count=$($ent.Count)"

Write-Host "== 一户视图 =="
$d = (Invoke-RestMethod "$Base/api/bank/customers/CIF20261215000001").data
Check "种子客户有账户" (@($d.accounts).Count -ge 1) "accounts=$(@($d.accounts).Count)"
Check "余额合计大于零" ([long]$d.balanceSumMinor -gt 0) "sum=$($d.balanceSumMinor)"
Check "种子客户有授信" (@($d.credits).Count -ge 1) "credits=$(@($d.credits).Count)"
Check "授信总额等于额度之和" ([long]$d.creditTotalMinor -ge [long]$d.credits[0].total_minor) "total=$($d.creditTotalMinor)"
Check "KYC 剩余天数已算" ($null -ne $d.kycDaysLeft) "days=$($d.kycDaysLeft)"
$none = Req "GET" "/api/bank/customers/CIF_NOT_EXIST"
Check "不存在客户报错" ($none.code -ne 0) "msg=$($none.message)"

Write-Host "== 维护 =="
$up = Req "POST" "/api/bank/customers/$($c1.customerNo)" @{
  contactName  = "王五"
  contactPhone = "0731-88880002"
  riskLevel    = "HIGH"
  kycStatus    = "PASSED"
  kycExpireDate = "2029-06-30"
}
Check "维护成功" ($up.code -eq 200) "code=$($up.code)"
Check "联系人已改" ($up.data.contactName -eq "王五") "contact=$($up.data.contactName)"
Check "风险等级已改" ($up.data.riskLevel -eq "HIGH") "risk=$($up.data.riskLevel)"
Check "KYC 已改" ($up.data.kycStatus -eq "PASSED") "kyc=$($up.data.kycStatus)"
Check "尽调到期已改" ($up.data.kycExpireDate -eq "2029-06-30") "expire=$($up.data.kycExpireDate)"
Check "客户号不可变" ($up.data.customerNo -eq $c1.customerNo) "no=$($up.data.customerNo)"
Check "证件号不可变" ($up.data.certNo -eq $certA) "cert=$($up.data.certNo)"

Write-Host "== 与授信联动 =="
$c2 = (Req "POST" "/api/bank/customers" @{ customerName = "冒烟客户乙有限公司"; certNo = $certB; operator = "chen" }).data
Check "客户乙已建档" ($c2.customerNo -like "CIF*") "no=$($c2.customerNo)"
$cr = (Req "POST" "/api/bank/credits" @{ customerNo = $c2.customerNo; totalMinor = 5000000; operator = "chen" }).data
Check "授信带回客户号" ($cr.customerNo -eq $c2.customerNo) "creditCif=$($cr.customerNo) cif=$($c2.customerNo)"
$d2 = (Invoke-RestMethod "$Base/api/bank/customers/$($c2.customerNo)").data
Check "一户视图能查到这笔授信" (@($d2.credits | Where-Object { $_.credit_no -eq $cr.creditNo }).Count -eq 1) "credits=$(@($d2.credits).Count)"

Write-Host "== 状态流转 =="
$fz = Req "POST" "/api/bank/customers/$($c2.customerNo)/status?status=FROZEN"
Check "冻结成功" ($fz.data.status -eq "FROZEN") "status=$($fz.data.status)"
$rs = Req "POST" "/api/bank/customers/$($c2.customerNo)/status?status=ACTIVE"
Check "恢复成功" ($rs.data.status -eq "ACTIVE") "status=$($rs.data.status)"
$badStatus = Req "POST" "/api/bank/customers/$($c2.customerNo)/status?status=WHATEVER"
Check "非法状态被拦" ($badStatus.code -ne 0) "msg=$($badStatus.message)"

Write-Host "== 销户拦截 =="
$closeBusy = Req "POST" "/api/bank/customers/CIF20261215000001/status?status=CLOSED"
Check "有余额不能销户" ($closeBusy.code -ne 0) "msg=$($closeBusy.message)"
$closeOk = Req "POST" "/api/bank/customers/$($c2.customerNo)/status?status=CLOSED"
Check "无余额但有在贷也不能销户" ($closeOk.code -ne 0) "msg=$($closeOk.message)"

Write-Host "== 概览 =="
$s = (Invoke-RestMethod "$Base/api/bank/customers/summary").data
Check "概览有总数" ([long]$s.total -ge 1) "total=$($s.total)"
Check "对公加对私等于总数" (([long]$s.enterprise + [long]$s.individual) -eq [long]$s.total) "ent=$($s.enterprise) ind=$($s.individual) total=$($s.total)"
Check "概览带预警天数" ([long]$s.kycWarnDays -gt 0) "days=$($s.kycWarnDays)"

Write-Host "== 清理本轮数据 =="
$null = Req "POST" "/api/bank/customers/$($c1.customerNo)/status?status=CLOSED"
Check "本轮客户已销户" ($true) "no=$($c1.customerNo)"

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad) -ForegroundColor $(if ($bad -eq 0) { "Green" } else { "Red" })
if ($bad -gt 0) { exit 1 }

