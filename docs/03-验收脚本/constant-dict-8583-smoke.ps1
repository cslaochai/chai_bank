# chai_bank 冒烟：数据字典统一出口 / 枚举收口 / 8583 按字典真实组包
# 用法：pwsh -NoProfile -File constant-dict-8583-smoke.ps1 [-Base http://localhost:8096]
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
function PostJson($path, $obj) {
  try {
    Invoke-RestMethod "$Base$path" -Method Post -Headers $H -ContentType "application/json" -Body ($obj | ConvertTo-Json -Depth 8)
  } catch {
    $_.ErrorDetails.Message
  }
}

Write-Host "== 1. 数据字典统一出口" -ForegroundColor Cyan
$Dict = Get2 "/api/bank/meta/dicts"
$Groups = @($Dict.PSObject.Properties.Name)
Check "字典-分组数" ($Groups.Count -ge 19) ($Groups.Count.ToString() + " 组")
Check "字典-含授权结果" ($Groups -contains "AuthResult") "AuthResult"
Check "字典-含票据状态" ($Groups -contains "TicketStatus") "TicketStatus"
Check "字典-含报文类型" ($Groups -contains "MessageType") "MessageType"
$Empty = @($Groups | Where-Object { @($Dict.$_.items).Count -eq 0 })
Check "字典-每组非空" ($Empty.Count -eq 0) ("空组 " + $Empty.Count)
$NoLabel = @()
foreach ($g in $Groups) {
  foreach ($i in $Dict.$g.items) {
    if (-not $i.label -or -not $i.code) { $NoLabel += "$g/$($i.code)" }
  }
}
Check "字典-码值中文都齐全" ($NoLabel.Count -eq 0) ("缺 " + $NoLabel.Count)
$Approved = @($Dict.AuthResult.items | Where-Object code -eq "APPROVED")
Check "字典-授权批准有中文" ($Approved.label -eq "批准") $Approved.label
$Msg = @($Dict.MessageType.items | Where-Object code -eq "pacs.008")
Check "字典-报文类型用类型码" ($null -ne $Msg) $Msg.label
Check "字典-报文类型四条" (@($Dict.MessageType.items).Count -eq 4) ("4 条")
Check "字典-场次三个窗口" (@($Dict.SessionWindow.items).Count -eq 3) "DAYTIME/EOD/NEXT_DAY"
Check "字典-业务类型含清算付款" (@($Dict.BizType.items | Where-Object code -eq "CLEARING_SEND").Count -eq 1) "CLEARING_SEND"
Check "字典-业务类型含冲正" (@($Dict.BizType.items | Where-Object code -eq "REVERSAL").Count -eq 1) "REVERSAL"

Write-Host "== 2. 8583 按字典真实组包" -ForegroundColor Cyan
$Fields = @{
  "2"  = "4242424242424242"
  "3"  = "000000"
  "4"  = "000000012345"
  "7"  = "1215120000"
  "11" = "000123"
  "12" = "120000"
  "13" = "1215"
  "14" = "2812"
  "18" = "5411"
  "22" = "051"
  "25" = "00"
  "37" = "123456789012"
  "41" = "TERM0001"
  "42" = "MERCHANT0000001"
  "43" = "CHANGSHA TEST"
  "49" = "156"
  "52" = "1122334455667788"
  "55" = "9F2608AABBCCDDEEFF0011"
}
$Pack = (PostJson "/api/bank/network/8583/pack" @{ mti = "0200"; withMac = $true; fields = $Fields }).data
Check "组包-有报文" ($Pack.message.Length -gt 40) ("长度 " + $Pack.message.Length)
Check "组包-位图含次位图" ($Pack.bitmap.Length -eq 32) $Pack.bitmap
Check "组包-MTI 正确" ($Pack.message.StartsWith("0200")) $Pack.message.Substring(0, 4)
Check "组包-打上 DE128 MAC" ($Pack.mac.Length -eq 16) $Pack.mac
Check "组包-字节数与报文一致" ($Pack.bytes -eq $Pack.message.Length) $Pack.bytes.ToString()
Check "组包-金额按定长左补 0" ($Pack.message.Contains("000000012345")) "DE4 定长 12"
Check "组包-商户名按定长右补空格" ($Pack.message.Contains("CHANGSHA TEST")) "DE43 定长 40"
Check "组包-二进制域不带长度前缀" ($Pack.message.Contains("1561122334455667788")) "DE52 8 字节"
Check "组包-变长二进制带三位长度" ($Pack.message.Contains("0119F2608AABBCCDDEEFF0011")) "DE55 LLLVAR 10 字节"
Check "组包-商户号按定长补齐" ($Pack.message.Contains("MERCHANT0000001")) "DE42 15 位"

Write-Host "== 3. 解包与 MAC 校验" -ForegroundColor Cyan
$Hex = (PostJson "/api/bank/network/8583/parse" @{ message = $Pack.hex; verifyMac = $true }).data
Check "解包-hex 能还原 MTI" ($Hex.mti -eq "0200") $Hex.mti
Check "解包-hex MAC 通过" ($Hex.macValid -eq $true) $Hex.macValid
Check "解包-PAN 还原" ($Hex.fields."2".value -eq "4242424242424242") $Hex.fields."2".value
Check "解包-金额还原" ($Hex.fields."4".value -eq "000000012345") $Hex.fields."4".value
Check "解包-IC 数据还原" ($Hex.fields."55".value -eq "9F2608AABBCCDDEEFF0011") $Hex.fields."55".value
Check "解包-商户名去尾部空格" ($Hex.fields."43".value -eq "CHANGSHA TEST") "'" + $Hex.fields."43".value + "'"
Check "解包-域名称来自字典" ($Hex.fields."2".name -like "*PAN*") $Hex.fields."2".name
Check "解包-域个数与组包一致" (@($Hex.fields.PSObject.Properties).Count -eq 18) (@($Hex.fields.PSObject.Properties).Count)

$Text = (PostJson "/api/bank/network/8583/parse" @{ message = $Pack.message; verifyMac = $true; format = "text" }).data
Check "解包-可读报文 MAC 通过" ($Text.macValid -eq $true) $Text.macValid
$Auto = (PostJson "/api/bank/network/8583/parse" @{ message = $Pack.message; verifyMac = $true }).data
Check "解包-自动判别可读报文" ($Auto.mti -eq "0200") ("自动 MTI " + $Auto.mti)

$Tampered = $Pack.message.Replace("000000012345", "000000012346")
$Tamper = (PostJson "/api/bank/network/8583/parse" @{ message = $Tampered; verifyMac = $true; format = "text" }).data
Check "解包-改一位 MAC 报警" ($Tamper.macValid -eq $false) $Tamper.macValid
Check "解包-改一位金额已变" ($Tamper.fields."4".value -eq "000000012346") $Tamper.fields."4".value

Write-Host "== 4. 组包入参校验" -ForegroundColor Cyan
$NoMac = (PostJson "/api/bank/network/8583/pack" @{ mti = "0100"; withMac = $false; fields = @{ "2" = "4242424242424242"; "3" = "000000"; "4" = "000000000100" } }).data
Check "校验-不打 MAC 时无 MAC" ([string]::IsNullOrEmpty($NoMac.mac)) "'" + $NoMac.mac + "'"
Check "校验-不打 MAC 时位图只有主位图" ($NoMac.bitmap.Length -eq 16) $NoMac.bitmap
$DefMti = (PostJson "/api/bank/network/8583/pack" @{ fields = @{ "3" = "000000" } }).data
Check "校验-默认 MTI 走配置" ($DefMti.mti -eq "0200") $DefMti.mti
$Unknown = PostJson "/api/bank/network/8583/pack" @{ fields = @{ "150" = "1" } }
Check "校验-未定义域被拦" ($Unknown -match "不在字典内") "$Unknown"
$TooLong = PostJson "/api/bank/network/8583/pack" @{ fields = @{ "4" = "12345678901234" } }
Check "校验-超定长被拦" ($TooLong -match "超过定长") "$TooLong"
$NotNum = PostJson "/api/bank/network/8583/pack" @{ fields = @{ "4" = "00000001AB45" } }
Check "校验-数字域填字母被拦" ($NotNum -match "是数字域") "$NotNum"
$OddBin = PostJson "/api/bank/network/8583/pack" @{ fields = @{ "52" = "112233445566778" } }
Check "校验-二进制奇数位被拦" ($OddBin -match "长度须为偶数") "$OddBin"
$BadMti = PostJson "/api/bank/network/8583/pack" @{ mti = "20" ; fields = @{ "3" = "000000" } }
Check "校验-MTI 非四位被拦" ($BadMti -match "MTI 必须是 4 位数字") "$BadMti"

Write-Host "== 5. 枚举收口口径一致" -ForegroundColor Cyan
$Sessions = Get2 "/api/bank/clearing/sessions"
if (@($Sessions).Count -gt 0) {
  Check "场次-截止时间取自配置" (@($Sessions | Where-Object { $_.cutTime -eq "16:30" -or $_.cutTime -eq "20:00" -or $_.cutTime -eq "23:59" }).Count -ge 1) (($Sessions | Select-Object -First 1).windowCode + " " + ($Sessions | Select-Object -First 1).cutTime)
  $BadWindow = @($Sessions | Where-Object { $_.windowCode -notin @("DAYTIME", "END_OF_DAY", "NEXT_DAY") })
  Check "场次-窗口类型都在枚举内" ($BadWindow.Count -eq 0) ("异常 " + $BadWindow.Count)
} else {
  Check "场次-今日已初始化" $false "无场次，先跑 session-sign-sla-smoke"
}

$Deliveries = Get2 "/api/bank/settle/deliveries/summary"
$DeliveryKeys = @($Deliveries.PSObject.Properties.Name)
$BadDelivery = @($DeliveryKeys | Where-Object { $_ -notin @("PENDING", "SENT", "ACKED", "FAILED") })
Check "投递-汇总键都在枚举内" ($BadDelivery.Count -eq 0) ($DeliveryKeys -join ",")

$Tickets = @(Get2 "/api/bank/tickets?page=1&size=200")
$BadTicket = @($Tickets | Where-Object { $_.status -notin @("OPEN", "PROCESSING", "RESOLVED", "CLOSED") })
Check "工单-状态都在枚举内" ($BadTicket.Count -eq 0) ("异常 " + $BadTicket.Count)
$BadPrio = @($Tickets | Where-Object { $_.priority -notin @("P1", "P2", "P3") })
Check "工单-优先级都在枚举内" ($BadPrio.Count -eq 0) ("异常 " + $BadPrio.Count)

$Cards = @(Get2 "/api/bank/cards?page=1&size=200")
$BadCard = @($Cards | Where-Object { $_.status -notin @("ACTIVE", "FROZEN", "CLOSED") })
Check "卡片-状态都在枚举内" ($BadCard.Count -eq 0) ("异常 " + $BadCard.Count)

$Page = Get2 "/api/portal/accounts/6217000000000001/txns?page=1&size=200"
$BizCodes = @($Dict.BizType.items | ForEach-Object { $_.code })
$BadBiz = @($Page.records | Where-Object { $BizCodes -notcontains $_.bizType })
Check "流水-业务类型都在枚举内" ($BadBiz.Count -eq 0) ("异常 " + (($BadBiz | Select-Object -First 3 | ForEach-Object { $_.bizType }) -join ","))

$Cbs = @(Get2 "/api/bank/cards/chargebacks?page=1&size=200")
if ($Cbs.Count -gt 0) {
  $CbCodes = @($Dict.ChargebackStatus.items | ForEach-Object { $_.code })
  $BadCb = @($Cbs | Where-Object { $CbCodes -notcontains $_.status })
  Check "拒付-状态都在枚举内" ($BadCb.Count -eq 0) ("异常 " + $BadCb.Count)
  $StageCodes = @($Dict.ChargebackStage.items | ForEach-Object { $_.code })
  $BadStage = @($Cbs | Where-Object { $StageCodes -notcontains $_.stage })
  Check "拒付-阶段都在枚举内" ($BadStage.Count -eq 0) ("异常 " + $BadStage.Count)
}

Write-Host ""
Write-Host "== 看板走势 =="
$Trend = Get2 "/api/portal/stats/trend?days=7"
Check "走势-默认 7 天" ($Trend.days -eq 7 -and $Trend.points.Count -eq 7) ("$($Trend.days) 天 / $($Trend.points.Count) 点")
Check "走势-末位是今天" ($Trend.points[-1].date -eq (Get-Date).ToString("yyyy-MM-dd")) $Trend.points[-1].date
$p0 = $Trend.points[0]
$fields = @("date", "authCount", "authApproved", "authAmountMinor", "clearingCount", "clearingAmountMinor", "creditMinor", "debitMinor")
$missing = @($fields | Where-Object { $p0.PSObject.Properties.Name -notcontains $_ })
Check "走势-点位字段齐" ($missing.Count -eq 0) ($fields -join ",")
$BadAuth = @($Trend.points | Where-Object { $_.authApproved -gt $_.authCount })
Check "走势-通过数不超请求数" ($BadAuth.Count -eq 0) ("异常 " + $BadAuth.Count)
$Big = Get2 "/api/portal/stats/trend?days=999"
Check "走势-天数钳到 30" ($Big.days -eq 30 -and $Big.points.Count -eq 30) ("$($Big.days) 天")

Write-Host ""
Write-Host ("合计 通过 {0} / 失败 {1}" -f $ok, $bad) -ForegroundColor ($(if ($bad -eq 0) { "Green" } else { "Red" }))
if ($bad -gt 0) { exit 1 }