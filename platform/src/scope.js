export const dimensions = { category: '板块', product: '产品' }
export const modes = {
  any: '不限（含未来新增）',
  set: '指定多项',
  group: '引用分组',
  empty: '未关联',
  pending: '待核对',
}
export function describeScope(scope, state) {
  if (!scope) return '无反馈范围'
  if (scope.mode === 'all') return '全部反馈' + (scope.fallback ? ' · 兜底岗位' : '')
  const part = (r, d) => {
    const p = r[d]
    if (p.mode === 'group') return state.groups?.find((g) => g.id === p.groupId)?.name || '未选分组'
    if (p.mode === 'set') {
      const names = new Map(state[d + 'Names']?.map((x) => [x.item, x.name + (x.status ? '' : '（停用）')]))
      return (
        p.items
          .slice(0, 6)
          .map((x) => names.get(x) || x)
          .join('、') + (p.items.length > 6 ? ' 等 ' + p.items.length + ' 项' : '') || '未选择'
      )
    }
    return p.mode === 'empty' && d === 'category' ? '未分类' : modes[p.mode]
  }
  return (
    scope.rules
      .map((r) => [r.type === 'any' ? '所有类型' : r.type, part(r, 'category'), part(r, 'product')].join(' × '))
      .join(' 或 ') || '请设置反馈范围'
  )
}
export function newRule() {
  const part = () => ({ mode: 'set', items: [], groupId: null })
  return { type: '产品问题', category: part(), product: part() }
}
