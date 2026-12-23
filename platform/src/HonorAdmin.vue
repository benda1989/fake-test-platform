<script setup>
import { ref, watch } from 'vue'
import { request, can, refreshId, toast, confirmAction, openDiscussion, stamp } from './store'
const rules = ref(),
  page = ref(1),
  error = ref(''),
  busy = ref(false),
  report = ref()
let seq = 0
async function read() {
  const n = ++seq
  error.value = ''
  try {
    const res = await request('community/honors/manage?page=' + page.value)
    if (seq === n) rules.value = res
  } catch (e) {
    if (seq === n) error.value = e.message
  }
}
watch([refreshId, page], read, { immediate: true })
async function review(row) {
  const reason = window.prompt((row.excluded ? '恢复' : '排除') + '此条成长记录，请说明原因（最多 200 字）')
  if (!reason?.trim()) return
  busy.value = true
  try {
    await request('community/honors/review', {
      key: row.source_key,
      exclude: !row.excluded,
      revision: row.revision,
      reason,
    })
    toast('复核已记录')
    await read()
  } catch (e) {
    toast(e.message)
  } finally {
    busy.value = false
  }
}
async function rebuild(apply) {
  if (
    apply &&
    !(await confirmAction({
      title: '历史重算',
      message: '按现有有效记录重新计算经验和勋章，失效的佩戴项将被移除。',
      action: '开始重算',
    }))
  )
    return
  busy.value = true
  const result = { count: 0, levels: {}, badges: {}, apply }
  report.value = null
  try {
    let after = ''
    do {
      const batch = await request('community/honors/rebuild', { after, apply })
      after = batch.next
      result.count += batch.count
      for (const k of ['levels', 'badges'])
        for (const [name, n] of Object.entries(batch[k])) result[k][name] = (result[k][name] || 0) + n
    } while (after)
    report.value = result
  } catch (e) {
    toast(e.message + '，可重新执行')
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div v-if="error" class="panel fields">{{ error }} <button @click="read">重试</button></div>
  <div v-else-if="rules" class="panel fields admin-honors" :inert="busy">
    <h2>成长规则 · v1</h2>
    <div class="actions">
      <span class="tag" v-for="r in rules.rules" :key="r.label"
        >{{ r.label }} +{{ r.points }} · 每日上限 {{ r.cap }}</span
      >
    </div>
    <p>{{ rules.names.map((n, i) => n + ' ' + rules.levels[i]).join(' · ') }}</p>
    <details>
      <summary>查看成就规则</summary>
      <p v-for="b in rules.badges" :key="b.code">{{ b.name }} · {{ b.description }} ≥ {{ b.target }}</p>
    </details>
    <template v-if="can('honors:rebuild')">
      <div class="actions">
        <button class="outline" @click="rebuild(false)">预览历史重算</button
        ><button v-if="report && !report.apply" class="primary" @click="rebuild(true)">确认重算</button>
      </div>
      <div v-if="report">
        <b>{{ report.apply ? '已重算' : '预计影响' }} {{ report.count }} 人</b>
        <p>
          等级分布　<span v-for="(n, k) in report.levels" :key="k">Lv.{{ k }} · {{ n }} 人　</span>
        </p>
        <p>
          成就人数　<span v-for="(n, k) in report.badges" :key="k">{{ k }} · {{ n }} 人　</span>
        </p>
      </div>
    </template>
    <template v-if="rules.items">
      <h2>公开讨论异常复核</h2>
      <p>同日发帖达 3 篇、回复达 10 条或同一人向同一作者点赞达 5 次时列入候选。请核对后逐条处理，仅影响成长统计。</p>
      <p v-if="!rules.items.length">暂无异常记录</p>
      <div class="review" v-for="r in rules.items.slice(0, 20)" :key="r.source_key">
        <div>
          {{ r.realname }} · {{ rules.rules[r.kind].label }} · 当日 {{ r.frequency }} 次
          <small>{{ stamp(r.created) }}　{{ r.reason || '' }}</small>
        </div>
        <button v-if="can('posts:view')" @click="openDiscussion(r.post_id, null, r.reply_id)">查看讨论</button>
        <button @click="review(r)">{{ r.excluded ? '恢复计入' : '排除记录' }}</button>
      </div>
      <div class="actions">
        <button :disabled="page === 1" @click="page--">上一页</button>{{ page
        }}<button :disabled="rules.items.length < 21" @click="page++">下一页</button>
      </div>
    </template>
  </div>
</template>
<style scoped>
.admin-honors .actions,
.review {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
}
.review {
  border-top: 1px solid var(--line);
  padding-top: 12px;
  overflow-wrap: anywhere;
}
.review div {
  flex: 1;
  min-width: 140px;
}
summary {
  cursor: pointer;
  color: var(--accent);
}
</style>
