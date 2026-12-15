# chai_bank 冒烟：清算场次（批量时点）/ 报文 ECDSA 签名 / 工单 SLA 超期升级
# 用法：pwsh -NoProfile -File session-sign-sla-smoke.ps1 [-Base http://localhost:8096]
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

Write-Host "== 1. 清算场次" -ForegroundColor Cyan
$Sessions = Get2 "/api/bank/clearing/sessions"
Check "场次-自动补建" ($Sessions.Count -ge 3) ("共 " + $Sessions.Count + " 场")
Check "场次-三窗口齐全" (($Sessions | Where-Object windowCode -eq "DAYTIME") -and
  ($Sessions | Where-Object windowCode -eq "END_OF_DAY") -and
  ($Sessions | Where-Object windowCode -eq "NEXT_DAY")) "DAYTIME / END_OF_DAY / NEXT_DAY"
Check "场次-号规则" ((($Sessions | Where-Object windowCode -eq "DAYTIME").sessionNo -match '^SS\d{8}D$')) (($Sessions | Where-Object windowCode -eq "DAYTIME").sessionNo)

# 找一场仍开放的场次发一笔，验证报文带场次号
$Open = $Sessions | Where-Object status -eq "OPEN" | Select-Object -First 1
if (-not $Open) { throw "今日三场都已关场，请先重置 bank_settlement_session 后重跑" }
$Body = @{
  senderNo = "CHAI_CN"; receiverNo = "PAY_CP01"; amountMinor = 6600; currency = "CNY"
  debtorName = "场次冒烟"; debtorAccount = "6217000000000003"
  creditorName = "收款方"; creditorAccount = "6217000000000001"; remark = "场次打标冒烟"
} | ConvertTo-Json
$Sent = (Post2 "/api/bank/clearing/messages" $Body).data
Check "场次-报文打标" ($Sent.message.sessionNo -eq $Open.sessionNo) ("报文 " + $Sent.message.msgId + " → " + $Sent.message.sessionNo)
Check "场次-回执同场次" ($Sent.ack.sessionNo -eq $Sent.message.sessionNo) ($Sent.ack.msgId)

$After = Get2 "/api/bank/clearing/sessions" | Where-Object sessionNo -eq $Open.sessionNo
Check "场次-实时笔数" ($After.msgCount -ge 1) ("笔数 " + $After.msgCount)
Check "场次-实时金额" ($After.amountMinor -ge 6600) ("金额 " + $After.amountMinor)

$Closed = (Post2 ("/api/bank/clearing/sessions/" + $Open.sessionNo + "/close") $null).data
Check "场次-关场状态" ($Closed.status -eq "CLOSED") ($Closed.sessionNo + " " + $Closed.status)
Check "场次-关场留痕" ($Closed.closedAt -and $Closed.closedBy) ($Closed.closedBy + " " + $Closed.closedAt)
$Again = Post2 ("/api/bank/clearing/sessions/" + $Open.sessionNo + "/close") $null
Check "场次-重复关场被拦" ($Again -match "已关场") "$Again"

# 关场后新报文顺延到下一开放场
$Next = (Post2 "/api/bank/clearing/messages" $Body).data.message
Check "场次-关场后顺延" ($Next.sessionNo -ne $Open.sessionNo) ("新报文落到 " + $Next.sessionNo)

Write-Host "== 2. 报文 ECDSA 签名" -ForegroundColor Cyan
$Key = Get2 "/api/bank/clearing/signing-key"
Check "签名-算法" ($Key.algorithm -eq "SHA256withECDSA") $Key.algorithm
Check "签名-曲线" ($Key.curve -eq "secp256r1") $Key.curve
Check "签名-公钥非空" ($Key.publicKey.Length -gt 60) ("长度 " + $Key.publicKey.Length)
Check "签名-指纹 32 位" ($Key.fingerprint -match '^[0-9a-f]{32}$') $Key.fingerprint
Check "签名-报文带签名" ([bool]$Next.signature) ("签名长度 " + $Next.signature.Length)

$V1 = (Post2 ("/api/bank/clearing/messages/" + $Next.msgId + "/verify") $null).data
Check "验签-正常报文通过" ($V1.valid -eq $true) ($V1.msgId + " valid=" + $V1.valid)

# 篡改报文体后再验签应失败：借 camt.056 走另一条路径不便，直接验一笔不带签名的历史报文
$Old = Get2 "/api/bank/clearing/messages?limit=50" | Where-Object { -not $_.signature } | Select-Object -First 1
if ($Old) {
  $V2 = (Post2 ("/api/bank/clearing/messages/" + $Old.msgId + "/verify") $null).data
  Check "验签-无签名报文拒绝" ($V2.valid -eq $false) ($Old.msgId + " valid=" + $V2.valid)
}

Write-Host "== 3. 工单 SLA" -ForegroundColor Cyan
$T = (Post2 "/api/bank/tickets" (@{
  category = "RECON"; title = "SLA 冒烟工单"; detail = "验证按时限升级"; priority = "P1"
} | ConvertTo-Json)).data
Check "SLA-建单带时限" ([bool]$T.dueAt) ("时限 " + $T.dueAt)
Check "SLA-P1 两小时" ((([datetime]$T.dueAt) - (Get-Date)).TotalMinutes -lt 130) ("剩余分钟 " + [math]::Round((([datetime]$T.dueAt) - (Get-Date)).TotalMinutes))
Check "SLA-初始未超期" ($T.escalated -eq 0) ("escalated=" + $T.escalated)

$Scan = (Post2 "/api/bank/tickets/sla/scan" $null).data
Check "SLA-巡检可执行" ($null -ne $Scan.escalated) ("本轮标记 " + $Scan.escalated)
$Sum = Get2 "/api/bank/tickets/summary"
Check "SLA-汇总含超期" ($null -ne $Sum.OVERDUE) ("OVERDUE=" + $Sum.OVERDUE)

# 收尾：把冒烟工单解决掉，避免占用待处理
$Resolved = Post2 ("/api/bank/tickets/" + $T.ticketNo + "/resolve?resolution=" + [uri]::EscapeDataString("冒烟收尾")) $null
Check "SLA-工单可解决" ($Resolved.data.status -eq "RESOLVED") ($T.ticketNo + " " + $Resolved.data.status)

Write-Host ""
Write-Host ("合计 通过 {0} / 失败 {1}" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }