<script setup>
import { computed } from 'vue'
import { adminActivityLabel, manualStates } from './activityPlan'
import EntryLogo from './EntryLogo.vue'

const props = defineProps({ item: { type: Object, required: true } })
const selected = defineModel({ type: String, required: true })
const modes = computed(() => props.item.recruit_start ? ['自动', ...manualStates] : manualStates)
const descriptions = {
  自动: '根据招募和测试时间切换状态',
  草稿: '前台隐藏，暂停报名和反馈',
  发布: '开放招募，接受用户报名',
  待测试: '停止招募，等待测试开始',
  进行中: '停止报名，可按计划提交反馈',
  结束: '前台隐藏，保留报名和反馈记录',
}
</script>

<template>
  <div class="status-summary">
    <EntryLogo kind="activities" :item="item" />
    <div>
      <b>{{ item.title }}</b>
      <small>当前状态 · {{ adminActivityLabel(item) }}{{ Number(item.automatic) ? '（自动切换）' : '' }}</small>
    </div>
  </div>
  <fieldset class="status-options">
    <legend>选择状态</legend>
    <label v-for="mode in modes" :key="mode">
      <input v-model="selected" type="radio" name="activity-status" :value="mode" :aria-label="mode === '自动' ? '自动切换' : mode" />
      <span>{{ mode === '自动' ? '自动切换' : mode }}</span>
      <small>{{ descriptions[mode] }}</small>
    </label>
  </fieldset>
  <small v-if="item.recruit_start && selected !== '自动'" class="schedule-note">
    手动设置会暂停自动切换。报名、测试和反馈仍受原计划时间限制。
  </small>
</template>

<style scoped>
.status-summary {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 16px;
  overflow-wrap: anywhere;
}
.status-summary small {
  margin-top: 1px;
}
.status-options {
  margin: 0;
  padding: 0;
  min-width: 0;
  border: 0;
}
.status-options legend {
  padding: 0;
  margin-bottom: 8px;
  font-weight: 600;
}
.status-options label {
  grid-template-columns: 16px 5em minmax(0, 1fr);
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 9px;
  align-items: center;
  cursor: pointer;
}
.status-options label + label {
  margin-top: 7px;
}
.status-options input {
  margin: 0;
  padding: 0;
  width: 16px;
  height: 16px;
  accent-color: var(--accent);
  cursor: pointer;
}
.status-options label:hover {
  background: #f6f9f9;
}
.status-options label:has(:checked) {
  background: var(--soft);
  border-color: var(--accent);
  color: var(--accent);
}
.status-options label:has(:focus-visible) {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.status-options small, small.schedule-note {
  font-weight: 400;
  margin: 0;
  color: var(--muted);
}
@media (max-width: 480px) {
  .status-options label {
    grid-template-columns: 16px 1fr;
    gap: 1px 10px;
    padding: 7px 10px;
  }
  .status-options input {
    grid-row: span 2;
  }
}
</style>
