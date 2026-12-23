export function routeFields(row = {}) {
  return {
    productCode: row.product_code || '',
    productVersion: row.product_version || '',
    categoryId: row.category_id || null,
    activityType: row.activity_type || '',
    feedbackType: row.feedback_type || (row.legacy_route ? '' : '测试反馈'),
    acceptFallback: false,
  }
}
export const routeLabel = (a) =>
  [a.product_name, a.product_version, a.activity_type_name].filter(Boolean).join(' · ')
