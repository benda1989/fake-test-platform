<script setup>
import { ref, computed } from 'vue'
import { ChevronDown, Layers3, PencilLine, Plus } from 'lucide-vue-next'
import ScopePicker from './ScopePicker.vue'
import { dimensions } from './scope'
import { request, toast, confirmAction } from './store'
const { state } = defineProps({ state: Object })
const emit = defineEmits(['reload'])
const form = ref(),
  busy = ref(false)
function edit(g) {
  form.value = g ? { ...g, items: [...g.items] } : { dimension: 'product', name: '', items: [] }
}
const impact = computed(() => [
  ...new Set(
    (form.value?.affected || []).map((a) => {
      const r = state.roles.find((r) => r.id === a.role_id)
      return (
        a.name +
        ' · ' +
        (a.person || '未分配') +
        ' · ' +
        r.rights
          .filter((k) => k === 'issues:view' || state.pages.issues.includes(k))
          .map((k) => state.labels[k])
          .join('、')
      )
    }),
  ),
])
async function save(remove) {
  const { dimension, name, items, id } = form.value
  const old = state.groups.find((g) => g.id === id)?.items || []
  const delta =
    '加入 ' +
    items.filter((x) => !old.includes(x)).length +
    ' 项，移出 ' +
    old.filter((x) => !items.includes(x)).length +
    ' 项'
  if (
    !(await confirmAction({
      title: remove ? '删除分组' : '保存反馈范围分组',
      action: remove ? '删除' : '保存',
      danger: remove,
      message: remove ? '确定删除「' + name + '」吗？' : delta + '。关联角色将在下次请求时使用新范围。',
      details: { 影响: impact.value.join('，') || '暂无关联角色' },
    }))
  )
    return
  busy.value = true
  try {
    await request('community/scope/group', { id, dimension, name, items, version: state.version, remove })
    form.value = null
    emit('reload')
    toast('分组已更新')
  } catch (e) {
    toast(e.message)
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <details class="group-panel">
    <summary>
      <Layers3 />
      反馈范围分组
      <span>{{ state.groups.length }}</span>
      <ChevronDown class="chevron" />
    </summary>
    <div class="group-content">
      <template v-if="!form">
        <div class="group-tools">
          <small>按产品或板块分组，可在角色的反馈范围中直接引用。</small>
          <button type="button" class="outline" @click="edit()"><Plus />新增分组</button>
        </div>
        <div v-if="state.groups.length" class="group-list">
          <button
            type="button"
            v-for="g in state.groups"
            :key="g.id"
            :aria-label="dimensions[g.dimension] + '组 · ' + g.name + '（' + g.items.length + '）'"
            @click="edit(g)"
          >
            <span class="tag">{{ dimensions[g.dimension] }}组</span>
            <b>{{ g.name }}</b>
            <small>{{ g.items.length }} 项</small>
            <PencilLine />
          </button>
        </div>
      </template>
      <form v-else class="group-form" @submit.prevent="save(false)">
        <h3>{{ form.id ? '编辑分组' : '新增分组' }}</h3>
        <div class="admin-grid">
          <label>分组名称<input v-model.trim="form.name" maxlength="50" required placeholder="输入分组名称" /></label>
          <label>分组维度
            <select v-model="form.dimension" :disabled="!!form.id" @change="form.items = []">
              <option v-for="(title, d) in dimensions" :key="d" :value="d">{{ title }}</option>
            </select>
          </label>
        </div>
        <ScopePicker v-model="form.items" :dimension="form.dimension" :key="form.dimension" :state="state" />
        <small v-if="!form.items.length">空分组不会匹配任何反馈</small>
        <div v-if="impact.length" class="impact">
          <b>关联角色与人员</b>
          <p v-for="line in impact" :key="line">{{ line }}</p>
        </div>
        <div class="actions">
          <button
            v-if="form.id"
            type="button"
            class="danger"
            :title="impact.length ? '请先解除角色关联' : ''"
            @click="save(true)"
            :disabled="busy || !!impact.length"
          >删除分组</button>
          <button type="button" class="outline" :disabled="busy" @click="form = null">取消</button>
          <button type="submit" class="primary" :disabled="busy || !form.name">保存分组</button>
        </div>
      </form>
    </div>
  </details>
</template>
<style scoped>
.group-panel { border-bottom: 1px solid var(--line); font-size: 14px }
.group-panel > summary {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 62px;
  padding: 14px 22px;
  color: inherit;
  font-weight: 600;
  list-style: none;
  border-radius: 14px 14px 0 0;
}
.group-panel > summary::-webkit-details-marker { display: none }
.group-panel > summary:hover, .group-list button:hover { background: #f6f9f9 }
summary svg { color: var(--accent) }
summary span {
  padding: 0 7px;
  border-radius: 12px;
  background: var(--soft);
  color: var(--accent);
  font-size: 12px;
}
.chevron { margin-left: auto; color: var(--muted) }
.group-panel[open] .chevron { transform: rotate(180deg) }
.group-content {
  padding: 16px 22px;
  border-top: 1px solid var(--line);
  background: #f6f9f9;
}
.group-tools { display: flex; justify-content: space-between; align-items: center; gap: 12px }
.group-tools button { padding: 7px 12px }
.group-list {
  margin-top: 14px;
  background: white;
  border: 1px solid var(--line);
  border-radius: 10px;
  max-height: 280px;
  overflow: auto;
}
.group-list button {
  color: inherit;
  width: 100%;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto auto;
  gap: 14px;
  text-align: left;
  padding: 12px 14px;
}
.group-list button + button { border-top: 1px solid var(--line) }
.group-list svg { color: var(--accent); width: 16px }
.group-form { display: grid; gap: 16px; grid-template-columns: minmax(0, 1fr) }
.group-form label { display: grid; gap: 6px; font-weight: 550; min-width: 0 }
.group-form label :is(select, input) { width: 100%; height: 40px; font-weight: 400 }
.group-form .picker { border: 1px solid var(--line); background: white; border-radius: 10px; padding: 14px }
.impact p { color: var(--muted) }
.actions { justify-content: flex-end; flex-wrap: wrap }
.actions .danger { margin-right: auto }
@media (max-width: 600px) {
  .group-panel > summary, .group-content { padding: 12px 14px }
  .group-tools { flex-wrap: wrap }
  .group-list button { padding: 10px; gap: 8px }
  .actions button { padding-inline: 10px }
}
</style>
