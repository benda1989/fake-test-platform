<script setup>
import { computed, ref } from 'vue'
import { ChevronLeft, ChevronRight, CircleCheck, CircleDashed, LockKeyhole } from 'lucide-vue-next'

const props = defineProps({ today: String, active: Array, day: String })
defineEmits(['select'])
const weekdays = ['一', '二', '三', '四', '五', '六', '日']
const titles = [
  { days: 7, name: '社区活跃者' },
  { days: 15, name: '社区常客' },
  { days: 22, name: '社区勤耕者' },
]
const next = computed(() => titles.find(t => t.days > props.active.length))

// The server sends calendar dates in China time. Keep them as date-only values in every browser timezone.
const iso = time => new Date(time).toISOString().slice(0, 10)
const first = computed(() => iso(Date.parse(props.today) - 29 * 86400000))
const currentMonth = computed(() => props.today.slice(0, 7))
const selected = ref(props.day?.slice(0, 7) || '')
const month = computed(() => {
  if (selected.value < first.value.slice(0, 7) || selected.value > currentMonth.value) return currentMonth.value
  return selected.value
})
const start = computed(() => new Date(month.value + '-01T00:00:00Z'))
function move(offset) {
  selected.value = iso(Date.UTC(start.value.getUTCFullYear(), start.value.getUTCMonth() + offset, 1)).slice(0, 7)
}
const weeks = computed(() => {
  const year = start.value.getUTCFullYear()
  const index = start.value.getUTCMonth()
  const leading = (start.value.getUTCDay() + 6) % 7
  const days = new Date(Date.UTC(year, index + 1, 0)).getUTCDate()
  return Array.from({ length: Math.ceil((leading + days) / 7) }, (_, row) =>
    weekdays.map((_, col) => {
      const number = row * 7 + col + 1 - leading
      const date = iso(Date.UTC(year, index, number))
      return {
        date,
        number: Number(date.slice(-2)),
        outside: number < 1 || number > days,
        available: date >= first.value && date <= props.today,
        active: props.active.includes(date),
      }
    }),
  )
})
const shortDate = date => Number(date.slice(5, 7)) + '月' + Number(date.slice(8)) + '日'
</script>

<template>
  <div class="honor-layout">
    <div class="month">
      <div class="month-bar">
        <h3 aria-live="polite">{{ start.getUTCFullYear() }}年{{ start.getUTCMonth() + 1 }}月</h3>
        <div class="controls">
          <button aria-label="上个月" :disabled="month === first.slice(0, 7)" @click="move(-1)"><ChevronLeft /></button>
          <button @click="selected = ''" title="回到本月">今天</button>
          <button aria-label="下个月" :disabled="month === currentMonth" @click="move(1)"><ChevronRight /></button>
        </div>
      </div>
      <table class="calendar" :aria-label="month + ' 活跃日历'">
        <thead><tr><th v-for="w in weekdays" :key="w" scope="col">周{{ w }}</th></tr></thead>
        <tbody>
          <tr v-for="week in weeks" :key="week[0].date">
            <td v-for="cell in week" :key="cell.date">
              <span v-if="cell.outside" class="adjacent" aria-hidden="true">{{ cell.number }}</span>
              <button
                v-else
                :disabled="!cell.available"
                :aria-label="cell.date + (cell.active ? ' 已活跃' : cell.available ? '' : ' 统计期外')"
                :aria-current="cell.date === today ? 'date' : undefined"
                :class="{ active: cell.active }"
                @click="$emit('select', cell.date)"
              >
                <span>{{ cell.number }}</span>
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div class="legend">
        <span><i></i>已活跃</span><span><i class="ring"></i>{{ active.includes(today) ? '今日已活跃' : '今天' }}</span>
        <small>点击日期查看成长明细</small>
      </div>
    </div>
    <aside class="activity">
      <div class="period">
        <div class="meter" :style="{ '--fill': active.length * 12 + 'deg' }">
          <div><strong>{{ active.length }}</strong> 天</div>
        </div>
        <div>
          <h3>近 30 天活跃</h3>
          <small>{{ shortDate(first) }} 至 {{ shortDate(today) }}</small>
        </div>
      </div>
      <div class="milestones">
        <div v-for="t in titles" :key="t.days" :class="{ reached: active.length >= t.days }">
          <CircleCheck v-if="active.length >= t.days" />
          <CircleDashed v-else-if="t === next" />
          <LockKeyhole v-else />
          {{ t.name }}
          <span v-if="t === next">还差 {{ t.days - active.length }} 天</span>
          <span v-else-if="active.length >= t.days">已达成</span>
          <b>{{ t.days }} 天</b>
        </div>
      </div>
      <small>登录、登录后回访、发帖、回复他人主帖或提交获确认的反馈都算活跃。每天只计一次，访问不增加经验。</small>
      <small v-if="active.includes(first)">明天将有 1 个活跃日移出统计期。</small>
    </aside>
  </div>
</template>

<style scoped>
.month { min-width: 0 }
.month-bar, .controls, .legend, .legend span, .period, .milestones > div {
  display: flex;
  align-items: center;
}
.month-bar { justify-content: space-between; margin-bottom: 12px }
.month-bar h3 { font-size: 19px }
.controls { gap: 4px }
.controls button {
  min-width: 34px;
  min-height: 34px;
  border-radius: 8px;
  color: inherit;
}
.controls button:nth-child(2) { padding: 0 12px; border: 1px solid var(--line); font-size: 13px }
.controls button:hover:not(:disabled), .calendar button:hover:not(:disabled) {
  color: var(--accent);
  background: var(--soft);
}
.controls button:disabled, .calendar button:disabled { cursor: default }
.controls button:disabled { opacity: .3 }
.calendar {
  width: 100%;
  min-width: 0;
  table-layout: fixed;
  border-collapse: collapse;
  font-variant-numeric: tabular-nums;
}
.calendar th, .calendar td {
  padding: 0;
  border: 0;
  text-align: center;
}
.calendar th {
  height: 34px;
  font-size: 13px;
  font-weight: 500;
  color: var(--muted);
  background: #f5f8f8;
}
.calendar th:first-child { border-radius: 8px 0 0 8px }
.calendar th:last-child { border-radius: 0 8px 8px 0 }
.calendar tr + tr { border-top: 1px solid var(--line) }
.calendar td { height: 50px }
.calendar button {
  display: grid;
  place-items: center;
  width: 100%;
  height: 100%;
  padding-bottom: 4px;
  border-radius: 8px;
  color: inherit;
  position: relative;
  font-size: 15px;
}
.calendar button:disabled { opacity: 1; color: #a2afb0 }
.adjacent { color: #ccd4d4 }
.calendar button span {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
}
.calendar .active { color: var(--accent); font-weight: 700 }
.calendar [aria-current] span { box-shadow: inset 0 0 0 1.5px var(--accent); color: var(--accent); font-weight: 700 }
.calendar .active::after, .legend i {
  content: '';
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--accent);
}
.calendar .active::after { position: absolute; bottom: 3px }
.legend { gap: 16px; color: var(--muted); border-top: 1px solid var(--line); padding-top: 14px; font-size: 13px }
.legend span { gap: 7px }
.legend .ring { height: 11px; width: 11px; background: none; border: 1.5px solid var(--accent) }
.legend small { margin-left: auto; color: inherit }
.activity { padding: 22px 24px; background: #f6f9f9; border-radius: 14px; align-self: start }
.period { gap: 16px }
.period h3 { font-size: 17px; margin-bottom: 3px }
.meter {
  display: grid;
  place-items: center;
  width: 76px;
  height: 76px;
  flex: none;
  border-radius: 50%;
  background: conic-gradient(var(--accent) var(--fill), #dfeae9 0);
}
.meter div {
  text-align: center;
  width: 65px;
  line-height: 65px;
  border-radius: 50%;
  background: #f6f9f9;
  color: var(--accent);
  font-size: 13px;
}
.meter strong { font-size: 23px; line-height: 1 }
.milestones { margin: 18px 0 14px; padding: 12px 0; border-block: 1px solid var(--line) }
.milestones > div { min-height: 39px; gap: 10px; font-size: 14px }
.milestones svg { color: #87999b; width: 16px }
.milestones span, .milestones .reached svg, .milestones svg.lucide-circle-dashed { color: var(--accent) }
.milestones span { font-size: 12px }
.milestones b { margin-left: auto; font-weight: 600 }
.activity small { color: var(--muted); line-height: 1.8 }
@media (max-width: 900px) {
  .activity { padding: 16px }
}
@media (max-width: 540px) {
  .calendar th, .legend, .legend small { font-size: 12px }
  .calendar td { height: 46px }
  .calendar button { font-size: 14px }
  .calendar button span { width: 28px; height: 28px }
  .legend { flex-wrap: wrap; gap: 8px 12px }
  .milestones > div { gap: 6px }
}
</style>
