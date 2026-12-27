<script setup>
import { computed, ref, watch, onUnmounted } from 'vue'
import { Trophy, ArrowRight, Heart, Feather, HandHeart, Lightbulb, FlaskConical } from 'lucide-vue-next'
import { go, request, refreshId, toast, openDiscussion } from './store'
import { openIssue } from './feedback'
import HonorCalendar from './HonorCalendar.vue'
import HonorDisplay from './HonorDisplay.vue'
const props = defineProps({ summary: Boolean })
const h = ref(),
  error = ref(''),
  pending = ref(false),
  tab = ref('成就墙')
const form = ref({}),
  kind = ref(''),
  day = ref(''),
  page = ref(1)
const icons = { 社区认可: Heart, 内容创作: Feather, 社区互助: HandHeart, 产品共创: Lightbulb, 测试参与: FlaskConical }
let seq = 0
async function read(save = false) {
  const order = ++seq
  pending.value = true
  error.value = ''
  try {
    const params = new URLSearchParams({
      summary: String(props.summary),
      kind: kind.value,
      day: day.value,
      page: String(page.value),
    })
    const res = save
      ? await request('community/honors/display', form.value)
      : await request('community/honors?' + params)
    if (order !== seq) return
    h.value = res
    if (save || form.value.revision !== res.display.revision) form.value = { ...res.display }
    if (save) toast('展示设置已保存')
  } catch (e) {
    if (order === seq) {
      if (save) {
        toast(e.message)
        await read()
      } else {
        error.value = e.message
        h.value = null
      }
    }
  } finally {
    if (order === seq) pending.value = false
  }
}
watch(refreshId, () => read(), { immediate: true })
const timer = setInterval(() => {
  if (!document.hidden && h.value?.today !== new Date(Date.now() + 28800000).toISOString().slice(0, 10)) read()
}, 60000)
onUnmounted(() => {
  clearInterval(timer)
  seq++
})
const visited = computed(() => day.value && !kind.value && h.value.visits?.includes(day.value))
const count = computed(() => h.value.active.length)
const likes = computed(() => h.value.postLikes + h.value.replyLikes)
const next = computed(() => h.value.levels[h.value.level])
const base = computed(() => h.value.levels[h.value.level - 1])
const earned = computed(() => h.value.badges.filter((b) => b.progress >= b.rule.target))
const nextLike = computed(() => [100, 1000, 10000].find((n) => n > likes.value))
function filter(date = '', number = 1) {
  day.value = date
  page.value = number
  tab.value = '成长明细'
  read()
}
function selectDay(date) {
  kind.value = ''
  filter(date)
}
</script>
<template>
  <div class="honors" :class="{ summary }">
    <div v-if="error" class="panel">{{ error }} <button @click="read()">重试</button></div>
    <div v-else-if="!h" class="panel">正在读取荣耀记录…</div>
    <template v-else>
      <article class="panel overview">
        <div>
          <div class="line">
            <h2><Trophy />我的荣耀</h2>
            <button v-if="summary" @click="go('my-honors')">查看详情<ArrowRight /></button>
            <small v-else>今日 +{{ h.todayXp }} 经验</small>
          </div>
          <h3>Lv.{{ h.level }}　{{ h.name }}</h3>
          <div class="line">
            <b>{{ h.xp.toLocaleString() }} 经验</b><small v-if="next">本级 {{ h.xp - base }} / {{ next - base }}</small>
          </div>
          <progress aria-label="本级经验" :max="next ? next - base : 1" :value="next ? h.xp - base : 1"></progress>
          <small>{{
            next ? '距 Lv.' + (h.level + 1) + ' 还差 ' + (next - h.xp) + ' 点经验' : '已达最高等级，继续累积经验'
          }}</small>
        </div>
        <div class="totals">
          <div class="line">
            <span>近 30 天活跃</span><b>{{ count }} 天</b>
          </div>
          <div class="line">
            <span>累计获赞</span><b>{{ likes.toLocaleString() }} 次</b>
          </div>
          <div v-if="!summary" class="line">
            <span>已解锁成就</span><b>{{ earned.length }} / {{ h.badges.length }}</b>
          </div>
          <div class="labels">
            <span v-if="h.title" class="tag">{{ h.title }}</span>
            <span class="tag gold" v-if="h.worn">✦ {{ h.worn }}</span>
            <small v-if="!h.title && !h.worn">再活跃 {{ 7 - count }} 天可获「社区活跃者」</small>
          </div>
        </div>
      </article>
      <article v-if="!summary" class="panel">
        <div class="labels tabs">
          <button
            v-for="name in ['成就墙', '成长明细', '活跃日历', '展示设置']"
            :key="name"
            :aria-pressed="tab === name"
            @click="tab = name"
          >
            {{ name }}
          </button>
        </div>
        <template v-if="tab === '成就墙'">
          <p>
            主帖获赞 {{ h.postLikes }} · 回复获赞 {{ h.replyLikes }} ·
            {{ nextLike ? '距 ' + nextLike.toLocaleString() + ' 赞还差 ' + (nextLike - likes) + ' 个赞' : '已达万赞' }}
          </p>
          <div class="badges">
            <section
              v-for="{ rule, progress, earned: date } in h.badges"
              :key="rule.code"
              :class="{ lit: progress >= rule.target }"
            >
              <div class="line">
                <component :is="icons[rule.group]" /><small>{{ rule.group }}</small>
              </div>
              <h3>{{ rule.name }}</h3>
              <small>{{ rule.description }} · {{ progress }} / {{ rule.target }}</small>
              <progress :aria-label="rule.name" :max="rule.target" :value="Math.min(progress, rule.target)"></progress>
              <small>{{
                progress >= rule.target
                  ? '已点亮 · ' + (date || '历史补录')
                  : date
                    ? '当前未达标 · 曾于 ' + date + ' 点亮'
                    : '还差 ' + (rule.target - progress)
              }}</small>
            </section>
          </div>
          <div class="labels">
            <button @click="go('posts')">参与讨论 <ArrowRight /></button
            ><button @click="go('activities')">参加测试 <ArrowRight /></button>
          </div>
        </template>
        <template v-if="tab === '成长明细'">
          <details>
            <summary>经验规则与等级门槛</summary>
            <p v-for="(rule, k) in h.rules" :key="k">
              {{ rule.label }} +{{ rule.points }} · 每天最多 {{ rule.cap }} 点
            </p>
            <p>回复他人的主帖，同日同帖只计一次。收到的有效赞不含自赞，超出经验上限仍计入成就。</p>
            <p>{{ h.names.map((v, i) => v + ' ' + h.levels[i]).join(' · ') }}</p>
          </details>
          <div class="labels filters">
            <select aria-label="行为类型" v-model="kind" @change="filter(day)">
              <option value="">全部行为</option>
              <option v-for="(rule, k) in h.rules" :key="k" :value="k">{{ rule.label }}</option>
            </select>
            <input aria-label="日期" type="date" v-model="day" @change="filter(day)" />
            <button v-if="day || kind" @click="selectDay('')">清空筛选</button>
          </div>
          <p v-if="visited">{{ day }} · 已登录访问社区，计入活跃天数，不增加经验。</p>
          <div v-for="(e, i) in h.events" :key="i" class="line entry">
            <div>
              <b>{{ h.rules[e.kind].label }}　+{{ e.points }}</b
              ><small>{{ e.date }} {{ e.note }}{{ e.issue ? ' · 提交于 ' + e.participated : '' }}</small>
            </div>
            <button v-if="e.issue" @click="openIssue(e.issue)">反馈 #{{ e.issue }}<ArrowRight /></button>
            <button v-else @click="openDiscussion(e.post, null, e.reply)">
              {{ e.reply ? '回复' : '主帖' }} #{{ e.reply || e.post }}<ArrowRight />
            </button>
          </div>
          <p v-if="!h.total && !visited">暂无符合条件的记录。<button @click="go('posts')">去参与讨论</button></p>
          <div v-if="h.total > 20" class="line">
            <button :disabled="page === 1" @click="filter(day, page - 1)">上一页</button>{{ page }} /
            {{ Math.ceil(h.total / 20)
            }}<button :disabled="page * 20 >= h.total" @click="filter(day, page + 1)">下一页</button>
          </div>
          <details v-if="h.adjustments.length">
            <summary>近期经验调整</summary>
            <p v-for="(a, i) in h.adjustments" :key="i">
              {{ String(a.day_key).slice(0, 10) }} · {{ h.rules[a.kind].label }} {{ a.delta }} · 有效记录变化
            </p>
          </details>
        </template>
        <HonorCalendar v-if="tab === '活跃日历'" :today="h.today" :day="day" :active="h.active" @select="selectDay" />
        <HonorDisplay
          v-else-if="tab === '展示设置'"
          v-model="form"
          :honors="h"
          :earned="earned"
          :pending="pending"
          @save="read(true)"
        />
      </article>
    </template>
  </div>
</template>
<style scoped>
.honors {
  display: grid;
  min-width: 0;
  gap: 18px;
  grid-template-columns: minmax(0, 1fr);
}
.honors .panel {
  padding: 24px;
}
.overview {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: 36px;
  align-items: center;
  background: linear-gradient(125deg, var(--soft), white 67%);
}
.summary .overview {
  grid-template-columns: 1fr;
  gap: 18px;
}
.summary .totals {
  padding-top: 16px;
  border-top: 1px solid var(--line);
}
.totals {
  display: grid;
  gap: 12px;
}
.line,
.labels {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.line {
  justify-content: space-between;
}
.overview h3 {
  color: var(--accent);
  font-size: 21px;
  margin: 20px 0 8px;
}
progress {
  display: block;
  appearance: none;
  height: 8px;
  width: 100%;
  border: 0;
  border-radius: 10px;
  overflow: hidden;
  margin: 10px 0;
  background: #e5eeec;
  accent-color: var(--accent);
}
progress::-webkit-progress-bar {
  background: #e5eeec;
}
progress::-webkit-progress-value {
  background: var(--accent);
  border-radius: 10px;
}
.gold {
  color: #885708;
  background: #fff2d5;
}
.tabs {
  gap: 18px;
  margin-bottom: 18px;
  border-bottom: 1px solid var(--line);
}
.tabs button {
  padding-bottom: 10px;
  color: var(--muted);
  border-bottom: 2px solid transparent;
}
.tabs [aria-pressed='true'] {
  color: var(--accent);
  border-color: currentColor;
  font-weight: 600;
}
.badges {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 210px), 1fr));
  gap: 14px;
  margin: 18px 0;
}
.badges section {
  padding: 18px;
  border: 1px solid var(--line);
  border-radius: 12px;
  color: var(--muted);
}
.badges svg {
  width: 23px;
  height: 23px;
}
.badges h3 {
  margin: 12px 0 5px;
}
.honors .lit {
  background: var(--soft);
  color: var(--accent);
  font-weight: 600;
}
.entry {
  padding: 13px 0;
  border-bottom: 1px solid var(--line);
}
.filters,
details {
  margin: 15px 0;
}
summary {
  cursor: pointer;
  color: var(--accent);
}
.honor-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(320px, 1fr);
  align-items: start;
  gap: 22px clamp(24px, 4vw, 56px);
}
@media (max-width: 820px) {
  .honor-layout {
    grid-template-columns: minmax(0, 1fr);
    gap: 18px;
  }
}
@media (max-width: 700px) {
  .overview {
    grid-template-columns: 1fr;
    gap: 18px;
  }
  .honors .panel {
    padding: 16px;
  }
  .tabs {
    gap: 12px;
  }
  .tabs button {
    font-size: 13px;
  }
}
</style>
