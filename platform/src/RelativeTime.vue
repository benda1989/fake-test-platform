<script setup>
import { computed, ref, watch } from 'vue'
import { stamp } from './store'
const props = defineProps({ value: String })

// The community API uses China Standard Time for timestamps without an offset.
const dateTime = computed(() => {
  const value = (props.value || '').replace(' ', 'T')
  return /^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d+)?)?$/.test(value) ? value + '+08:00' : value
})
const label = ref('')
const minute = 60_000
const hour = 60 * minute
const day = 24 * hour

// Schedule each timestamp at its own next boundary, independently of data refreshes.
watch(
  dateTime,
  (value, _, cleanup) => {
    const created = Date.parse(value)
    if (!Number.isFinite(created)) {
      label.value = stamp(props.value)
      return
    }
    let timer
    function update() {
      const elapsed = Math.max(0, Date.now() - created)
      const unit = elapsed < hour ? minute : elapsed < day ? hour : day
      const count = Math.floor(elapsed / unit)
      if (elapsed < minute) label.value = '刚刚'
      else if (unit === minute) label.value = count + '分钟前'
      else if (unit === hour) label.value = count + '小时前'
      else if (count < 30) label.value = count + '天前'
      else if (count < 365) label.value = Math.min(11, Math.floor(count / 30)) + '个月前'
      else label.value = Math.floor(count / 365) + '年前'
      timer = setTimeout(update, unit - (elapsed % unit))
    }
    update()
    cleanup(() => clearTimeout(timer))
  },
  { immediate: true },
)
</script>

<template>
  <time :datetime="dateTime" :title="stamp(value)">{{ label }}</time>
</template>
