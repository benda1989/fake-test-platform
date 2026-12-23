<script setup>
import { ref, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'
import { ArrowDown, ArrowUp, Image, Plus, Trash2, Upload, X } from 'lucide-vue-next'
import { request } from './store'

const props = defineProps({ banners: Array, edit: Boolean, images: Object, thumbnails: Function })
const emit = defineEmits(['apply', 'cancel'])
const modal = ref()
const selected = ref(0)
const current = computed(() => props.banners[selected.value])
const uploading = ref(false)
const error = ref('')
onMounted(() => modal.value.showModal())
onBeforeUnmount(() => modal.value.close())

function cancel() {
  if (!uploading.value) emit('cancel')
}
function select(i) {
  selected.value = i
  error.value = ''
  nextTick(() => modal.value?.querySelector('[aria-pressed="true"]')?.scrollIntoView({ block: 'nearest', inline: 'nearest' }))
}
function add() {
  props.banners.push({ image: '', alt: '', group: '', href: '', enabled: true, start: '', end: '' })
  select(props.banners.length - 1)
}
function move(delta) {
  const to = selected.value + delta
  props.banners.splice(to, 0, props.banners.splice(selected.value, 1)[0])
  select(to)
}
function remove() {
  props.banners.splice(selected.value, 1)
  select(Math.max(0, Math.min(selected.value, props.banners.length - 1)))
}
function apply() {
  for (const [i, b] of props.banners.entries()) {
    let problem = ''
    if (!b.image) problem = '请上传图片'
    else if (!b.alt.trim()) problem = '请填写替代文本'
    else if (b.start && b.end && new Date(b.start) >= new Date(b.end)) problem = '下线时间应晚于上线时间'
    if (problem) {
      select(i)
      error.value = '第 ' + (i + 1) + ' 张，' + problem
      return
    }
  }
  emit('apply')
}
async function upload(e) {
  const file = e.target.files[0]
  if (!file) return
  e.target.value = ''
  error.value = ''
  if (file.size > 3000000) {
    error.value = '图片不能超过 3 MB'
    return
  }
  uploading.value = true
  const b = current.value
  try {
    const image = await new Promise((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(reader.result)
      reader.onerror = () => reject(new Error('文件读取失败'))
      reader.readAsDataURL(file)
    })
    const uploaded = await request('community/site/image', { image })
    await props.thumbnails([uploaded])
    b.image = uploaded.image
  } catch (e) {
    error.value = e.message
  } finally {
    uploading.value = false
  }
}
function local(value) {
  if (!value) return ''
  const date = new Date(value)
  return new Date(+date - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
}
function time(key, value) {
  current.value[key] = value ? new Date(value).toISOString() : ''
}
</script>

<template>
  <dialog ref="modal" class="admin-modal banner-manager" aria-labelledby="banner-title" @cancel.prevent="cancel">
    <div class="bar">
      <h2 id="banner-title">管理 Banner <small>{{ banners.length }} / 10</small></h2>
      <button aria-label="关闭" :disabled="uploading" @click="cancel"><X /></button>
    </div>
    <div v-if="current" class="workspace">
      <aside>
        <button v-if="edit" class="outline" :disabled="uploading || banners.length >= 10" @click="add"><Plus />添加横幅</button>
        <div class="choices">
          <button v-for="(b, i) in banners" :key="i" :aria-label="'选择横幅 ' + (i + 1)"
            :aria-pressed="selected === i" :disabled="uploading" @click="select(i)">
            <img v-if="images[b.image]" :src="images[b.image]" alt="" />
            <Image v-else />
            <span>
              <b>{{ b.alt || '横幅 ' + (i + 1) }}</b>
              <small>{{ !b.image ? '待上传' : b.enabled ? '已启用' : '已停用' }}{{ b.group ? ' · ' + b.group : '' }}</small>
            </span>
          </button>
        </div>
      </aside>
      <article class="banner-item" :key="selected">
        <div class="actions">
          <label class="check"><input type="checkbox" v-model="current.enabled" :disabled="!edit" />启用</label>
          <template v-if="edit">
            <button aria-label="上移横幅" title="上移" :disabled="uploading || !selected" @click="move(-1)"><ArrowUp /></button>
            <button aria-label="下移横幅" title="下移" :disabled="uploading || selected === banners.length - 1" @click="move(1)"><ArrowDown /></button>
            <button class="danger" :disabled="uploading" @click="remove"><Trash2 />移除</button>
          </template>
        </div>
        <label class="artwork">
          <img v-if="images[current.image]" :src="images[current.image]" :alt="current.alt" />
          <span v-if="edit"><Upload />{{ uploading ? '上传中…' : current.image ? '替换图片' : '上传图片' }}</span>
          <Image v-else-if="!images[current.image]" />
          <input v-if="edit" type="file" aria-label="上传或替换图片" accept="image/png,image/jpeg" :disabled="uploading" @change="upload" />
        </label>
        <small v-if="edit">建议使用 4 比 1 横图，PNG 或 JPEG，最大 3 MB。</small>
        <fieldset :disabled="!edit">
          <label>替代文本<input v-model="current.alt" maxlength="100" required placeholder="简短描述图片内容" /></label>
          <label>图片分组<input v-model.trim="current.group" list="banner-groups" maxlength="30" placeholder="可选，如新品推荐" /></label>
          <label class="link">跳转地址<input v-model.trim="current.href" placeholder="#activities/1 或获准的 HTTPS 地址" /></label>
          <label v-for="k in ['start', 'end']" :key="k">
            {{ k === 'start' ? '上线时间' : '下线时间' }}（本地）
            <input type="datetime-local" :value="local(current[k])" @change="time(k, $event.target.value)" />
          </label>
        </fieldset>
      </article>
    </div>
    <div v-else class="empty-banners">
      <Image />
      <h3>还没有横幅</h3>
      <small>没有生效图片时，首页显示标题与按钮。</small>
      <button class="primary" v-if="edit" @click="add"><Plus />添加横幅</button>
    </div>
    <div class="foot actions">
      <small v-if="error" role="alert" class="danger">{{ error }}</small>
      <small v-else-if="edit">应用后，保存草稿并发布才会在前台生效。</small>
      <button :disabled="uploading" @click="cancel">{{ edit ? '取消' : '完成' }}</button>
      <button v-if="edit" class="primary" :disabled="uploading" @click="apply">应用更改</button>
    </div>
  </dialog>
</template>

<style scoped>
:global(html:has(.banner-manager[open])) { overflow: hidden }
.banner-manager { width: min(920px, 95vw); overflow: hidden }
.banner-manager[open] { display: flex; flex-direction: column }
.bar, .foot { flex: none }
h2 small { margin-left: 8px; font-size: 13px; font-weight: 500 }
button:disabled { opacity: .45; cursor: not-allowed }
.workspace { display: grid; min-height: 0; grid-template-columns: 242px minmax(0, 1fr) }
aside { display: flex; flex-direction: column; min-height: 0; padding: 16px; gap: 12px; background: #f6f9f9; border-right: 1px solid var(--line) }
aside > button { background: white }
.choices { display: flex; flex-direction: column; gap: 6px; overflow: auto; padding: 4px; margin: -4px }
.choices button {
  display: grid;
  grid-template-columns: 64px minmax(0, 1fr);
  text-align: left;
  gap: 10px;
  padding: 9px;
  border-radius: 10px;
  border: 1px solid transparent;
  color: inherit;
}
.choices button:hover { background: white }
.choices button[aria-pressed=true] { color: var(--accent); background: var(--soft); border-color: var(--accent) }
.choices img, .choices svg { width: 64px; height: 40px; border-radius: 6px; object-fit: cover; background: white }
.choices svg { color: var(--muted); padding: 10px }
.choices b, .choices small { display: block; overflow: hidden; white-space: nowrap; text-overflow: ellipsis }
.banner-item { padding: 18px 24px 24px; overflow: auto; font-size: 14px; min-width: 0 }
.banner-item .actions { margin-bottom: 12px; gap: 14px }
.check { margin-right: auto }
.artwork {
  display: grid;
  position: relative;
  place-items: center;
  width: 100%;
  aspect-ratio: 4;
  background: #f6f9f9;
  border: 1px dashed #b8cbcd;
  border-radius: 10px;
  overflow: hidden;
  min-height: 88px;
  margin-bottom: 6px;
}
.artwork:focus-within, .artwork:hover { border-color: var(--accent) }
.artwork input, .artwork img { position: absolute; inset: 0; height: 100%; width: 100%; object-fit: contain }
.artwork input { opacity: 0; cursor: pointer }
.artwork span { display: inline-flex; align-items: center; gap: 6px; color: var(--accent); padding: 6px 10px; border-radius: 7px }
.artwork img + span { position: absolute; bottom: 8px; right: 8px; background: #fffffff2; box-shadow: 0 1px 5px #19353826 }
fieldset { margin: 14px 0 0; padding: 0; border: 0; min-width: 0; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px }
fieldset label { display: grid; gap: 5px; min-width: 0 }
.link { grid-column: 1 / -1 }
.empty-banners { display: grid; justify-items: center; padding: 52px 16px; gap: 8px; overflow: auto; text-align: center }
.empty-banners > svg { width: 36px; height: 36px; color: var(--accent) }
.empty-banners button { margin-top: 12px }
.foot small { margin-right: auto }
@media (max-width: 790px) {
  .workspace { grid-template-columns: minmax(0, 1fr); grid-template-rows: auto minmax(0, 1fr) }
  aside { flex-direction: row; padding: 12px 16px; border-right: 0; border-bottom: 1px solid var(--line); gap: 8px }
  .choices { flex-direction: row }
  .choices button { width: 162px; grid-template-columns: 48px minmax(0, 1fr); padding: 6px; gap: 6px }
  .choices img, .choices svg { width: 48px; height: 36px }
  .banner-item { padding: 14px 16px 18px }
  .foot { padding: 12px 16px; gap: 10px 20px; flex-wrap: wrap }
}
@media (max-width: 560px) {
  fieldset { grid-template-columns: minmax(0, 1fr) }
  .foot small { width: 100% }
  aside > button { flex-direction: column; padding: 4px 8px; gap: 1px; font-size: 12px }
}
</style>
