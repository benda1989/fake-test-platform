<script setup>
import { ref, watch, computed } from 'vue'
import { admin, pagination as p, section, more, jump, pageSize, pendingList, listError, load } from './store'
const end = ref()
const pages = computed(() => Math.max(1, Math.ceil(p.value.total / pageSize.value)))
watch(end, (el, _, cleanup) => {
  if (!el) return
  const obs = new IntersectionObserver(
    ([e]) => {
      if (e.isIntersecting && !listError.value) more()
    },
    { rootMargin: '180px' },
  )
  obs.observe(el)
  cleanup(() => obs.disconnect())
})
</script>
<template>
  <div class="bar paging">
    <template v-if="listError">{{ listError }}<button @click="p.cursor ? more() : load()">重试</button></template>
    <template v-else-if="admin && p.page">
      <small>共 {{ p.total }} 条记录</small>
      <select aria-label="每页条数" :value="pageSize" @change="jump(1, +$event.target.value)">
        <option value="20">20 条 / 页</option>
        <option value="50">50 条 / 页</option>
      </select>
      <button :disabled="p.page <= 1" @click="jump(p.page - 1)">上一页</button>
      <label
        >第
        <input
          type="number"
          aria-label="跳页"
          :value="p.page"
          min="1"
          :max="pages"
          @change="jump(Math.max(1, Math.min(pages, +$event.target.value)))"
        />
        / {{ pages }} 页</label
      >
      <button :disabled="p.page >= pages" @click="jump(p.page + 1)">下一页</button>
    </template>
    <template v-else-if="!admin"
      ><small v-if="pendingList">正在加载…</small>
      <template v-else-if="p.cursor"
        ><span v-if="['posts', 'activities', 'circles'].includes(section)" ref="end" /><button
          class="outline"
          @click="more"
        >
          加载更多
        </button></template
      >
      <small v-else-if="p.total">已到底 · 共 {{ p.total }} 条</small></template
    >
  </div>
</template>
<style>
.bar.paging {
  flex-wrap: wrap;
  justify-content: center;
  gap: 14px;
  border: none;
}
.bar.paging:empty { display: none }
.paging input {
  width: 70px;
}
</style>
