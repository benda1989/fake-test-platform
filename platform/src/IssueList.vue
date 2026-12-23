<script setup>
import UserAvatar from './UserAvatar.vue'
import MoreChoices from './MoreChoices.vue'
import Pager from './Pager.vue'
import StatusTabs from './StatusTabs.vue'
import { pagination, clean, searchPlaceholder } from './store'
import { computed, ref } from 'vue'
import { Download, Search } from 'lucide-vue-next'
import { data as d, can, admin, types, show, toast, stamp } from './store'
import { query as q, results, tickets, reset, removed, openIssue, submitter } from './feedback'

const tabs = admin
  ? ['全部', '待回复', '待处理', '处理中', '等用户补充', '已解决', '已关闭']
  : ['全部', '待我补充', '处理中', '已解决', '已关闭', '待处理']
function options(key, label) {
  const rows = key === 'activity_id' ? d.value.activities : d.value.categories
  return [
    ...new Map([
      ...rows.map((r) => [r.id, r.title || r.name]),
      ...tickets.value.filter((i) => i[key]).map((i) => [i[key], i[label]]),
    ]).entries(),
  ]
}
const products = computed(() => [
  ...new Map([
    ...d.value.products.map((p) => [p.code, p.name]),
    ...tickets.value
      .filter((i) => i.product_code && !d.value.products.some((p) => p.code === i.product))
      .map((i) => [i.product, i.product]),
  ]),
])
const exporting = ref(false)
async function exportIssues() {
  if (exporting.value) return
  exporting.value = true
  const token = sessionStorage.getItem('gg-session')
  try {
    const res = await fetch('/jeecg-boot/community/issues/export?' + new URLSearchParams(clean(q.value)), {
      headers: { 'X-Access-Token': token },
    })
    if (!res.ok || !res.headers.get('Content-Disposition')?.includes('attachment')) throw Error()
    const file = await res.blob()
    if (token !== sessionStorage.getItem('gg-session')) return
    const a = document.createElement('a')
    a.href = URL.createObjectURL(file)
    a.download = '社区建议.json'
    a.click()
    setTimeout(() => URL.revokeObjectURL(a.href), 1000)
  } catch {
    toast('无法获取附件清单，请刷新后重试')
  } finally {
    exporting.value = false
  }
}
</script>
<template>
  <section class="panel feedback-list">
    <StatusTabs :selected="q.tab" :tabs="tabs" @select="q.tab = $event"><slot /></StatusTabs>
    <div v-if="!admin && q.activity" class="bar filters">
      <button @click="q.activity = ''">清除活动筛选 · #{{ q.activity }}</button>
    </div>
    <div v-if="admin" class="bar filters issue-tools">
      <label class="search"
        ><Search /><input type="search" v-model="q.keyword" :placeholder="searchPlaceholder" aria-label="搜索反馈"
      /></label>
      <select v-model="q.type" aria-label="反馈类型">
        <option value="">全部类型</option>
        <option v-for="t in types" :key="t">{{ t }}</option>
      </select>
      <select v-model="q.category" aria-label="板块">
        <option value="">全部板块</option>
        <option value="empty">未分类</option>
        <option v-for="[id, label] in options('category_id', 'category')" :key="id" :value="id">
          {{ label }}
        </option>
      </select>
      <select v-model="q.product" aria-label="产品">
        <option value="">全部产品</option>
        <option>未关联</option>
        <option>待核对</option>
        <option v-for="[id, label] in products" :key="id" :value="id">{{ label }}</option>
      </select>
      <select v-model="q.activity" aria-label="测试活动">
        <option value="">全部活动</option>
        <option v-for="[id, label] in options('activity_id', 'activity')" :key="id" :value="id">
          {{ label }}
        </option>
      </select>
      <button @click="reset()">清空筛选</button>
      <MoreChoices kind="activities" @select="q.activity = $event" />
      <MoreChoices kind="categories" @select="q.category = $event" />
    </div>
    <div v-if="admin" class="bar summary-row">
      <label class="check"><input type="checkbox" v-model="q.fallback" />仅兜底处理</label>
      <small v-if="can('issue:export')">仅导出已获导出权限的反馈</small>
      <small>共 {{ pagination.total || 0 }} 条记录</small>
      <select v-model="q.sort" aria-label="排序">
        <option v-for="s in ['最近更新', '最早更新', '最新提交', '最早提交']" :key="s">{{ s }}</option>
      </select>
      <button v-if="admin && can('issue:export')" @click="exportIssues" :disabled="exporting">
        <Download />导出
      </button>
    </div>
    <details v-if="admin && q.fallback && pagination.fallbackGroups?.length" class="scope-summary">
      <summary>按产品和板块汇总 · {{ pagination.fallbackGroups.length }} 组</summary>
      <div class="row" v-for="g in pagination.fallbackGroups" :key="g.product + '-' + g.category_id">
        <span
          >{{ d.products.find((p) => p.code === g.product)?.name || g.product }} ·
          {{ g.category || '未分类' }}</span
        >
        <b>{{ g.amount }} 条</b>
      </div>
    </details>
    <div v-if="removed" class="bar">更新后的反馈已不符合原筛选条件 <button @click="reset()">查看全部</button></div>
    <div class="scroll" v-if="results.length">
      <table :class="{ 'admin-table': admin }">
        <thead>
          <tr>
            <th>反馈内容</th>
            <th>最近动态</th>
            <th>状态与待办</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="i in results" :key="i.id">
            <td v-if="admin">
              <div class="record-title">
                <UserAvatar :name="i.author" :version="i.avatar" />
                <div>
                  <button class="issue-title" @click="openIssue(i.id)">
                    <b>{{ i.title }}</b>
                  </button>
                  <small>{{ submitter(i) }} · #{{ i.id }} · {{ i.type }}</small>
                  <small v-if="i.category || i.productLabel || i.activity" class="row-description">
                    {{ [i.category, i.productLabel, i.activity].filter(Boolean).join(' · ') }}
                  </small>
                </div>
              </div>
            </td>
            <td v-else>
              <small>#{{ i.id }} · {{ i.type }}</small>
              <button class="subject" @click="openIssue(i.id)">
                <h3>{{ i.title }}</h3>
              </button>
              <small>{{ [i.category, i.productLabel, i.activity].filter(Boolean).join(' · ') }}</small>
            </td>
            <td>
              {{ i.last?.action || '提交' }} · {{ stamp(i.updated) }}
              <p>{{ i.snippet || (i.last && i.last.action !== '提交' ? i.last.reply_content : i.content) }}</p>
            </td>
            <td>
              <span class="tag">{{ i.status }}</span
              ><small>{{
                i.next_actor === '用户'
                  ? admin
                    ? '等用户补充'
                    : '待我补充'
                  : i.next_actor === '公司'
                    ? i.waiting
                      ? '待回复'
                      : '公司跟进'
                    : '无需动作'
              }}</small>
            </td>
            <td>
              <button @click="openIssue(i.id)">
                {{
                  admin
                    ? i.allowed?.includes('feedback:reply')
                      ? '回复与处理'
                      : i.allowed?.includes('feedback:append')
                        ? '查看与补充'
                        : '查看详情'
                    : '查看详情'
                }}
              </button>
              <button v-if="admin && i.allowed?.includes('issue:manage')" @click="show('classify', i)">
                分类
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div class="empty" v-else>暂无相关记录</div>
    <Pager />
  </section>
</template>
<style scoped>
.feedback-list > .bar:not(.paging) {
  gap: 10px;
  justify-content: flex-start;
  flex-wrap: wrap;
}
.issue-tools {
  display: grid;
  grid-template-columns: minmax(0, 1.8fr) repeat(4, minmax(0, 1fr)) auto;
}
.issue-tools :is(select, .search) {
  height: 40px;
  max-width: none;
  width: 100%;
  min-width: 0;
  padding-inline: 8px;
  text-overflow: ellipsis;
}
.issue-tools .search {
  background: #f5f8f8;
  border-color: transparent;
}
.issue-tools .search:focus-within {
  background: white;
  border-color: var(--accent);
}
.issue-tools :deep(details) {
  grid-column: span 3;
}
@media (max-width: 1000px) {
  .issue-tools {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    padding: 12px;
  }
  .issue-tools .search {
    grid-column: 1/4;
  }
  .issue-tools > button {
    grid-column: 4;
    grid-row: 1;
  }
  .issue-tools :deep(details) {
    grid-column: span 2;
  }
}
@media (max-width: 580px) {
  .issue-tools {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .issue-tools .search {
    grid-column: 1/-1;
    padding-right: 74px;
    grid-row: 1;
  }
  .issue-tools > button {
    grid-column: 2;
    justify-self: end;
    margin-right: 10px;
    color: var(--accent);
    grid-row: 1;
    z-index: 1;
  }
}
.scope-summary {
  max-height: 250px;
  overflow: auto;
  padding: 10px 16px;
}
.scope-summary summary {
  cursor: pointer;
  color: var(--accent);
}
.scope-summary .row {
  justify-content: space-between;
  padding: 8px 0;
  border-bottom: 1px solid var(--line);
}
.summary-row .check {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}
.summary-row input {
  width: 16px;
  height: 16px;
}
.summary-row {
  flex-wrap: wrap;
  min-height: 48px;
  padding: 4px 16px;
}
.summary-row small {
  margin-right: auto;
}
.summary-row select {
  border: none;
  color: var(--accent);
}
.issue-title {
  text-align: left;
  color: inherit;
  white-space: normal;
  overflow-wrap: anywhere;
}
.issue-title:hover {
  color: var(--accent);
}
.admin-table td p {
  margin-top: 2px;
  color: var(--muted);
  line-height: 1.4;
  -webkit-line-clamp: 1;
}
.subject {
  max-width: 100%;
  text-align: left;
  padding: 4px 0;
}
.subject h3 {
  font-size: 16px;
  overflow-wrap: anywhere;
  white-space: normal;
}
td p {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 13px;
  margin: 4px 0 0;
}
table:not(.admin-table) td:nth-child(1) {
  width: 34%;
}
table:not(.admin-table) td:nth-child(2) {
  width: 34%;
}
table:not(.admin-table) td:nth-child(3) {
  width: 14%;
}
@media (max-width: 800px) {
  .feedback-list table:not(.admin-table),
  .feedback-list table:not(.admin-table) :is(tbody, tr, td) {
    display: block;
    width: 100%;
    min-width: 0;
  }
  table:not(.admin-table) thead {
    display: none;
  }
  table:not(.admin-table) tr {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    padding: 16px;
    gap: 10px;
    border-bottom: 1px solid var(--line);
  }
  table:not(.admin-table) td {
    padding: 0;
    border: none;
  }
  table:not(.admin-table) td:nth-child(3) {
    grid-row: 1;
    grid-column: 2;
  }
  table:not(.admin-table) td:nth-child(2),
  table:not(.admin-table) td:last-child {
    grid-column: 1/-1;
  }
}
</style>
