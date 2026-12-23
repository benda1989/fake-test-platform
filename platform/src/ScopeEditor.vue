<script setup>
import { ref, watch } from 'vue'
import { can, types, request } from './store'
import { dimensions, modes, newRule, describeScope } from './scope'
import ScopePicker from './ScopePicker.vue'
const props = defineProps({ state: Object, form: Object, editable: Boolean })
const scope = defineModel({ required: true })
const count = ref(null)
watch(
  scope,
  (_, __, cleanup) => {
    count.value = null
    if (!props.editable || !can('issues:view') || !scope.value.mode) return
    let active = true
    const timer = setTimeout(async () => {
      try {
        const x = await request('community/scope/preview', scope.value)
        if (active) count.value = x.count
      } catch {
        if (active) count.value = '暂不可用'
      }
    }, 350)
    cleanup(() => {
      active = false
      clearTimeout(timer)
    })
  },
  { deep: true, immediate: true },
)
function changeMode() {
  scope.value.rules = scope.value.mode === 'rules' ? [newRule()] : []
  scope.value.fallback = false
}
watch(
  () => props.form.rights.includes('feedback:reply'),
  (on) => {
    if (!on) scope.value.fallback = false
  },
)
</script>
<template>
  <div class="feedback-scope">
    <h3>反馈范围</h3>
    <p v-if="!editable">{{ describeScope(scope, state) }}</p>
    <template v-else>
      <label
        >授权方式<select v-model="scope.mode" @change="changeMode" required>
          <option disabled value="">请选择范围</option>
          <option value="rules">按条件限定</option>
          <option value="all">全部反馈（含未来新增）</option>
        </select></label
      >
      <label v-if="scope.mode === 'all' && form.rights.includes('feedback:reply')" class="check"
        ><input type="checkbox" v-model="scope.fallback" />作为兜底处理岗位</label
      >
      <template v-if="scope.mode === 'rules'">
        <small>同一行的三个条件须同时满足。多选会覆盖该行的全部组合，满足任一行即可。</small>
        <section class="rule" v-for="(r, i) in scope.rules" :key="i">
          <div class="bar">
            <strong>规则 {{ i + 1 }}</strong>
            <div class="actions">
              <button type="button" @click="scope.rules.splice(i + 1, 0, JSON.parse(JSON.stringify(r)))">
                复制一行
              </button>
              <button type="button" @click="scope.rules.splice(i, 1)">移除</button>
            </div>
          </div>
          <label
            >反馈类型<select v-model="r.type">
              <option value="any">不限</option>
              <option v-for="t in types" :key="t">{{ t }}</option>
            </select></label
          >
          <div class="part" v-for="(title, d) in dimensions" :key="d">
            <label
              >{{ title }}范围<select
                v-model="r[d].mode"
                @change="Object.assign(r[d], { items: [], groupId: null })"
              >
                <template v-for="(name, m) in modes" :key="m"
                  ><option v-if="m !== 'pending' || d === 'product'" :value="m">
                    {{ m === 'empty' && d === 'category' ? '未分类' : name }}
                  </option></template
                >
              </select></label
            >
            <ScopePicker v-if="r[d].mode === 'set'" v-model="r[d].items" :dimension="d" :state="state" />
            <select v-if="r[d].mode === 'group'" :aria-label="title + '组'" v-model="r[d].groupId" required>
              <option :value="null" disabled>请选择{{ title }}组</option>
              <option v-for="g in state.groups.filter((x) => x.dimension === d)" :key="g.id" :value="g.id">
                {{ g.name }} · {{ g.items.length }} 项
              </option>
            </select>
          </div>
        </section>
        <button type="button" class="outline" @click="scope.rules.push(newRule())">添加规则</button>
      </template>
      <p>{{ describeScope(scope, state) }}</p>
      <small v-if="count != null">本人可见范围内匹配 {{ count }} 条</small>
    </template>
  </div>
</template>
<style scoped>
.feedback-scope,
.rule,
.part {
  display: grid;
  gap: 12px;
  min-width: 0;
}
.feedback-scope {
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--soft, #f6f8fc);
}
.rule {
  background: white;
  padding: 16px;
  border-radius: 10px;
}
.part {
  grid-template-columns: minmax(140px, 1fr) minmax(0, 3fr);
  align-items: start;
}
.feedback-scope p {
  overflow-wrap: anywhere;
}
@media (max-width: 720px) {
  .part {
    grid-template-columns: 1fr;
  }
}
</style>
