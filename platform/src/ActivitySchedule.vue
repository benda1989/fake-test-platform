<script setup>
import { CalendarClock } from 'lucide-vue-next'
import { stages, range, inWindow } from './activityPlan'
defineEmits(['toggle'])
defineProps({ plan: Object, row: Object })
function alignFeedback(plan) {
  plan.feedbackStart = plan.testStart
  plan.feedbackEnd = plan.testEnd
}
const hints = {
  recruit: '前台开放报名',
  test: '已报名成员可进入测试网站',
  feedback: '仅进行中可提交，反馈时段须在测试时间内',
}
</script>
<template>
  <section v-if="plan" class="schedule">
    <label class="switch"
      ><input
        type="checkbox"
        v-model="plan.enabled"
        @change="$emit('toggle', $event.target.checked)"
      /><CalendarClock />按计划开放活动</label
    >
    <template v-if="plan.enabled">
      <small>按本地时间填写，开始时开放，结束时关闭。可在下方选择自动或手动状态。</small>
      <div class="step" v-for="(label, key, i) in stages" :key="key">
        <b
          ><span>{{ i + 1 }}</span
          >{{ label }}</b
        >
        <small>{{ hints[key] }}</small>
        <div class="times">
          <label v-for="edge in ['Start', 'End']"
            >{{ edge === 'Start' ? '开始时间' : '结束时间' }}
            <input
              type="datetime-local"
              required
              :aria-label="label + (edge === 'Start' ? '开始时间' : '结束时间')"
              v-model="plan[key + edge]"
            />
          </label>
        </div>
        <label v-if="key === 'test'"
          >测试网站登录地址<input
            type="url"
            required
            maxlength="1000"
            v-model.trim="plan.loginUrl"
            placeholder="https://…"
        /></label>
        <button
          type="button"
          v-if="key === 'feedback'"
          :disabled="!plan.testStart || !plan.testEnd"
          @click="alignFeedback(plan)"
        >
          与测试时间一致
        </button>
      </div>
    </template>
    <small v-else>使用手动状态。勾选后可设置三个环节的时间，取消勾选并保存会清除计划。</small>
  </section>
  <section v-else-if="row?.recruit_start" class="schedule">
    <div v-for="(label, key) in stages" :key="key" class="period" :class="{ current: inWindow(row, key) }">
      <b>{{ label }}</b
      ><span>{{ range(row, key) }}</span
      ><b v-if="inWindow(row, key)">开放中</b>
    </div>
  </section>
</template>
<style scoped>
.schedule {
  border: 1px solid var(--line);
  border-radius: 14px;
  padding: 16px;
  background: #f8fbfb;
  display: grid;
  gap: 10px;
  grid-template-columns: minmax(0, 1fr);
}
.schedule .switch,
.step b,
.period {
  display: flex;
  align-items: center;
  gap: 9px;
  flex-wrap: wrap;
}
.schedule .switch input {
  width: 17px;
  height: 17px;
  accent-color: var(--accent);
}
.step {
  border-top: 1px solid var(--line);
  padding-top: 12px;
  display: grid;
  gap: 6px;
  grid-template-columns: minmax(0, 1fr);
}
.step b span {
  color: white;
  background: var(--accent);
  width: 22px;
  border-radius: 50%;
  text-align: center;
  font-size: 13px;
}
.step button {
  justify-self: start;
}
.times {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 225px), 1fr));
  gap: 10px;
}
.schedule label {
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
}
.period {
  font-size: 13px;
}
.period b:first-child {
  min-width: 78px;
}
.current {
  color: var(--accent);
}
</style>
