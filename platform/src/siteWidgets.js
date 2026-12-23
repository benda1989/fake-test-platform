export const names = {
  banner: 'Banner',
  categories: '探索板块',
  posts: '最新讨论',
  circles: '兴趣圈子',
  activities: '测试招募',
  cards: '个人卡片',
  foot: '备案页脚',
}
export const sizes = { small: '紧凑', medium: '标准', large: '宽松' }
const engagement = { hot: '近 7 天最热', likes: '点赞最多' }
export const sorts = {
  banner: { '': '横幅顺序', reverse: '倒序' },
  posts: { '': '最新发布', recent: '最近回复', replies: '回复最多', ...engagement, oldest: '最早发布' },
  categories: { '': '板块顺序', created: '最新创建', oldest: '最早创建' },
  circles: { '': '默认顺序', members: '成员最多', created: '最新创建', oldest: '最早创建', ...engagement },
  activities: { '': '最新发布', oldest: '最早发布', ...engagement },
}
export const conditions = {
  scope: '讨论范围',
  status: '活动状态',
  keyword: '关键词',
  tag: '产品标签',
  scene: '场景',
  category: '所属板块',
  circle: '所属圈子',
  createdWithinDays: '创建时间',
  unanswered: '仅无回复',
  group: '横幅分组',
}
export const choices = {
  scope: { '': '全部可见', public: '仅公开', joined: '我加入的圈子' },
  status: {
    '': '招募中和进行中',
    all: '全部前台状态',
    发布: '招募中',
    待测试: '待测试',
    进行中: '进行中',
  },
  createdWithinDays: { '': '不限时间', 1: '近 1 天', 7: '近 7 天', 30: '近 30 天', 90: '近 90 天', 365: '近一年' },
}
export const displayLabels = {
  copyright: '版权说明',
  linkLabel: '链接栏名称',
  linkLayout: '链接排布',
  separator: '链接分隔符',
  icp: 'ICP备案号',
  icpUrl: 'ICP 查询链接',
  police: '公安备案号',
  policeUrl: '公安备案链接',
  align: '对齐方式',
  audience: '展示对象',
  subtitle: '副标题',
  more: '更多按钮',
  empty: '空状态',
  layout: '内容排布',
  hideEmpty: '无内容时隐藏',
  hideMore: '隐藏更多入口',
  hideMeta: '隐藏辅助信息',
  hideSummary: '隐藏摘要',
  button: '主按钮',
  destination: '按钮目标',
  hideSecondary: '隐藏参与测试按钮',
  interval: '轮播间隔',
  fit: '完整显示图片',
}
export const displayValues = {
  horizontal: '横向排列',
  vertical: '纵向排列',
  bar: '竖线',
  dot: '圆点',
  space: '空格',
  left: '左对齐',
  center: '居中',
  right: '右对齐',
  guest: '仅访客',
  member: '仅登录成员',
  grid: '网格',
  list: '列表',
}
export function whiteContrast(color) {
  const channels = [1, 3, 5]
    .map((i) => parseInt(color.slice(i, i + 2), 16) / 255)
    .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
  return 1.05 / (0.05 + channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722)
}
export function describe(m, summary = false) {
  const f = m.filters || {}
  return [
    !summary && (m.title || names[m.key]),
    m.title && names[m.key],
    !m.visible && '隐藏',
    m.full ? '整行' : m.wide ? '两列' : '一列',
    sizes[m.size],
    m.color,
    !['foot', 'cards'].includes(m.key) && m.count + (m.key === 'banner' ? ' 张' : ' 条'),
    sorts[m.key]?.[f.sort || ''],
    m.links?.length &&
      (summary
        ? m.links.length + ' 个链接'
        : m.links.map((link) => [link.label, link.href, link.newTab ? '新窗口' : '当前窗口'].join(' → ')).join(' / ')),
    ...Object.entries(m.display || {}).map(([k, v]) =>
      v === 'true' || k === 'fit'
        ? displayLabels[k]
        : displayLabels[k] + ' · ' + (k === 'interval' ? v + ' 秒' : displayValues[v] || v),
    ),
    ...Object.entries(f)
      .filter(([k]) => k !== 'sort')
      .map(([k, v]) => (k === 'unanswered' ? conditions[k] : conditions[k] + ' · ' + (choices[k]?.[v] || v))),
  ]
    .filter(Boolean)
    .join(' · ')
}
export function newWidget(key) {
  const count = { banner: 10, categories: 6, circles: 4, activities: 3, posts: 5, cards: 6, foot: 1 }
  return {
    key,
    visible: true,
    full: ['banner', 'cards', 'foot'].includes(key),
    wide: false,
    size: 'medium',
    title: '',
    color: '',
    count: count[key],
    filters: {},
    display: {},
    links: [],
    id: crypto.randomUUID(),
  }
}

export function visibleTo(m, signed) {
  return m.visible && (signed || m.key !== 'cards') && m.display?.audience !== (signed ? 'guest' : 'member')
}

// Keep rows on the instance, never on a shared list keyed only by content type.
export async function homeWidgets(site, signed, base, fetchList) {
  const defaults = { posts: 5, categories: 20, activities: 3, circles: 20 }
  const requests = new Map()
  const visible = site.modules.filter((m) => m.key !== 'foot' && visibleTo(m, signed))
  const blocks = await Promise.all(
    visible.map(async (m) => {
      const f = m.filters || {}
      if (m.key === 'cards') return m
      if (m.key === 'banner') {
        const images = site.banners.filter((b) => !f.group || b.group === f.group)
        if (f.sort === 'reverse') images.reverse()
        return { ...m, items: images.slice(0, m.id ? m.count : 10) }
      }
      if (!signed && !Object.keys(f).length && m.count <= defaults[m.key])
        return { ...m, items: base[m.key].slice(0, m.count) }
      const options = { ...f, size: m.count }
      if (m.key === 'activities') {
        if (options.status === 'all') delete options.status
        else options.status ||= 'active'
      }
      const query = m.key + JSON.stringify(options)
      if (!requests.has(query)) requests.set(query, fetchList(m.key, options, false))
      const { items } = await requests.get(query)
      return { ...m, items }
    }),
  )
  return blocks.filter((m) => !m.display?.hideEmpty || m.items?.length)
}
