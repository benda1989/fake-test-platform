<script setup>
import LiveSitePreview from './LiveSitePreview.vue'
import { computed, ref, watch, onMounted } from 'vue'
import BannerManager from './BannerManager.vue'
import { Upload } from 'lucide-vue-next'
import { can, request, toast, stamp, refreshId, confirmAction } from './store'
import SiteWidgetEditor from './SiteWidgetEditor.vue'
import { describe, whiteContrast } from './siteWidgets'
const fields = {
  primary_color: '主色',
  columns: '列数',
  hero_text: '首页标题',
  subtitle: '副标题',
  button: '主按钮',
  destination: '按钮目标',
  modules: '模块与排布',
  banners: '横幅',
}
const state = ref(),
  config = ref(),
  history = ref(),
  images = ref({}),
  message = ref(''),
  busy = ref(false),
  preview = ref(false),
  mobile = ref(false),
  guest = ref(true)
const live = ref(false)
const bannerDraft = ref(null)
function manageBanners() {
  bannerDraft.value = copy(config.value.banners)
}
function applyBanners() {
  config.value.banners = bannerDraft.value
  bannerDraft.value = null
}
function togglePreview(realtime) {
  live.value = realtime && !live.value
  preview.value = !realtime && !preview.value
}
const focusId = ref('')
const edit = can('site:edit')
const canPreview = can('site:preview')
const copy = (obj) => JSON.parse(JSON.stringify(obj))
const dirty = computed(
  () => state.value && JSON.stringify(config.value) !== JSON.stringify(state.value.draft || state.value.current),
)
const source = computed(() => history.value?.id ?? -1)
const target = computed(() => history.value?.config || config.value)
const changes = computed(() =>
  Object.keys(fields).filter((k) => JSON.stringify(state.value.current[k]) !== JSON.stringify(target.value[k])),
)
const caption = computed(() => (history.value ? '版本 ' + source.value : state.value.draft ? '当前草稿' : '当前发布版'))
function showValue(key, value) {
  if (key === 'modules') return value.map((m) => describe(m)).join(' / ')
  if (key === 'banners')
    return (
      value
        .map((b) =>
          [b.alt, b.group, b.image.slice(0, 8), b.href, b.enabled ? '启用' : '停用', b.start, b.end]
            .filter(Boolean)
            .join(' · '),
        )
        .join(' / ') || '无'
    )
  return value || '未填写'
}
async function thumbnails(list) {
  if (!edit && !canPreview) return
  for (const b of list)
    if (b.image && !images.value[b.image])
      images.value[b.image] = (await request('community/site/image/' + b.image)).url
}
let readId = 0
async function read(background = false) {
  const id = ++readId
  try {
    message.value = ''
    const next = await request('community/site')
    if (id !== readId || (background && (bannerDraft.value || dirty.value || busy.value || history.value || preview.value))) return
    config.value = copy(next.draft || next.current)
    state.value = next
    preview.value = false
    history.value = null
    await thumbnails(config.value.banners)
  } catch (e) {
    if (id === readId) message.value = e.message
  }
}
async function reload() {
  if (
    !dirty.value ||
    (await confirmAction({
      title: '重新加载站点',
      action: '重新加载',
      danger: true,
      message: '放弃本地修改并重新加载？',
    }))
  )
    read()
}
onMounted(read)
watch(refreshId, () => {
  if (state.value && !bannerDraft.value && !busy.value && !dirty.value && !history.value && !preview.value) read(true)
})
watch(config, () => (preview.value = false), { deep: true })
async function apply(op) {
  if (busy.value) return
  if (op !== 'edit') {
    const publish = op === 'publish'
    const confirmed = await confirmAction({
      title: publish ? '发布站点草稿' : '回滚站点版本',
      action: publish ? '发布' : '回滚',
      danger: !publish,
      message: `前台将切换至${publish ? '当前草稿' : '版本 ' + source.value}，用户的个人设置会保留。`,
    })
    if (!confirmed) return
  }
  busy.value = true
  try {
    await request('community/site/' + op, {
      version: state.value.version,
      config: op === 'edit' ? config.value : undefined,
      source: source.value,
    })
    await read()
    toast({ edit: '已保存草稿', publish: '站点已发布', restore: '已生成新的回滚版本' }[op])
  } catch (e) {
    message.value = e.message
    toast(e.message)
  } finally {
    busy.value = false
  }
}
async function select(id) {
  try {
    const result = await request('community/site/history?source=' + id)
    preview.value = false
    live.value = false
    history.value = { id, config: result }
    await thumbnails(result.banners)
    document.querySelector('.version-review')?.scrollIntoView({ block: 'start' })
  } catch (e) {
    toast(e.message)
  }
}
function closeHistory() {
  history.value = null
  preview.value = false
}
async function defaults() {
  const confirmed = await confirmAction({
    title: '恢复初始设置',
    action: '恢复',
    danger: true,
    message: '编辑中的站点将恢复为初始设置。保存并发布后才会生效。',
  })
  if (confirmed) config.value = copy(state.value.defaults)
}
const contrast = computed(() => whiteContrast(config.value.primary_color))
</script>
<template>
  <div class="admin-edit">
    <div class="bar panel" v-if="message">{{ message }}<button @click="reload">重新加载</button></div>
    <template v-if="state">
      <div class="bar panel">
        <h2>线上版本 {{ state.history[0]?.id || 0 }}</h2>
        <small v-if="state.history.length"
          >{{ stamp(state.history[0].created) }} · {{ state.history[0].operator_name }}</small
        >
        <div class="preview-controls actions">
          <button
            v-if="edit && canPreview && !history"
            class="outline"
            :aria-pressed="live"
            @click="togglePreview(true)"
          >
            {{ live ? '收起实时预览' : '实时预览' }}
          </button>
        </div>
        <span class="tag">{{ dirty ? '本地修改未保存' : caption }}</span>
      </div>
      <BannerManager
        v-if="bannerDraft"
        :banners="bannerDraft"
        :images="images"
        :edit="edit"
        :thumbnails="thumbnails"
        @cancel="bannerDraft = null"
        @apply="applyBanners"
      />
      <form @submit.prevent="apply('edit')" v-if="!history">
        <fieldset :disabled="!edit || busy">
          <SiteWidgetEditor
            :config="config"
            :edit="edit && !busy"
            :banner-thumbnail="images[config.banners[0]?.image]"
            @focus-widget="focusId = $event"
            @manage-banners="manageBanners"
          />
          <section class="panel fields">
            <div class="row">
              <h3>首页外观</h3>
              <button v-if="edit" type="button" @click="defaults">恢复初始设置</button>
            </div>
            <label>首页标题<input v-model="config.hero_text" maxlength="64" required /></label>
            <label>副标题<input v-model="config.subtitle" maxlength="140" required /></label>
            <div class="admin-grid">
              <label>主色<input type="color" v-model="config.primary_color" /></label>
              <label>主按钮文案<input v-model="config.button" required maxlength="22" /></label>
              <label>站内目标<input v-model="config.destination" required list="targets" /></label>
              <datalist id="targets">
                <option
                  v-for="path in ['#compose', '#posts', '#activities', '#circles', '#issues', '#profile', '#signups']"
                >
                  {{ path }}
                </option>
              </datalist>
            </div>
            <div class="actions">
              <span class="color-preview" :style="{ background: config.primary_color }">{{ config.button }}</span
              ><small
                >{{ config.primary_color }} · 白字对比度 {{ contrast.toFixed(2) }} 比 1
                {{ contrast < 4.5 ? '，建议使用更深的主色' : '' }}</small
              >
            </div>
          </section>
        </fieldset>
        <LiveSitePreview v-if="live" :config="bannerDraft ? { ...config, banners: bannerDraft } : config" :focus-id="focusId" @close="live = false" />
        <div v-if="edit" class="panel bar">
          <button class="primary" :disabled="busy"><Upload />保存草稿</button>
          <button type="button" class="outline" @click="config = copy(state.current)">从发布版重新编辑</button>
        </div>
      </form>
      <section class="panel fields version-review">
        <div class="row">
          <h3>{{ caption }} · 与线上版本对比</h3>
          <button v-if="history" @click="closeHistory">返回配置</button>
        </div>
        <small v-if="!changes.length">与线上内容一致</small>
        <div v-for="k in changes">
          <details v-if="k === 'banners'">
            <summary>横幅变更 · 线上 {{ state.current.banners.length }} 张 → {{ target.banners.length }} 张</summary>
            <p>{{ showValue(k, state.current[k]) }} → {{ showValue(k, target[k]) }}</p>
          </details>
          <template v-else>
            <b>{{ fields[k] }}</b>
            <p>{{ showValue(k, state.current[k]) }} → {{ showValue(k, target[k]) }}</p>
          </template>
        </div>
        <div class="actions">
          <button
            class="outline"
            v-if="canPreview && (history || state.draft)"
            :disabled="dirty && !history"
            @click="togglePreview(false)"
          >
            {{ preview ? '关闭预览' : '预览首页' }}
          </button>
          <button
            class="primary"
            v-if="can('site:publish') && state.draft && !history"
            :disabled="busy || dirty"
            @click="apply('publish')"
          >
            发布草稿
          </button>
          <button
            class="primary"
            v-if="can('site:restore') && history"
            :disabled="busy || dirty"
            @click="apply('restore')"
          >
            回滚到此版
          </button>
          <small v-if="dirty">请先保存草稿</small>
        </div>
        <template v-if="preview">
          <div class="actions">
            <button v-for="x in [true, false]" :aria-pressed="guest === x" @click="guest = x">
              {{ x ? '访客' : '本人' }}
            </button>
            <button v-for="x in [false, true]" :aria-pressed="mobile === x" @click="mobile = x">
              {{ x ? '手机' : '桌面' }}
            </button>
          </div>
          <div class="preview">
            <iframe
              title="首页预览"
              tabindex="-1"
              :width="mobile ? 390 : 1280"
              height="780"
              :src="'/?preview=' + source + '&audience=' + (guest ? 'guest' : 'self') + '&v=' + state.version"
            />
          </div>
        </template>
      </section>
      <section class="panel fields">
        <h3>发布记录</h3>
        <div class="row" v-for="r in [...state.history, { id: 0, operator_name: '初始版本' }]">
          <span
            >版本 {{ r.id }} · {{ r.operator_name }} {{ stamp(r.created) }}
            {{ r.restored_from != null ? ' · 恢复自版本 ' + r.restored_from : '' }}</span
          >
          <button v-if="canPreview || can('site:restore')" @click="select(r.id)">对比版本</button>
        </div>
      </section>
    </template>
  </div>
</template>
<style scoped>
.admin-edit .fields input[type='color'] {
  padding: 4px;
  height: 43px;
  cursor: pointer;
}

fieldset {
  border: 0;
  min-width: 0;
  margin: 0;
  padding: 0;
}
.admin-edit label,
.admin-edit .admin-grid > * {
  min-width: 0;
}
.admin-edit .fields {
  grid-template-columns: minmax(0, 1fr);
}
.row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: space-between;
}
.color-preview {
  padding: 8px 18px;
  color: white;
  border-radius: 8px;
}
.preview {
  width: 100%;
  overflow: auto;
  background: var(--soft);
  border: 1px solid var(--line);
}
iframe {
  border: 0;
  display: block;
  margin: auto;
  max-width: none;
}
button[aria-pressed='true'] {
  color: var(--accent);
  font-weight: 750;
  text-decoration: underline;
}
</style>
