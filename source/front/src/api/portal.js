import request from './request'

/** 网银门户接口。 */
export default {
  login: body => request.post('/portal/login', body),
  me: () => request.get('/portal/me'),
  overview: () => request.get('/portal/overview'),
  orgs: () => request.get('/portal/orgs'),
  accounts: params => request.get('/portal/accounts', { params }),
  txns: (accountNo, params) => request.get(`/portal/accounts/${accountNo}/txns`, { params }),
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
  clearingMessages: limit => request.get('/bank/clearing/messages', { params: { limit } }),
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
  releaseQueue: () => request.post('/bank/clearing/queue/release')
}