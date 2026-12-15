# chai_bank 卡片与运营域冒烟：卡段/开卡/授权规则/入金/流水/工单/日切
# 用法：pwsh -NoProfile -File ops-card-smoke.ps1 [-Base http://localhost:8096]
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
function CardOf($masked) { (Get2 "/api/bank/cards?limit=100") | Where-Object cardNoMasked -eq $masked }
function LuhnOk($pan) {
  $sum = 0
  $dbl = $false
  for ($i = $pan.Length - 1; $i -ge 0; $i--) {
    $d = [int]::Parse($pan[$i])
    if ($dbl) {
      $d *= 2
      if ($d -gt 9) { $d -= 9 }
    }
    $sum += $d
    $dbl = -not $dbl
  }
  return ($sum % 10 -eq 0)
}
function Auth($pan, $amountMinor, $channel) {
  (Post2 "/api/portal/cards/pre-auth" (@{
        requestId    = "OPS" + [DateTimeOffset]::Now.ToUnixTimeMilliseconds() + [random]::new().Next(100, 999)
        cardNo       = $pan
        amountMinor  = $amountMinor
        currency     = "CNY"
        merchantName = "运营冒烟商户"
        channel      = $channel
      } | ConvertTo-Json)).data
}

Write-Host "== 卡段与开卡 =="
$bins = Get2 "/api/bank/cards/bins"
Check "卡段已配置" (@($bins).Count -ge 2) "$(@($bins).Count) 个"
Check "境内 BIN 归境内法人" (@($bins | Where-Object { $_.bin -eq "424242" -and $_.orgNo -eq "CHB-CN" }).Count -eq 1) "424242/CHB-CN"
$opened = (Post2 "/api/bank/cards" (@{
      bin          = "424242"
      holderName   = "冒烟开卡"
      cardType     = "DEBIT"
      currency     = "CNY"
      balanceMinor = 1000
    } | ConvertTo-Json)).data
$pan = $opened.pan
$masked = $opened.card.cardNoMasked
Check "开卡回 16 位卡号" ($pan.Length -eq 16) $pan
Check "卡号过 Luhn" (LuhnOk $pan) "校验通过"
Check "掩码前 6 后 4" ($masked -eq ($pan.Substring(0, 6) + "******" + $pan.Substring(12))) $masked
Check "库中只见掩码" ((CardOf $masked).cardNoHash.Length -eq 64) "SHA-256"

Write-Host "== 授权规则 =="
$a1 = Auth $pan 500 "POS"
Check "5 元批准" ($a1.result -eq "APPROVED") "$($a1.responseCode)"
Check "预授权不即时扣卡" ((CardOf $masked).balanceMinor -eq 1000) "余额 1000"
$a2 = Auth $pan 5000 "POS"
Check "超余额 51" ($a2.responseCode -eq "51") "$($a2.responseMsg)"
$a3 = Auth $pan 600000 "POS"
Check "超单笔限额 61" ($a3.responseCode -eq "61") "$($a3.responseMsg)"
$a4 = Auth $pan 500 "ECOM"
Check "电商未超门槛直批" ($a4.result -eq "APPROVED") "$($a4.result)/$($a4.responseCode)"

Write-Host "== 直接授权扣卡与流水 =="
$before = (CardOf $masked).balanceMinor
$d1 = (Post2 "/api/bank/cards/authorize" (@{
      requestId    = "OPSD" + [DateTimeOffset]::Now.ToUnixTimeMilliseconds()
      cardNo       = $pan
      amountMinor  = 200
      currency     = "CNY"
      merchantName = "运营冒烟直连"
      channel      = "AUTH"
    } | ConvertTo-Json)).data
Check "直接授权批准" ($d1.result -eq "APPROVED") "$($d1.responseCode)"
Check "直接授权扣卡 2 元" (((CardOf $masked).balanceMinor) -eq ($before - 200)) "$before -> $((CardOf $masked).balanceMinor)"
$tx1 = Get2 "/api/bank/cards/$masked/txns?limit=10"
Check "卡流水记 AUTH 出账" (@($tx1 | Where-Object { $_.bizType -eq "AUTH" -and $_.direction -eq "DEBIT" -and $_.amountMinor -eq 200 }).Count -eq 1) "AUTH/DEBIT/200"

Write-Host "== 入金 =="
$bal0 = (CardOf $masked).balanceMinor
$up = (Post2 "/api/bank/cards/$masked/topup?amountMinor=10000&refNo=OPS001").data
Check "入金 100 元" ($up.balanceMinor -eq ($bal0 + 10000)) "$bal0 -> $($up.balanceMinor)"
$tx2 = Get2 "/api/bank/cards/$masked/txns?limit=10"
Check "卡流水记 TOPUP 入账" (@($tx2 | Where-Object { $_.bizType -eq "TOPUP" }).Count -eq 1) "TOPUP/CREDIT/10000"
$zero = Post2 "/api/bank/cards/$masked/topup?amountMinor=0"
Check "入金 0 被拦" ($zero -match "必须大于") "$zero"

Write-Host "== 冻结与销卡 =="
Post2 "/api/bank/cards/$masked/status?value=FROZEN" | Out-Null
$f1 = Auth $pan 100 "POS"
Check "冻结后 41" ($f1.responseCode -eq "41") "$($f1.responseMsg)"
Post2 "/api/bank/cards/$masked/status?value=ACTIVE" | Out-Null
Check "解冻后恢复" ((CardOf $masked).status -eq "ACTIVE") "ACTIVE"
Post2 "/api/bank/cards/$masked/status?value=CLOSED" | Out-Null
$c1 = Auth $pan 100 "POS"
Check "销卡后 14" ($c1.responseCode -eq "14") "$($c1.responseMsg)"

Write-Host "== 差错工单 =="
$tk = (Post2 "/api/bank/tickets" (@{
      category   = "CLEARING"
      sourceRef  = "OPS-REF-1"
      title      = "冒烟：清算报文被拒"
      detail     = "RJCT AM04"
      amountMinor = 120000
      currency   = "CNY"
      priority   = "P2"
    } | ConvertTo-Json)).data
Check "建单 OPEN" ($tk.status -eq "OPEN") $tk.ticketNo
Check "建单落营业日" ($tk.bizDate -ne $null) $tk.bizDate
$badCat = Post2 "/api/bank/tickets" (@{ category = "XX"; title = "非法类别" } | ConvertTo-Json)
Check "非法类别拦截" ($badCat -match "不支持的工单类别") "$badCat"
$noTitle = Post2 "/api/bank/tickets" (@{ category = "OTHER" } | ConvertTo-Json)
Check "空标题拦截" ($noTitle -match "标题不能为空") "$noTitle"
$asg = (Post2 "/api/bank/tickets/$($tk.ticketNo)/assign?assignee=%E5%BC%A0%E4%B8%89").data
Check "分派转 PROCESSING" ($asg.status -eq "PROCESSING") $asg.assignee
$early = Post2 "/api/bank/tickets/$($tk.ticketNo)/close"
Check "未解决不能关闭" ($early -match "只有已解决") "$early"
$res = (Post2 "/api/bank/tickets/$($tk.ticketNo)/resolve?resolution=%E5%B7%B2%E8%A1%A5%E5%A4%B4%E5%AF%B8%E9%87%8D%E5%8F%91").data
Check "解决写结论" ($res.status -eq "RESOLVED") $res.resolution
$cls = (Post2 "/api/bank/tickets/$($tk.ticketNo)/close").data
Check "关闭成功" ($cls.status -eq "CLOSED") "$($cls.closedAt)"
$sum = Get2 "/api/bank/tickets/summary"
Check "看板有 CLOSED 计数" ([int]$sum.CLOSED -ge 1) "CLOSED=$($sum.CLOSED)"

Write-Host "== 营业日与日切 =="
$d0 = Get2 "/api/bank/business-date"
Check "当前营业日 OPEN" ($d0.status -eq "OPEN") $d0.bizDate
$d1n = (Post2 "/api/bank/business-date/cut?operator=smoke").data
Check "日切开次日" ($d1n.bizDate -eq ([datetime]$d0.bizDate).AddDays(1).ToString("yyyy-MM-dd")) "$($d0.bizDate) -> $($d1n.bizDate)"
Check "次日带上一营业日" ($d1n.prevDate -eq $d0.bizDate) $d1n.prevDate
$hist = Get2 "/api/bank/business-date/history?limit=5"
Check "历史含已日切日" (@($hist | Where-Object { $_.bizDate -eq $d0.bizDate -and $_.status -eq "CUT" }).Count -eq 1) "CUT"
$d2 = (Post2 "/api/bank/business-date/cut?operator=smoke").data
Check "连续日切再开一天" ($d2.bizDate -eq ([datetime]$d1n.bizDate).AddDays(1).ToString("yyyy-MM-dd")) "$($d1n.bizDate) -> $($d2.bizDate)"

Write-Host ""
Write-Host ("结果：{0} 通过 / {1} 失败" -f $ok, $bad)
if ($bad -gt 0) { exit 1 }