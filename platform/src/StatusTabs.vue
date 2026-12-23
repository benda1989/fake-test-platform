<script setup>
import { pagination } from './store'
defineProps({
  tabs: Array,
  labels: Object,
  selected: String,
  groupLabel: { type: String, default: '状态筛选' },
  hideCounts: Boolean,
})
const emit = defineEmits(['select'])
</script>

<template>
  <div class="status-row">
    <div class="shortcuts" role="group" :aria-label="groupLabel">
      <button
        v-for="label in tabs"
        :key="label"
        :aria-pressed="(selected || '全部') === label"
        @click="emit('select', label)"
      >
        {{ labels?.[label] || label }} <span v-if="!hideCounts">{{ pagination.counts?.[label] ?? 0 }}</span>
      </button>
    </div>
    <slot />
  </div>
</template>

<style scoped>
.status-row,
.shortcuts {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.status-row {
  --tab-edge: -14px;
  justify-content: space-between;
  padding: 14px 18px;
  border-bottom: 1px solid var(--line);
}
.shortcuts button {
  padding: 10px 13px;
  min-height: 42px;
  border-radius: 9px;
  color: var(--muted);
  gap: 7px;
  font-size: 14px;
}
.shortcuts button:hover {
  color: var(--accent);
  background: #f5f8f8;
}
.shortcuts button[aria-pressed='true'] {
  background: var(--soft);
  color: var(--accent);
  font-weight: 650;
}
.shortcuts span {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
@media (max-width: 920px) {
  .status-row {
    --tab-edge: -12px;
    padding: 12px;
  }
  .shortcuts {
    gap: 2px;
  }
  .shortcuts button {
    padding: 8px;
    gap: 5px;
  }
}
@media (max-width: 740px) {
  .status-row {
    padding: 10px;
  }
  .shortcuts {
    flex: 1 0 100%;
    display: grid;
    grid-auto-flow: column;
    grid-auto-columns: minmax(0, 1fr);
  }
  .mine-page .shortcuts {
    grid-auto-columns: minmax(min-content, 1fr);
    white-space: nowrap;
  }
  .shortcuts button {
    gap: 3px;
    padding: 7px 0;
    font-size: 13px;
    flex-direction: column;
    line-height: 1.35;
  }
  .shortcuts span {
    font-size: 14px;
    order: -1;
    font-weight: 650;
  }
  .status-row :slotted(.primary) {
    width: 100%;
  }
}
@media (max-width: 410px) {
  .shortcuts button {
    font-size: 12px;
  }
}
</style>
