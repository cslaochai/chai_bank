import request from './request'

/** 网银门户接口。 */
export default {
  login: body => request.post('/portal/login', body),
  me: () => request.get('/portal/me'),
  overview: () => request.get('/portal/overview'),
  stats: () => request.get('/portal/stats'),
  trend: days => request.get('/portal/stats/trend', { params: { days } }),
  orgs: () => request.get('/portal/orgs'),
  accounts: params => request.get('/portal/accounts', { params }),
  txns: (accountNo, params) => request.get(`/portal/accounts/${accountNo}/txns`, { params }),
  /** 近 N 日日终余额走势，账户页折线图用。 */
  balanceTrend: (accountNo, days = 7) =>
    request.get(`/portal/accounts/${accountNo}/balance-trend`, { params: { days } }),
  /** 筛选条件下的笔数与收支合计。 */
  txnSummary: (accountNo, params) =>
    request.get(`/portal/accounts/${accountNo}/txns/summary`, { params }),
  /** 账户限额与今日已发生、剩余额度。 */
  accountLimits: accountNo => request.get(`/portal/accounts/${accountNo}/limits`),
  /** 维护限额，金额传 null 表示取消该维度。 */
  updateAccountLimits: (accountNo, singleLimitMinor, dailyLimitMinor) =>
    request.put(`/portal/accounts/${accountNo}/limits`, null, { params: { singleLimitMinor, dailyLimitMinor } }),
  /** 明细导出：带筛选参数直接开新窗口下载 CSV。 */
  txnCsvUrl: (accountNo, params) => {
    const q = Object.entries(params || {})
      .filter(([, v]) => v !== undefined && v !== null && v !== '')
      .map(([k, v]) => `${k}=${encodeURIComponent(v)}`)
      .join('&')
    return `${request.defaults.baseURL}/bank/accounts/${accountNo}/txns.csv${q ? '?' + q : ''}` 
  },
  transfers: params => request.get('/bank/transfers', { params }),
  pendingTransfers: limit => request.get('/bank/transfers/pending', { params: { limit } }),
  transferSummary: () => request.get('/bank/transfers/summary'),
  transferDetail: no => request.get(`/bank/transfers/${no}`),
  transferHistory: no => request.get(`/bank/transfers/${no}/history`),
  submitTransfer: body => request.post('/bank/transfers', body),
  approveTransfer: (no, checker, comment) =>
    request.post(`/bank/transfers/${no}/approve`, null, { params: { checker, comment } }),
  rejectTransfer: (no, checker, reason) =>
    request.post(`/bank/transfers/${no}/reject`, null, { params: { checker, reason } }),
  cancelTransfer: (no, operator, reason) =>
    request.post(`/bank/transfers/${no}/cancel`, null, { params: { operator, reason } }),
  payees: params => request.get('/bank/payees', { params }),
  createPayee: body => request.post('/bank/payees', body),
  payeeStatus: (no, value) => request.post(`/bank/payees/${no}/status`, null, { params: { value } }),
  payouts: params => request.get('/portal/payouts', { params }),
  submitPayout: body => request.post('/portal/payouts', body),
  statements: params => request.get('/portal/statements', { params }),
  generateStatement: params => request.post('/portal/statements/generate', null, { params }),
  auths: limit => request.get('/portal/cards/auths', { params: { limit } }),
  reconFiles: params => request.get('/portal/recon-files', { params }),
  generateReconFile: params => request.post('/portal/recon-files/generate', null, { params }),
  reconFileContent: fileNo => request.get(`/portal/recon-files/${fileNo}/content`),
  preAuth: body => request.post('/portal/cards/pre-auth', body),
  capture: (authNo, amountMinor) => request.post(`/portal/cards/auth/${authNo}/capture`, { amountMinor }),
  voidAuth: authNo => request.post(`/portal/cards/auth/${authNo}/void`),
  ledgerEntries: params => request.get('/portal/ledger/entries', { params }),
  trialBalance: () => request.get('/portal/ledger/trial-balance'),
  ledgerTotals: () => request.get('/portal/ledger/totals'),
  ledgerPost: () => request.post('/portal/ledger/post', null, { params: { limit: 5000 } }),
  /** 对账单 CSV 走二进制，带令牌下载。 */
  statementCsv: statementNo =>
    request.get(`/portal/statements/${statementNo}/csv`, { responseType: 'blob' }),
  /** 卡组织网络管理：0800 回声测试与 MAC 复算。 */
  networkEcho: body => request.post('/bank/network/0800', body),
  macVerify: body => request.post('/bank/network/mac/verify', body),
  networkLogs: limit => request.get('/bank/network/logs', { params: { limit } }),
  /** 卡组织清算文件（VSS）。 */
  settleFiles: params => request.get('/bank/settle/files', { params }),
  generateSettleFile: params => request.post('/bank/settle/files', null, { params }),
  settleFileContent: fileNo => request.get(`/bank/settle/files/${fileNo}/content`),
  /** 跨境清算报文（ISO 20022）。 */
  participants: () => request.get('/bank/clearing/participants'),
  updateOverdraft: (no, limitMinor) =>
    request.post(`/bank/clearing/participants/${no}/overdraft`, null, { params: { limitMinor } }),
  clearingMessages: limit => request.get('/bank/clearing/messages', { params: { limit } }),
  clearingSessions: () => request.get('/bank/clearing/sessions'),
  closeSession: no => request.post(`/bank/clearing/sessions/${no}/close`),
  clearingSigningKey: () => request.get('/bank/clearing/signing-key'),
  signingKeys: () => request.get('/bank/clearing/signing-keys'),
  rotateSigningKey: operator => request.post('/bank/clearing/signing-keys/rotate', null, { params: { operator } }),
  complianceReports: params => request.get('/bank/compliance/reports', { params }),
  complianceSummary: () => request.get('/bank/compliance/summary'),
  reportSuspicious: body => request.post('/bank/compliance/reports', body),
  submitReport: no => request.post(`/bank/compliance/reports/${no}/submit`),
  acceptReport: no => request.post(`/bank/compliance/reports/${no}/accept`),
  amlScan: bizDate => request.post('/bank/clearing/aml/scan', null, { params: { bizDate } }),
  /** 清算文件投递与回执。 */
  deliveries: params => request.get('/bank/settle/deliveries', { params }),
  deliverySummary: () => request.get('/bank/settle/deliveries/summary'),
  createDelivery: fileNo => request.post(`/bank/settle/deliveries/files/${fileNo}`),
  sendDelivery: no => request.post(`/bank/settle/deliveries/${no}/send`),
  ackDelivery: no => request.post(`/bank/settle/deliveries/${no}/ack`),
  failDelivery: (no, reason) => request.post(`/bank/settle/deliveries/${no}/fail`, null, { params: { reason } }),
  retryDelivery: no => request.post(`/bank/settle/deliveries/${no}/retry`),
  /** 报表导出（二进制）。 */
  clearingMessagesCsv: limit =>
    request.get('/bank/clearing/messages.csv', { params: { limit }, responseType: 'blob' }),
  ticketsCsv: params => request.get('/bank/export/tickets.csv', { params, responseType: 'blob' }),
  reportsCsv: params => request.get('/bank/export/reports.csv', { params, responseType: 'blob' }),
  verifyClearingMessage: msgId => request.post(`/bank/clearing/messages/${msgId}/verify`),
  clearingMessage: msgId => request.get(`/bank/clearing/messages/${msgId}`),
  clearingRelated: msgId => request.get(`/bank/clearing/messages/${msgId}/related`),
  submitClearing: body => request.post('/bank/clearing/messages', body),
  returnClearing: (msgId, reasonCode) =>
    request.post(`/bank/clearing/messages/${msgId}/return`, null, { params: { reasonCode } }),
  /** 多边净额轧差。 */
  nettingBatches: limit => request.get('/bank/netting/batches', { params: { limit } }),
  nettingItems: batchNo => request.get(`/bank/netting/batches/${batchNo}/items`),
  runNetting: params => request.post('/bank/netting/run', null, { params }),
  settleNetting: batchNo => request.post(`/bank/netting/batches/${batchNo}/settle`),
  /** 卡组织拒付。 */
  chargebacks: params => request.get('/bank/cards/chargebacks', { params }),
  raiseChargeback: body => request.post('/bank/cards/chargebacks', body),
  acceptChargeback: no => request.post(`/bank/cards/chargebacks/${no}/accept`),
  rejectChargeback: (no, reason) =>
    request.post(`/bank/cards/chargebacks/${no}/reject`, null, { params: { reason } }),
  arbitrateChargeback: (no, issuerWin) =>
    request.post(`/bank/cards/chargebacks/${no}/arbitrate`, null, { params: { issuerWin } }),
  /** 清算排队。 */
  clearingQueue: limit => request.get('/bank/clearing/queue', { params: { limit } }),
  releaseQueue: () => request.post('/bank/clearing/queue/release'),
  /** 卡片管理。 */
  cardBins: () => request.get('/bank/cards/bins'),
  cards: params => request.get('/bank/cards', { params }),
  openCard: body => request.post('/bank/cards', body),
  cardStatus: (masked, value) => request.post(`/bank/cards/${masked}/status`, null, { params: { value } }),
  cardTxns: (masked, limit) => request.get(`/bank/cards/${masked}/txns`, { params: { limit } }),
  cardTopup: (masked, amountMinor, refNo) =>
    request.post(`/bank/cards/${masked}/topup`, null, { params: { amountMinor, refNo } }),
  /** 营业日。 */
  businessDate: () => request.get('/bank/business-date'),
  businessDateHistory: limit => request.get('/bank/business-date/history', { params: { limit } }),
  cutBusinessDate: operator => request.post('/bank/business-date/cut', null, { params: { operator } }),
  /** 差错工单。 */
  tickets: params => request.get('/bank/tickets', { params }),
  ticketSummary: () => request.get('/bank/tickets/summary'),
  createTicket: body => request.post('/bank/tickets', body),
  assignTicket: (no, assignee) => request.post(`/bank/tickets/${no}/assign`, null, { params: { assignee } }),
  resolveTicket: (no, resolution) => request.post(`/bank/tickets/${no}/resolve`, null, { params: { resolution } }),
  closeTicket: no => request.post(`/bank/tickets/${no}/close`),
  overdueTickets: () => request.get('/bank/tickets/overdue'),
  slaScan: () => request.post('/bank/tickets/sla/scan'),
  /** 卡组织字典。 */
  isoFields: scope => request.get('/bank/network/fields', { params: { scope } }),
  isoFieldSummary: () => request.get('/bank/network/fields/summary'),
  chargebackReasons: brand => request.get('/bank/cards/chargebacks/reasons', { params: { brand } }),
  /** 8583 按字典真实组包与解包。 */
  iso8583Pack: body => request.post('/bank/network/8583/pack', body),
  iso8583Parse: body => request.post('/bank/network/8583/parse', body),
  /** 全量数据字典（枚举 code + label）。 */
  dicts: () => request.get('/bank/meta/dicts'),
  /** 多币种清算汇总。 */
  currencyReport: bizDate => request.get('/bank/clearing/report/currencies', { params: { bizDate } }),
  /** 差错冲正。 */
  reverseTxn: (txnNo, reason) =>
    request.post(`/portal/txns/${txnNo}/reverse`, null, { params: { reason } }),
  /** 业务回单：直接开新窗口，不走 axios。 */
  receiptUrl: txnNo => `${request.defaults.baseURL}/bank/txns/${txnNo}/receipt`,
  /** 对账单打印页：A4 横向。 */
  statementPrintUrl: no => `${request.defaults.baseURL}/bank/statements/${no}/print`,
  /** 单位定期存单。 */
  depositCertificateUrl: no => `${request.defaults.baseURL}/bank/time-deposits/${no}/certificate`,
  /** 存款证明。 */
  balanceCertificateUrl: accountNo => `${request.defaults.baseURL}/bank/accounts/${accountNo}/balance-certificate`,
  /** 批量代发。 */
  batchList: params => request.get('/bank/batch-payments', { params }),
  batchSummary: () => request.get('/bank/batch-payments/summary'),
  batchPending: (limit = 50) => request.get('/bank/batch-payments/pending', { params: { limit } }),
  batchDetail: no => request.get(`/bank/batch-payments/${no}`),
  batchItems: no => request.get(`/bank/batch-payments/${no}/items`),
  batchParse: body => request.post('/bank/batch-payments/parse', body),
  batchCreate: body => request.post('/bank/batch-payments', body),
  batchApprove: (no, checker, comment) =>
    request.post(`/bank/batch-payments/${no}/approve`, null, { params: { checker, comment } }),
  batchReject: (no, checker, reason) =>
    request.post(`/bank/batch-payments/${no}/reject`, null, { params: { checker, reason } }),
  batchCancel: (no, operator, reason) =>
    request.post(`/bank/batch-payments/${no}/cancel`, null, { params: { operator, reason } }),
  batchReceiptUrl: no => `/api/bank/batch-payments/${no}/receipt.csv`,
  /** 操作员与权限。 */
  operators: params => request.get('/bank/operators', { params }),
  operatorSummary: () => request.get('/bank/operators/summary'),
  operatorByLogin: login => request.get(`/bank/operators/by-login/${login}`),
  operatorCreate: body => request.post('/bank/operators', body),
  operatorUpdate: (opNo, body) => request.put(`/bank/operators/${opNo}`, body),
  operatorStatus: (opNo, value) => request.post(`/bank/operators/${opNo}/status`, null, { params: { value } }),
  operatorAccounts: opNo => request.get(`/bank/operators/${opNo}/accounts`),
  operatorRemove: opNo => request.delete(`/bank/operators/${opNo}`),
  /** 账户冻结与止付。 */
  freezes: params => request.get('/bank/freezes', { params }),
  freezeSummary: () => request.get('/bank/freezes/summary'),
  freezeDetail: no => request.get(`/bank/freezes/${no}`),
  freezeCreate: body => request.post('/bank/freezes', body),
  freezeRelease: (no, operator, reason) =>
    request.post(`/bank/freezes/${no}/release`, null, { params: { operator, reason } }),
  freezeExpire: () => request.post('/bank/freezes/expire'),
  operatorBind: (opNo, accountNos, canPay) =>
    request.post(`/bank/operators/${opNo}/accounts`, accountNos, { params: { canPay } }),
  /** 结售汇。 */
  fxRates: () => request.get('/bank/fx/rates'),
  fxHistory: (pairCode, limit) =>
    request.get(`/bank/fx/rates/${encodeURIComponent(pairCode)}/history`, { params: { limit } }),
  fxDeals: params => request.get('/bank/fx/deals', { params }),
  fxSummary: () => request.get('/bank/fx/summary'),
  fxConfig: () => request.get('/bank/fx/config'),
  fxDeal: body => request.post('/bank/fx/deals', body),
  /** 对公定期存款。 */
  timeDepositRates: () => request.get('/bank/time-deposits/rates'),
  timeDepositAllRates: () => request.get('/bank/time-deposits/rates/all'),
  timeDeposits: params => request.get('/bank/time-deposits', { params }),
  timeDepositSummary: () => request.get('/bank/time-deposits/summary'),
  timeDepositOpen: body => request.post('/bank/time-deposits', body),
  timeDepositWithdraw: (no, operator, remark) =>
    request.post(`/bank/time-deposits/${no}/withdraw`, null, { params: { operator, remark } }),
  timeDepositMature: () => request.post('/bank/time-deposits/mature'),
  timeDepositBackdate: (no, days) =>
    request.post(`/bank/time-deposits/${no}/backdate`, null, { params: { days } }),

  /** 客户主档。 */
  customers: params => request.get('/bank/customers', { params }),
  customerSummary: () => request.get('/bank/customers/summary'),
  customerDetail: no => request.get(`/bank/customers/${no}`),
  customerCreate: body => request.post('/bank/customers', body),
  customerUpdate: (no, body) => request.post(`/bank/customers/${no}`, body),
  customerStatus: (no, status) =>
    request.post(`/bank/customers/${no}/status`, null, { params: { status } }),

  /** 对客开户与关户。 */
  customerAccounts: no => request.get(`/bank/customers/${no}/accounts`),
  openAccount: body => request.post('/bank/accounts', body),
  /** 内部户开户：备付金、资金池、营运户、商户结算户。 */
  openInternalAccount: body => request.post('/bank/accounts/internal', body),
  closeAccount: (no, reason) =>
    request.post(`/bank/accounts/${no}/close`, null, { params: { reason } }),

  /** 活期计息。 */
  interestSummary: () => request.get('/bank/interest/summary'),
  interestAccounts: () => request.get('/bank/interest/accounts'),
  interestAccruals: (no, limit) => request.get(`/bank/interest/accruals/${no}`, { params: { limit } }),
  interestAccrue: bizDate => request.post('/bank/interest/accrue', null, { params: { bizDate } }),
  interestSettle: no => request.post(`/bank/interest/settle/${no}`),
  interestSettleAll: () => request.post('/bank/interest/settle-all'),

  /** 待办聚合。 */
  todos: () => request.get('/bank/todos'),

  /** 授信与流动资金贷款。 */
  credits: () => request.get('/bank/credits'),
  usableCredits: () => request.get('/bank/credits/usable'),
  creditOpen: body => request.post('/bank/credits', body),
  creditStatus: (no, status) =>
    request.post(`/bank/credits/${no}/status`, null, { params: { status } }),
  loans: () => request.get('/bank/loans'),
  loanDraw: body => request.post('/bank/loans', body),
  loanRepay: (no, params) => request.post(`/bank/loans/${no}/repay`, null, { params }),
  loanBackdate: (no, days) => request.post(`/bank/loans/${no}/backdate`, null, { params: { days } }),
  loanOverdue: () => request.post('/bank/loans/overdue'),
  /** 还款计划，method 不传按借据上的方式。 */
  loanSchedule: (no, method) => request.get(`/bank/loans/${no}/schedule`, { params: { method } }),
  /** 还款计划试算。 */
  loanScheduleSimulate: params => request.get('/bank/loans/schedule/simulate', { params }),
  loanSummary: () => request.get('/bank/loans/summary'),

  /** 利率档位与账户协议。 */
  rateSummary: () => request.get('/bank/rates/summary'),
  rateProducts: () => request.get('/bank/rates/products'),
  rateProductCreate: body => request.post('/bank/rates/products', body),
  rateProductUpdate: (code, body) => request.put(`/bank/rates/products/${code}`, body),
  rateProductStatus: (code, value) =>
    request.post(`/bank/rates/products/${code}/status`, null, { params: { value } }),
  rateAgreements: accountNo => request.get('/bank/rates/agreements', { params: { accountNo } }),
  rateSign: body => request.post('/bank/rates/agreements', body),
  rateTerminate: (no, operator, reason) =>
    request.post(`/bank/rates/agreements/${no}/terminate`, null, { params: { operator, reason } }),
  rateEffective: (no, date) => request.get(`/bank/rates/accounts/${no}/effective`, { params: { date } }),

  /** 余额构成与账户对账。 */
  accountBalance: no => request.get(`/bank/accounts/${no}/balance-composition`),
  accountRecon: (no, params) => request.get(`/bank/accounts/${no}/reconciliation`, { params }),
  reconOverview: params => request.get('/bank/reconciliations/overview', { params })
}

