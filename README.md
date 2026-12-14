# ChaiBank

银行侧仿真：备付金账户、出款、日终对账单、卡授权。给 ChaiPay 当"第三本账"用——平台记账、通道对账、银行实账。

独立工程，独立库 `chaibank`，独立端口 8096，不依赖也不改动 chaipay。

一套系统里跑两家法人：**CSB-CN 境内行**（人民币，BIN 424242）与 **CSB-SG 境外行**（离岸，BIN 535353）。卡走哪家由 BIN 段决定，账户挂哪家用 `org_no` 区分，两家资金互不串用。

## 工程结构

与 ChaiPay 同构：父 pom 聚合，领域一个模块，启动壳一个模块。

| 模块 | 职责 |
| --- | --- |
| `chaibank-core-common` | 统一返回体、异常处理、枚举、雪花发号、Jackson/MyBatis-Plus 配置 |
| `chaibank-ms-org` | 法人（境内/境外）、BIN 段、清算主账户 |
| `chaibank-ms-account` | 账户、流水、网银用户、期初补数 |
| `chaibank-ms-acquiring` | 卡授权、3DS 挑战、按 BIN 路由法人 |
| `chaibank-ms-statement` | 日终对账单与 CSV |
| `chaibank-ms-transfer` | 出款指令、状态机推进、退汇 |
| `chaibank-ms-portal` | 网银接口与机机接口 |
| `chaibank-web` | 启动壳（8096） |

## 跑起来

后端（8096）：

```
cd source\back_end
mvn -o package -DskipTests
java -jar chaibank-web\target\chaibank-web-1.0.0.jar
```

前端（5179）：

```
cd source\front
npm install
npm run dev
```

浏览器开 http://localhost:5179 ，账号 `admin / bank123`（另有 `wangfang / bank123`）。

建库先执行 `docs\01-初始化DDL\01-chaibank-银行核心.sql`（6 表 + 4 户 + 2 用户），再执行 `02-双法人扩展.sql`（`bank_org` + 三张表的 `org_no`）。

## 账怎么走

- 受理即扣账：出款一提交就减 `balance` 与 `available`，同时写一条 DEBIT 流水；退汇再反向 `addBalance` 并写 CREDIT（`PAYOUT_RETURN`）。看流水就能判断"钱到底走没走"。
- 出款推进：`PayoutScheduler` 每 3 秒 tick，ACCEPTED →（2 秒）PROCESSING →（6 秒）SUCCESS/RETURNED。退汇规则是确定性的，方便回归：收款账号尾号 `99` → R01 收款账户不存在；金额能被 97 整除 → R02 收款行退回。
- 授权规则同样确定性：卡尾 `0000`→14、`0002`→51、`0005`→05、`0091`→91；金额 >5000 元→61；ECOM 且 ≥1000 元→THREE_DS，需调 `POST /api/bank/cards/auth/{authNo}/challenge?approve=`。
- 两家法人规则不同：境外行（CSB-SG）的 ECOM 不论金额一律强制 3DS，境内行只对 ≥1000 元的 ECOM 要 3DS。BIN 匹配不上落第一家在营法人，不留空归属。
- 对账单：按期初 + 当日借贷重算，期初取该日之前最后一笔流水的 `balance_after`，同账户同日重复生成即覆盖重算。

## 表

| 表 | 用途 |
| --- | --- |
| `bank_org` | 法人：境内/境外、BIC、本位币、BIN 段、清算主账户 |
| `bank_account` | 备付金户 / 结算资金池 / 营运户，含 balance、available 与 `org_no` |
| `bank_txn` | 流水，带 `balance_after`，可逐笔还原 |
| `payout_order` | 出款指令，含回执号、退汇原因与 `org_no` |
| `bank_statement` | 日终对账单 |
| `card_auth` | 卡授权流水，含 BIN 路由出的 `org_no` |
| `bank_user` | 网银用户 |

境内 4 户：人民币备付金 `6217000000000001`、美元备付金 `...0002`、结算资金池 `...0003`、营运户 `...0004`；境外 2 户：备付金 `...0005`、结算资金池 `...0006`（USD）。

## 接口

分两组：`/api/portal/**` 给网银前端（HMAC 令牌），`/api/bank/**` 给 ChaiPay 这类机机调用（本机不校验，生产按双向证书 + IP 白名单）。明细见 `docs\02-接口清单.md`，与 ChaiPay 的清算/出款联动见 `docs\03-三本账对接.md`。

## 前端

Vue 3 + Element Plus，五个页面：总览、账户与流水、出款业务、对账单、卡授权监控。出款与授权列表 5 秒静默轮询。总览页展示两家法人；账户页可按机构筛；授权页带"发卡行"列与筛选。

## 已知边界

- 没有记账分录，只有余额和流水；真要出科目表得另建。
- 授权只做单笔，没有预授权/请款/撤销/冲正的生命周期。
- 对账单只有 CSV，没有 PDF 与文件推送（FTP/SFTP）。
- 退汇与授权拒绝都是规则硬编码，没有参数化配置表。
- 两家法人共用同一套币种与账务规则，没有按国家做监管差异（只做了境外行强制 3DS 这一条）。