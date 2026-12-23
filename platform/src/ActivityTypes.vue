<script setup>
import { ref } from 'vue'
import { request, toast, can, load } from './store'
defineProps({ items: Array })
const current = ref(),
  busy = ref(false)
function edit(row = {}) {
  current.value = { id: row.id, name: row.name || '', sort: row.sort_no || 1, enabled: row.enabled !== 0 }
}
async function save() {
  busy.value = true
  try {
    await request('community/activity/types', current.value)
    current.value = null
    await load()
    toast('活动类型已保存')
  } catch (e) {
    toast(e.message)
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <details v-if="can('activity:type')">
    <summary>管理活动类型</summary>
    <div class="actions">
      <button v-for="t in items" :key="t.id" @click="edit(t)">
        {{ t.name }}{{ t.enabled ? '' : '（已停用）' }}
      </button>
      <button class="outline" @click="edit()">新增类型</button>
    </div>
    <form class="actions" v-if="current" @submit.prevent="save">
      <label>类型名称<input v-model.trim="current.name" maxlength="50" required /></label>
      <label>排序<input type="number" v-model.number="current.sort" required min="1" max="9999" /></label>
      <label class="check"><input type="checkbox" v-model="current.enabled" />启用</label>
      <button class="primary" :disabled="busy">保存类型</button
      ><button type="button" @click="current = null">取消</button>
    </form>
  </details>
</template>
<style scoped>
details {
  margin: 12px 0;
}
summary {
  cursor: pointer;
  color: var(--accent);
}
.actions {
  margin-top: 10px;
  flex-wrap: wrap;
  gap: 12px;
}
</style>
