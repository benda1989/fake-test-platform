<script setup>
import { computed } from 'vue'
import { ChartNoAxesColumn, Award, Medal, Eye, LockKeyhole } from 'lucide-vue-next'
import { data, blocked } from './store'
import UserAvatar from './UserAvatar.vue'

const props = defineProps({ honors: Object, earned: Array, pending: Boolean })
const form = defineModel({ required: true })
defineEmits(['save'])
const changed = computed(() => ['level', 'title', 'badge'].some(key => form.value[key] !== props.honors.display[key]))
const preview = computed(() => {
  const badge = props.earned.find(b => b.rule.code === form.value.badge)
  return [
    form.value.level && 'Lv.' + props.honors.level,
    form.value.title && props.honors.title,
    badge && '✦ ' + badge.rule.name,
  ].filter(Boolean).join(' · ')
})
</script>

<template>
  <form class="honor-layout" @submit.prevent="$emit('save')">
    <fieldset :disabled="pending || blocked">
      <label>
        <ChartNoAxesColumn />
        <span>显示等级<small>Lv.{{ honors.level }} · {{ honors.name }}</small></span>
        <input type="checkbox" aria-label="显示等级" v-model="form.level" />
      </label>
      <label>
        <Award />
        <span>显示当前活跃称号
          <small>{{ honors.title || '再活跃 ' + (7 - honors.active.length) + ' 天可获得「社区活跃者」' }}</small>
        </span>
        <input type="checkbox" aria-label="显示当前活跃称号" v-model="form.title" :disabled="!honors.title" />
      </label>
      <label>
        <Medal />
        <span>佩戴勋章<small>{{ earned.length ? '已解锁 ' + earned.length + ' 枚，可佩戴 1 枚' : '暂未解锁勋章' }}</small></span>
        <select v-model="form.badge" aria-label="佩戴勋章" :disabled="!earned.length">
          <option value="">不佩戴</option>
          <option v-for="b in earned" :key="b.rule.code" :value="b.rule.code">{{ b.rule.name }}</option>
        </select>
      </label>
    </fieldset>
    <aside class="preview">
      <h3><Eye />讨论页预览</h3>
      <div class="byline" aria-live="polite">
        <UserAvatar :name="data.name" :version="data.profile?.avatar" />
        <div>
          <b>{{ data.name }}</b>
          <span class="tag" v-if="preview">{{ preview }}</span>
        </div>
      </div>
      <p>登录成员可在帖子和回复中看到此署名。</p>
      <small><LockKeyhole />经验值、获赞数和活跃记录仅自己可见。</small>
    </aside>
    <div class="save-row">
      <button class="primary" :disabled="pending || blocked || !changed">保存展示设置</button>
      <button v-if="changed" type="button" :disabled="pending" @click="form = { ...honors.display }">撤销更改</button>
      <small v-if="blocked">账号受限，暂时无法修改展示设置。</small>
    </div>
  </form>
</template>

<style scoped>
fieldset { padding: 0; margin: 0; border: 0; min-width: 0 }
label {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 14px;
  min-height: 82px;
  padding: 12px 0;
  cursor: pointer;
}
label + label { border-top: 1px solid var(--line) }
label > svg {
  box-sizing: content-box;
  width: 19px;
  height: 19px;
  padding: 9px;
  border-radius: 10px;
  background: var(--soft);
  color: var(--accent);
}
label > span { font-weight: 600 }
label small { margin-top: 3px; font-weight: 400; color: var(--muted) }
label:has(:disabled) { cursor: default }
select { width: 154px }
input[type=checkbox] {
  appearance: none;
  border: 0;
  background: #bccacc;
  width: 42px;
  height: 24px;
  padding: 3px;
  border-radius: 20px;
  margin: 0;
  cursor: pointer;
}
input[type=checkbox]::before {
  content: '';
  display: block;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: white;
  box-shadow: 0 1px 3px #19353830;
}
input[type=checkbox]:checked { background: var(--accent) }
input[type=checkbox]:checked::before { transform: translateX(18px) }
input[type=checkbox]:focus-visible { outline: 2px solid var(--accent); outline-offset: 3px }
input[type=checkbox]:disabled, select:disabled { cursor: not-allowed; opacity: .52 }
.preview { padding: 22px 24px; border-radius: 14px; background: #f6f9f9; min-width: 0 }
.preview h3, .preview small, .byline, .save-row {
  display: flex;
  align-items: center;
  gap: 9px;
}
.preview h3 { font-size: 16px }
.preview h3 svg { color: var(--accent) }
.byline {
  background: white;
  padding: 20px 16px;
  border: 1px solid var(--line);
  border-radius: 10px;
  margin: 18px 0;
}
.byline > div { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; min-width: 0 }
.byline b, .byline .tag { white-space: normal; overflow-wrap: anywhere; max-width: 100% }
.preview p { font-size: 14px; margin-bottom: 8px; color: #43575a }
.preview small { color: var(--muted); align-items: flex-start; gap: 6px }
.preview small svg { width: 14px; height: 20px }
.save-row { grid-column: 1/-1; flex-wrap: wrap; gap: 16px }
.save-row .primary:disabled { cursor: default }
@media (max-width: 900px) {
  .preview { padding: 16px }
}
@media (max-width: 540px) {
  label { gap: 10px }
  label > svg { width: 17px; height: 17px; padding: 7px }
  select { grid-column: 2/-1; width: 100% }
  .byline { padding: 14px 12px; margin: 12px 0 }
  .save-row { gap: 12px }
}
</style>
