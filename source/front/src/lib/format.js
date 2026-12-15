/** 金额与时间格式化：金额一律以「分」为单位传输，展示时转元。 */
export function money(minor, currency = 'CNY') {
  if (minor === null || minor === undefined) return '-'
  const value = Number(minor) / 100
  const text = value.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  const symbol = { CNY: '¥', USD: '$', EUR: '€', HKD: 'HK$', GBP: '£', JPY: '¥' }[currency] || ''
  return symbol ? `${symbol}${text}` : `${text} ${currency}`
}

/** 只显示数字，不带符号，用于表格列。 */
export function amount(minor) {
  if (minor === null || minor === undefined) return '-'
  return (Number(minor) / 100).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/** 时间：后端已按 yyyy-MM-dd HH:mm:ss 下发，直接截断秒即可。 */
export function time(v) {
  if (!v) return '-'
  return String(v).replace('T', ' ').slice(0, 19)
}

/** 出款状态文案。 */
export function payoutStatusText(status) {
  return { ACCEPTED: '已受理', PROCESSING: '处理中', SUCCESS: '已到账', RETURNED: '已退汇' }[status] || status || '-'
}

/** 出款状态颜色。 */
export function payoutStatusType(status) {
  return { ACCEPTED: 'info', PROCESSING: 'warning', SUCCESS: 'success', RETURNED: 'danger' }[status] || 'info'
}

/** 授权结果文案。 */
export function authResultText(result) {
  return { APPROVED: '批准', DECLINED: '拒绝', THREE_DS: '待 3DS' }[result] || result || '-'
}

/** 授权结果颜色。 */
export function authResultType(result) {
  return { APPROVED: 'success', DECLINED: 'danger', THREE_DS: 'warning' }[result] || 'info'
}

/** 账户类型文案。 */
export function accountTypeText(type) {
  return {
    PIA_CNY: '人民币备付金',
    PIA_FX: '外汇备付金',
    SETTLE_POOL: '结算资金池',
    OPERATING: '营运户',
    MERCHANT_SETTLE: '商户结算户',
    CORPORATE_SETTLE: '对公结算户',
    PERSONAL_SETTLE: '对私结算户'
  }[type] || type
}

/** 流水业务类型文案。 */
export function bizTypeText(type) {
  return {
    OPENING: '期初结转',
    ACQUIRING_SETTLE: '收单清算入账',
    PAYOUT: '出款',
    PAYOUT_RETURN: '出款退汇',
    TRANSFER: '内部划转',
    FEE: '手续费',
    DEPOSIT: '柜面入金',
    CLEARING_SEND: '跨境汇款付出',
    CLEARING_RECEIVE: '跨境汇款收入',
    CLEARING_NET: '日终轧差结算',
    CLEARING_RETURN: '跨境退汇',
    FX_SETTLE: '结汇',
    FX_PURCHASE: '购汇',
    TIME_DEPOSIT: '定期存入',
    TIME_DEPOSIT_RETURN: '定期支取',
    DEPOSIT_INTEREST: '存款利息'
  }[type] || type
}