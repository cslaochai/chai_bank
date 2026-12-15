<p align="center">
  <img src="source/front/public/brand/logo.svg" alt="ChaiBank" width="72" height="72" />
</p>

<h1 align="center">chai_bank</h1>

<p align="center">银行端模拟系统，ChaiPay 支付平台的下游</p>

<p align="center">
  <img alt="Java" src="https://img.shields.io/badge/Java-21-orange.svg">
  <img alt="Spring Boot" src="https://img.shields.io/badge/Spring%20Boot-3.3.6-6DB33F.svg">
  <img alt="Vue" src="https://img.shields.io/badge/Vue-3.5-42B883.svg">
  <img alt="MySQL" src="https://img.shields.io/badge/MySQL-8-4479A1.svg">
  <img alt="MyBatis-Plus" src="https://img.shields.io/badge/MyBatis--Plus-3.5.7-red.svg">
  <img alt="License" src="https://img.shields.io/badge/License-Private-lightgrey.svg">
</p>

<p align="center">
  <a href="#项目简介">简介</a> ·
  <a href="#功能模块">功能模块</a> ·
  <a href="#技术栈">技术栈</a> ·
  <a href="#系统架构">架构</a> ·
  <a href="#目录结构">目录</a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#配置说明">配置</a> ·
  <a href="#已知限制">限制</a> ·
  <a href="#联系与许可">联系</a>
</p>

## 项目简介

chai_bank 是一套银行端模拟系统，独立部署（端口 8096，独立库），不依赖也不改动 chaipay。ChaiPay 的清算入账、商户出款、卡授权请求都打到它这里，用来联调和演示一条完整的支付链路：平台下单 → 发卡行授权 → 3DS 验证 → 请款 → 清算入账 → 银行对账。

一套系统里跑两家法人：`CHB-CN` 境内分行（人民币，BIN `424242`）与 `CHB-SG` 境外分行（离岸 USD，BIN `535353`）。卡走哪家由 BIN 决定，账户用 `org_no` 区分，两家资金不串用。

| 维度 | 现状 |
|---|---|
| 后端 | 8 个 Maven 模块，单一可部署单元 |
| 管理端 | 19 个页面 + 登录：总览、账户与流水、转账与复核、批量代发、操作员与权限、冻结与止付、结售汇、定期存款、出款、对账单、记账分录、卡授权监控、卡片管理、网络与清算、跨境清算、拒付处理、运营与日终、监管报送、接口密钥 |
| 数据库 | MySQL 8，43 张表 / 27 个建表脚本，主键统一雪花号 |
| 接口 | 网银面 `/api/portal/**`（Bearer 令牌）、机机面 `/api/bank/**`（合作方签名验签） |
| 存量数据 | 2 家法人、6 个账户、6 家清算成员、1382 条记账分录、86 笔卡授权 |

## 功能模块

**账户与流水**：备付金户（人民币/美元）、结算资金池、营运户；余额与可用余额分开，每笔流水带记账后余额，能逐笔还原任意时点的账。

**复式记账**：一条流水生成借贷两腿分录，资产科目「存放同业款项」对负债科目「单位活期存款」，另提供科目试算平衡表和借贷合计，用于验证是否平账。

**出款**：受理即扣账（同时减余额与可用、写 DEBIT 流水），受理 2 秒转处理中、6 秒出终态；退汇反向入账并写 `PAYOUT_RETURN` 流水。退汇规则确定性可回归：收款账号尾号 `99` → R01 账户不存在，金额能被 97 整除 → R02 收款行退回。

**对账单与对账文件**：日终对账单按期初加当日借贷重算，期初取该日之前最后一笔流水的记账后余额，同账户同日重复生成即覆盖；对账文件给 ChaiPay 下载比对。

**卡授权与 3DS**：ISO 8583 授权请求，按 BIN 路由法人，确定性应答（卡尾 `0000`→14、`0002`→51、`0005`→05、`0091`→91，超单笔 5000 元→61）；电商交易 ≥1000 元或境外法人一律转 3DS 挑战，认证通过后回填原授权号，不重发授权。支持预授权、请款、撤销。

**网络管理（ISO 8583）**：0800/0810 组包与解包，DE64 MAC 走 ISO 9797-1 算法 3，管理码覆盖签约 `001001`、回声 `001301`、密钥交换 `001161`、签退 `001201`；MAC 复算按「解包剔除 DE64 后重打」口径，改一位即失败。

**VSS 清算文件**：按法人 + 币种 + 业务日生成三段式清算文件（`HDR` / `TC05` 明细 / `TRL`），带笔数、借贷合计、净额与校验值，同口径重复生成覆盖重算。

**跨境清算报文（ISO 20022）**：`pacs.008` 客户汇款 → 自动回 `pacs.002` 状态 → `camt.056` 退汇，报文全文落库、HMAC 鉴别码、状态机 `PDNG → ACSC / RJCT`；拒绝与退汇带原因码（AC01/AC04/AM04/BE01…）。

**多边净额轧差**：日终按清算日 + 币种把已清算报文按成员拆成应收/应付，压成净额；全体净额之和必须为零，不为零直接拒绝出批次；批次可确认结算。

**清结算落账**：报文清算成功即动账，付款成员在本行有清算账户就扣账（`CLEARING_SEND`）、收款成员有账户就入账（`CLEARING_RECEIVE`），轧差结算按净额划拨（`CLEARING_NET`），退汇原路冲回（`CLEARING_RETURN`）；扣不动按 `AM04 余额不足` 拒绝报文。流水落库后由记账域自动补分录，试算平衡始终闭合。对端是境外同业（本行没有它的账户）时不记本行账，头寸挂清算机构，只在报文层留痕。

**日间流动性与排队**：扣账分三态——余额够直接付（`PAID`）、余额不够但在「余额 + 日间透支额度」内走透支（`OVERDRAFT`，账户余额可为负）、都不够则报文挂 `PDNG` 进 `bank_clearing_queue` 排队；调度器每 5 秒重试扣账，放得出就转 `ACSC` 并补回执，挂满 120 分钟仍放不出按排队超时撤销回 `RJCT`。透支额度配在清算成员上，境内法人与 ChaiPay 各一份。

**调查与回执（camt.029）**：发起 `camt.056` 退汇后自动回一条 `camt.029` 调查结果，`OrgnlMsgId` 指回退汇报文；按 `bizMsgId` 能拉出 `pacs.008 → camt.056 → camt.029` 整条链。

**卡组织拒付**：发卡行按原授权发起拒付（原因码 13.1/13.2/13.3/13.6/13.7/12.6），受理时先冻结收单行可用头寸，收单行接受即收单行账户出账、发卡行清算资金池入账、持卡人卡片回补，三腿一次事务；申驳则阶段转 `REPRESENTMENT` 并解冻不动账，仲裁胜诉才动账、败诉关闭；拒付报文按 8583 域拼 JSON 落库并带 MAC，答复期限发起日 + 7 天。

**卡 BIN 与卡片**：卡段按 BIN 归到境内/境外法人，开卡生成符合 Luhn 的 16 位卡号，明文只在应答里回一次，库里只留 SHA-256 与掩码；授权按卡片实时校验（冻结 41、销卡 14、过期 54、币种 13、超单笔 61、余额或额度不足 51），预授权只校验不扣卡、请款才扣，直接授权当场扣；卡侧每笔 AUTH/REFUND/TOPUP 都写 `bank_card_txn`，卡片页可直接查流水与入金。

**营业日与日切**：账务按营业日归集，日切把当日置 `CUT` 并开次日，`prev_date` 串成营业日链；工单等运营单据落营业日，便于按日复盘。

**差错工单**：清算失败、退汇、拒付、对账不平这类需要人跟的单子统一进 `bank_exception_ticket`，状态 `OPEN → PROCESSING → RESOLVED → CLOSED`，解决必须写结论、未解决不能关闭，看板按状态计数；建单即按优先级给答复时限（P1 2 小时 / P2 8 小时 / P3 24 小时），调度器每分钟扫一遍，超期打标记，看板单列超期数。

**清算场次（批量时点）**：一天切三场——日间实时 `SS+日期+D`（截止 16:30）、日终批量 `E`（20:00）、次日 `N`（23:59），报文提交时打上场次号，回执与退汇跟随原场次；场次页按场看笔数与金额，关场统计落库，关场后新报文自动顺延到下一开放场。

**报文非对称签名**：除 HMAC 鉴别码外，每份 ISO 20022 报文用 ECDSA P-256 私钥签名（`signature` 列），公钥经 `/api/bank/clearing/signing-key` 公布并给指纹，可按报文号复验，改一个字符即失败；密钥写在配置里，重启后旧报文仍可验。

**签名与密钥**：银行响应统一用 ECDSA P-256 私钥签名，公钥通过 `/api/bank/signing-key` 公布，ChaiPay 侧反向验签；机机接口带 `X-Partner-Id` 走合作方密钥验签。

**签名密钥轮换**：密钥带版本存 `bank_signing_key`，首次启动把配置密钥落成 v1，轮换时生成新对升版本、旧对停用但保留公钥；报文记 `sign_key_version`，验签按版本取钥，轮换后历史报文照样能验。

**监管报送**：pacs.008 清算成功时按金额自动生成大额待报记录（阈值默认 200 万元，同报文只报一次），可疑交易人工登记并写可疑点；状态 `PENDING → SUBMITTED → ACCEPTED`，重复报送与越级受理都会被拦。

**反洗钱拆分规则**：同一付款账号当日多笔、每笔都压在大额阈值之下、合计过阈值（默认 5 笔起）即判疑似拆分汇款，自动生成可疑待报记录；`refNo` 按「AML + 日期 + 账号后四位」去重，同账号同日不重复报，调度每小时跑一次也可手动触发。

**清算文件更正重出**：卡组织当天发现明细有误可重出更正版，版本号 +1、批次号带 `-R2` 后缀，旧版本置 `SUPERSEDED`，已入账的版本不受影响；文件页能看版本与批次号，重出后照常走投递。

**清算文件投递与回执**：文件生成只算一半，还要登记投递、拿到对方回执才算闭环。状态 `PENDING → SENT → ACKED`，失败记原因可重投并累加次数，未投递不能回执、已回执不能重投，越级直接拒。

**报表导出**：清算报文、差错工单、监管报送三张表都能导 CSV，UTF-8 带 BOM，Excel 打开不乱码，界面按钮与 `*.csv` 接口共用同一套导出逻辑。

**卡组织字典**：8583 域定义落表，域号、类型、长度、场景、必填都从字典取，组包与解析同一个口径；拒付原因码按品牌落表，带答复时限与是否可申驳，拒付发起时按字典取原因名和时限，标了不可申驳的码直接拒绝申驳。

**差错冲正（红字）**：账做错了不用改原流水，按原流水生成一笔反向红字流水（`REVERSAL`，`refNo` 指回原流水），余额原路冲回，记账域随后补两腿红字分录，试算平衡照样闭合；同一笔只能冲一次，红字流水本身不能再冲。

**多币种集中清算**：一个法人可能同时跑人民币和美元两条腿，清算页按币种分别统计当日 `pacs.008` 的已清算、处理中、已拒绝笔数与金额，净头寸只算已清算减已拒绝，不做汇率折算。

**8583 按字典真实组包**：域长度与类型全部读 `bank_iso8583_field`——定长数字左补 0、字符右补空格，`LLVAR` 两位长度前缀、`LLLVAR` 三位长度前缀，二进制域（DE52、DE55）长度按字节算、值走十六进制，用到的域超过 64 个自动补次位图；`withMac=true` 按 ISO 9797-1 算法 3 打 DE128 MAC。网络页能直接组包、解包、改一位看 MAC 报错，报文既给可读串也给 hex，对端拿去就能发。

**数据字典统一出口**：码值与中文名只在 `Enums` 维护一处，`/api/bank/meta/dicts` 一次性吐出 33 个枚举的 `code + label`，前端 `lib/dict.js` 全局拉一次，工单状态、拒付阶段、票据状态、卡状态、报文类型都不再各页各写一份映射；组包、报表、页面渲染用的是同一套口径。

**常量收口**：截止时间、SLA 小时、MAC 密钥、默认 MTI、转账限额与手续费、清算发起成员这类会变的参数全部进 `application.yml`（`chaibank.session.cut.*`、`chaibank.ticket.sla.*`、`chaibank.network.*`、`chaibank.transfer.*`），状态、类型、优先级全部走枚举，service 里不再出现裸字符串。
**转账与双人复核**：网银录入指令后按金额分流——低于免复核阈值（默认 5 万元）直接执行，达到阈值必须他人复核；复核人等于录入人、非录入人撤销、非待复核态复核、重复录入一律拦下，每一步 `SUBMIT / APPROVE / REJECT / CANCEL` 都留痕。行内转账当场两腿记账（付款户 `DEBIT`、收款户 `CREDIT`、手续费入营运户），跨行与跨境先把款项收进本行清算户，再交给清算域发 `pacs.008`，跨境按账户币种自动切境内/境外法人发起。收款人簿按法人隔离，同账号同行号唯一，被引用一次累加一次使用次数。

**批量代发**：代发工资、批量付款、批量退款统一走批次——明细可从 Excel 直接粘贴，后端按「户名,账号,开户行,金额」逐行解析并逐行给校验结论，不合规行标红、提交时剔除；一批只审一次，合计过阈值要他人复核。执行时每笔明细落一条转账指令，记账、报文、限额与单笔转账同一口径，但每笔跑独立事务，一笔失败（账号销户、余额不足）只废自己那一行，同批其他行照常入账，批次落到 `PARTIAL_FAILED` 并逐行写失败原因；回执 CSV 带批次头与每笔指令号，可直接给客户对账。
**操作员与权限**：制单、复核不再自由填字符串，全部挂到 `bank_operator` 在册人员——角色 `MAKER / CHECKER / ADMIN` 决定能不能录、能不能批，`bank_operator_account` 决定能不能从某个户付款，单笔与单日限额按人算（与账户维度日累计各算一遍，两道都过才放行）。同人复核、停用或锁定的人办理业务、未授权账户出款都在入口拦下；操作员页可增删改、启停、整体替换账户授权，角色和状态的中文名走同一套数据字典。`operator-permission-smoke.ps1` 39 项覆盖角色牵制、限额与账户授权。

**登录即操作员**：网银登录先查 `bank_operator`，在册人员用自己的口令进系统，姓名、部门、角色都取自操作员表（`MAKER→OPERATOR`、`CHECKER→CHECKER`、`ADMIN→ADMIN`），查不到才回落原 `bank_user`。前端按角色过滤菜单，操作员管理、冻结止付、接口密钥三页只对管理员开放，其余人看不到入口；顶栏带角色胶囊。`login-role-smoke.ps1` 22 项覆盖四种身份登录、角色映射、错口令、停用启用与口令重置。

**结售汇**：客户与银行换汇，结汇走现汇买入价、购汇走现汇卖出价，牌价按币对留时间档，成交把当时的价一并落表，事后复算不受牌价变动影响。一笔成交只动两个账户各一次——外币户与人民币户同一事务进出，手续费并进人民币腿，结汇到手扣费、购汇付出加费，余额与流水始终对得上。外币户冻结或销户、币种与币对不符、两个账户填成同一个、低于起做额或超单笔上限全在入口拦下。`fx-smoke.ps1` 33 项覆盖牌价买卖价关系、结汇购汇折算与手续费、两户余额联动、7 类异常拦截与汇总过滤。
**冻结与止付**：全额冻结把账户置 FROZEN、动账只进不出（入账 SQL 允许 ACTIVE 与 FROZEN，扣账只认 ACTIVE）；部分冻结只占可用余额、账面不动，解冻原额加回；止付余额与可用都不动，只在出款入口按登记拦。转账、批量代发、出款三条路径共用一套出款前校验，同一账户可叠加多条登记，解冻全额时若还有别的全额未解先拦一次。带有效期的登记由 `FreezeExpireJob` 每分钟扫一次自动解冻。`freeze-smoke.ps1` 31 项覆盖三种冻结、只收不付、重复冻结、重复解冻与解冻后链路恢复。
**看板走势**：首页按自然日切近 7 / 14 / 30 天，授权笔数与通过笔数、授权与清算金额、出入账、清算报文笔数四张图，末位是今天；数据来自 `/api/portal/stats/trend`，一天一次聚合，图表是手写 SVG，悬停出当日明细，不引前端图表库。
**监控**：`/actuator/health` 探活、`/actuator/prometheus` 出指标，带 `application=chaibank-server` 标签，可直接接 Prometheus + Grafana 看 JVM、HTTP 与业务积压。

## 技术栈

### 后端

| 技术 | 版本 | 用途 |
|---|---|---|
| Java | 21 | 运行时 |
| Spring Boot | 3.3.6 | 容器与自动装配，端口 8096 |
| MyBatis-Plus | 3.5.7 | 实体映射与查询，雪花主键 `ASSIGN_ID` |
| MySQL | 8 | 库 `chaibank`（与 chaipay 同实例、独立 schema） |
| Spring Actuator | 随 Boot | `/actuator/health`，冒烟脚本探活 |
| Lombok | 随 Boot | 实体样板代码 |

### 前端

| 技术 | 版本 | 用途 |
|---|---|---|
| Vue | 3.5 | 组合式 API + `<script setup>` |
| Vite | 5.4 | 开发服务器 5179 |
| Element Plus | 2.9 | 表格、表单、弹窗、菜单 |
| vue-router | 4.5 | hash 路由，9 个业务页 + 登录守卫 |
| axios | 1.7 | 统一请求封装，自动带令牌，401 跳登录 |

### 数据

| 项 | 口径 |
|---|---|
| 表数量 | 43 张 / 27 个脚本（`docs/01-初始化DDL/01` → `27`，19 为加列与索引、20 为字典表、21 转账与复核、22 批量代发、23 操作员与权限、24 账户冻结、25 操作员口令、26 结售汇、27 定期存款） |
| 主键 | `bigint` 雪花号，应用侧生成，列上不带 `AUTO_INCREMENT` |
| 金额 | `bigint` 分，不用小数；报文金额按币种格式化两位小数 |
| 枚举 | 落 `varchar`，不建 MySQL 原生 `ENUM` |
| 字符集 | `utf8mb4`，引擎 `InnoDB` |

## 系统架构

后端是 9 个模块的模块化单体，单进程部署，模块之间只走接口。

| 模块 | 职责 |
|---|---|
| chaibank-core-common | 统一返回、异常处理、枚举、雪花发号、Jackson/MyBatis-Plus 配置 |
| chaibank-ms-org | 法人（境内/境外）、BIC、BIN 段、清算主账户 |
| chaibank-ms-account | 账户、流水、复式记账、网银用户、期初补数 |
| chaibank-ms-acquiring | 卡授权、3DS、ISO 8583 组包与 MAC、VSS 清算文件、0800 网管 |
| chaibank-ms-statement | 日终对账单、对账文件与 CSV |
| chaibank-ms-transfer | 出款指令与状态机；跨境清算报文（pacs.008/002、camt.056）与多边轧差 |
| chaibank-ms-ops | 营业日与日切、差错工单 |
| chaibank-ms-portal | 网银接口、机机接口、令牌、合作方密钥与响应签名 |
| chaibank-web | 启动模块与配置（8096） |

一笔钱走过的顺序：ChaiPay 清算跑批 → 调 `POST /api/bank/settle/credit` 入账（按批次号幂等）→ 银行记流水与分录 → 日终出对账单、清算文件 → 跨境汇款走 `pacs.008` 报文、日终轧差只结差额。

## 目录结构

```
chai_bank/
├── source/
│   ├── back_end/                Maven 聚合根，9 个模块
│   │   ├── chaibank-core-common/
│   │   ├── chaibank-ms-*/
│   │   └── chaibank-web/        启动模块，端口 8096
│   └── front/                   Vue 3 网银端，端口 5179
└── docs/
    ├── 01-初始化DDL/            27 个脚本，43 张表
    ├── 02-接口清单.md           五十二章，含报文、清算文件、卡片、运营、转账、代发、操作员权限、登录角色、结售汇与定期存款
    ├── 03-三本账对接.md         平台账 / 通道账 / 银行账怎么对上
    ├── 03-验收脚本/             clearing-smoke / chargeback-smoke / ops-card-smoke / session-sign-sla-smoke / compliance-key-smoke / aml-delivery-export / dictionary-reversal-report / transfer-approval-smoke / batch-payment-smoke / operator-permission-smoke / freeze-smoke / login-role-smoke / fx-smoke / time-deposit-smoke / constant-dict-8583-smoke
    └── shots/                   页面截图
**定期存款**：本金从活期户转到定期，开立时锁定当时利率，到期按锁定利率结息、未到期按活期利率按实际天数算；到期不自动回活期，状态转「已到期」等客户来取，约定了自动转存的利息当期入活期、本金续存并生成新存单。本金与利息分两条流水入账，账户流水上能分清哪笔是本金、哪笔是息。外币户、低于起存额、没有该期限产品、可用不足、重复支取全在入口拦下。`time-deposit-smoke.ps1` 35 项覆盖利率档、开立扣款、利息公式、提前支取、到期支取、自动转存与回拨校验。
```

## 快速开始

环境：JDK 21、Maven 3.6+、Node 18+、MySQL 8。

```powershell
# 1. 建表：按 docs/01-初始化DDL 下文件编号顺序执行 01 → 10

# 2. 后端
cd source\back_end
mvn -o package -DskipTests
java -jar chaibank-web\target\chaibank-web-1.0.0.jar

# 3. 前端
cd source\front
npm install
npm run dev
```

| 入口 | 地址 |
|---|---|
| 网银端 | http://localhost:5179 |
| 后端 | http://localhost:8096 |
| 健康检查 | http://localhost:8096/actuator/health |

登录账号 `admin / bank123`（另有 `wangfang / bank123`）。在册操作员 `chen|li|sun|wang / bank123` 直接用网银口令登录，角色取自操作员表。演示卡：境内 `4242424242424242`、境外 `5353535353535353`，有效期 `1230`，3DS 口令固定 `123456`。

清算与轧差回归：

```powershell
pwsh -NoProfile -File docs\03-验收脚本\clearing-smoke.ps1
```

## 配置说明

配置集中在 `source/back_end/chaibank-web/src/main/resources/application.yml`。

| 配置项 | 值 | 说明 |
|---|---|---|
| `server.port` | 8096 | 后端端口 |
| `spring.datasource.url` | 内网 MySQL 实例的 `chaibank` 库 | 与 chaipay 同实例、独立 schema |
| `chaibank.signing.private-key` / `public-key` | ECDSA P-256 | 响应签名密钥，演示明文，生产走 HSM |
| `chaibank.api-signature.enforce` | `${CHAIBANK_SIGN_ENFORCE:false}` | 机机接口是否强制验签 |
| `chaibank.network.mac-key` | 16 字节十六进制 | ISO 8583 DE64 MAC 密钥 |
| `chaibank.clearing.mac-key` | 32 位 | 跨境报文鉴别码密钥 |
| `chaibank.token-secret` | `${CHAIBANK_TOKEN_SECRET:…}` | 网银令牌签名密钥，8 小时有效 |
| `chaibank.payout-tick-ms` | 3000 | 出款推进调度间隔 |
| `chaibank.transfer.*` | 限额、手续费、默认收款行与法人 | 转账与双人复核的可变参数 |
| `chaibank.batch.*` | 单批条数、单条与整批上限 | 批量代发 |
| `chaibank.operator.*` | 默认限额、默认法人、是否校验账户授权 | 操作员与权限 |
| `chaibank.fx.*` | 默认币对、费率、起做额、单笔上限、默认账户、点差与仿真波动 | 结售汇 |

前端开发代理见 `source/front/vite.config.js`，`/api` 转发到 8096。

## 已知限制

- 渠道与发卡行规则全部内置：授权应答、退汇、拒绝原因都按卡号/金额确定性生成，没有参数化配置表
- 轧差结算按净额在本行账户间划拨，不生成大额支付报文，也不回调 chaipay 记账
- 清算文件与对账单只有落地文本/CSV，没有 FTP/SFTP 推送，也没有 PDF
- 未建 CA，机构间身份靠公私钥对；演示密钥明文写在配置里
- 库名 `chaibank`、Java 包 `com.chaibank` 已与目录/模块统一
- 单机单库，没有分库分表，也没有做多活与灾备
- 前端不引图表库：看板四张走势图是手写 SVG（`components/TrendChart.vue`），只用柱/折线与悬停浮层，没有饼图、热力图和地图

## 联系与许可

- **作者**：隔壁老柴（GitHub [@cslaochai](https://github.com/cslaochai)）
- **邮箱**：1043188782@qq.com
- **问题反馈**：优先提交 Issue，内部协作者可通过 Gitea 仓库联系
- **License**：私有项目，保留所有权利
