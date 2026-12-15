# chai_bank 登录与角色冒烟：操作员走网银口令登录 / 角色映射 / 错口令与停用拦截 / 口令重置
# 用法：pwsh -NoProfile -File login-role-smoke.ps1 [-Base http://localhost:8096]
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

function Login($user, $pwd) {
  return Call Post "/api/portal/login" @{ username = $user; password = $pwd }
}

Write-Host "== 健康检查 =="
Check "actuator" ((Invoke-RestMethod "$Base/actuator/health").status -eq "UP") "UP"

Write-Host "== 操作员口令登录 =="
$chen = Login "chen" "bank123"
Check "制单员登录" ($chen.code -eq 200) "code=$($chen.code)"
Check "制单员角色" ($chen.data.user.role -eq "OPERATOR") "role=$($chen.data.user.role)"
Check "取操作员姓名" ($chen.data.user.realName -eq "陈思远") "name=$($chen.data.user.realName)"
Check "取操作员部门" ($chen.data.user.dept -eq "资金运营部") "dept=$($chen.data.user.dept)"
Check "签发令牌" (-not [string]::IsNullOrWhiteSpace($chen.data.token)) "len=$($chen.data.token.Length)"

$li = Login "li" "bank123"
Check "复核员登录" ($li.code -eq 200 -and $li.data.user.role -eq "CHECKER") "role=$($li.data.user.role)"

$admin = Login "admin" "bank123"
Check "管理员登录" ($admin.code -eq 200 -and $admin.data.user.role -eq "ADMIN") "role=$($admin.data.user.role)"

Write-Host "== 不在册用户回落 bank_user =="
$wang = Login "wangfang" "bank123"
Check "网银老用户仍可登录" ($wang.code -eq 200) "code=$($wang.code)"
Check "老用户角色" ($wang.data.user.role -eq "OPERATOR") "role=$($wang.data.user.role)"

Write-Host "== 错口令与停用拦截 =="
$wrong = Login "chen" "wrong-pwd"
Check "错口令拒绝" ($wrong.code -ne 200) "code=$($wrong.code) msg=$($wrong.message)"
$ghost = Login "no-such-user" "bank123"
Check "不存在账号拒绝" ($ghost.code -ne 200) "code=$($ghost.code)"

$ops = (Invoke-RestMethod "$Base/api/bank/operators").data
$sun = $ops | Where-Object loginName -eq "sun"
$null = Call Post "/api/bank/operators/$($sun.opNo)/status?value=DISABLED" $null
$off = Login "sun" "bank123"
Check "停用后不能登录" ($off.code -ne 200) "code=$($off.code) msg=$($off.message)"
$null = Call Post "/api/bank/operators/$($sun.opNo)/status?value=ACTIVE" $null
$on = Login "sun" "bank123"
Check "启用后可登录" ($on.code -eq 200) "code=$($on.code)"

Write-Host "== 口令重置 =="
$newPwd = "bank12345"
$r = Call Post "/api/bank/operators/$($sun.opNo)/password?value=$newPwd" $null
Check "重置口令" ($r.code -eq 200) "code=$($r.code)"
$oldTry = Login "sun" "bank123"
Check "旧口令失效" ($oldTry.code -ne 200) "code=$($oldTry.code)"
$newTry = Login "sun" $newPwd
Check "新口令可登录" ($newTry.code -eq 200) "code=$($newTry.code)"
$short = Call Post "/api/bank/operators/$($sun.opNo)/password?value=123" $null
Check "弱口令被拒" ($short.code -ne 200) "code=$($short.code) msg=$($short.message)"
$null = Call Post "/api/bank/operators/$($sun.opNo)/password?value=bank123" $null
$back = Login "sun" "bank123"
Check "口令复原" ($back.code -eq 200) "code=$($back.code)"

Write-Host "== 角色与授权一致性 =="
$binding = (Invoke-RestMethod "$Base/api/bank/operators/$($sun.opNo)/accounts").data
Check "操作员仍有账户授权" ($binding.Count -ge 1) "count=$($binding.Count)"
$checker = $ops | Where-Object loginName -eq "li"
$liBind = (Invoke-RestMethod "$Base/api/bank/operators/$($checker.opNo)/accounts").data
Check "复核员授权账户可查" ($liBind.Count -ge 1) "count=$($liBind.Count)"
$byRole = (Invoke-RestMethod "$Base/api/bank/operators?role=CHECKER").data
Check "按角色筛选" ($byRole.Count -ge 1 -and ($byRole | Where-Object { $_.role -ne "CHECKER" }).Count -eq 0) "count=$($byRole.Count)"

Write-Host ""
Write-Host ("== 汇总：PASS {0} / FAIL {1} ==" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }