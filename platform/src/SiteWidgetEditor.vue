<script setup>
import { computed, ref, watch, nextTick, onUnmounted } from 'vue'
import {
  ArrowUp,
  ArrowDown,
  GripVertical,
  Trash2,
  Plus,
  Image,
  Layers3,
  MessagesSquare,
  Users,
  FlaskConical,
  LayoutDashboard,
  PanelBottom,
  X,
  Check,
} from 'lucide-vue-next'
import {
  names,
  sizes,
  sorts,
  choices,
  conditions,
  describe,
  newWidget,
  whiteContrast,
  displayLabels,
} from './siteWidgets'
import FooterLinksEditor from './FooterLinksEditor.vue'
import { fetchList, toast, confirmAction, searchPlaceholder } from './store'

const props = defineProps({ config: Object, edit: Boolean, bannerThumbnail: String })
const icons = {
  banner: Image,
  categories: Layers3,
  posts: MessagesSquare,
  circles: Users,
  activities: FlaskConical,
  cards: LayoutDashboard,
  foot: PanelBottom,
}
const palette = ['#087c72', '#205ec1', '#6745b8', '#af3c71', '#b45614', '#36485c']
const list = computed(() => props.config.modules)
const capacity = computed(() => (list.value.some((m) => m.key === 'foot') ? 21 : 20))
const atLimit = (key) => list.value.length >= (key === 'foot' ? 21 : capacity.value)
const selected = ref('')
const active = computed(() => list.value.find((m) => m.id === selected.value))
const inspector = ref()
const emit = defineEmits(['focus-widget', 'manage-banners'])
watch(selected, (id) => emit('focus-widget', id))
const dragging = ref(null)
const board = ref()
let origin,
  target,
  snapshot,
  scrollFrame,
  pointer,
  suppressClick = false
function startDrag(e, item) {
  if (!props.edit || e.button !== 0 || !e.isPrimary || e.target.closest('.controls button, label')) return
  if (e.pointerType !== 'mouse' && !e.target.closest('.handle,.library')) return
  suppressClick = false
  origin = { x: e.clientX, y: e.clientY, item, id: e.pointerId, element: e.currentTarget }
  window.addEventListener('pointermove', moveDrag)
  window.addEventListener('pointerup', release)
  window.addEventListener('pointercancel', cancel)
  window.addEventListener('keydown', escape)
  window.addEventListener('blur', cancel)
}
function over() {
  const tile = document.elementFromPoint(pointer.x, pointer.y)?.closest('[data-tile]')
  const id = tile?.dataset.tile
  if (!id || target === id) return
  target = id
  const source = dragging.value
  if (source.id === id) return
  const index = list.value.findIndex((m) => m.id === source.id)
  const to = list.value.findIndex((m) => m.id === id)
  if (to < 0) return
  if (index < 0) list.value.splice(to, 0, source)
  else move(index, to)
  emit('focus-widget', source.id)
}
function scroll() {
  const dy = pointer.y < 55 ? -10 : pointer.y > innerHeight - 55 ? 10 : 0
  if (dy) {
    window.scrollBy(0, dy)
    over()
  }
  scrollFrame = requestAnimationFrame(scroll)
}
function moveDrag(e) {
  if (e.pointerId !== origin.id) return
  pointer = { x: e.clientX, y: e.clientY }
  if (!dragging.value) {
    if (Math.hypot(pointer.x - origin.x, pointer.y - origin.y) < 6) return
    if (origin.element.hasPointerCapture(e.pointerId) === false && e.buttons)
      origin.element.setPointerCapture(e.pointerId)
    snapshot = list.value.slice()
    dragging.value = origin.item
    target = null
    suppressClick = true
    scrollFrame = requestAnimationFrame(scroll)
  }
  over()
}
function escape(e) {
  if (e.key === 'Escape') cancel()
}
function release(e) {
  if (e.pointerId !== origin.id) return
  const inside = board.value?.contains(document.elementFromPoint(e.clientX, e.clientY))
  if (inside && dragging.value) {
    const item = dragging.value
    if (!list.value.some((m) => m.id === item.id)) list.value.push(item)
    selected.value = item.id
    snapshot = null
  }
  cancel()
}
function cancel() {
  cancelAnimationFrame(scrollFrame)
  window.removeEventListener('pointermove', moveDrag)
  window.removeEventListener('pointerup', release)
  window.removeEventListener('pointercancel', cancel)
  window.removeEventListener('keydown', escape)
  window.removeEventListener('blur', cancel)
  if (snapshot) {
    list.value.splice(0, list.value.length, ...snapshot)
    emit('focus-widget', selected.value)
  }
  dragging.value = null
  origin = snapshot = null
}
onUnmounted(cancel)
function preventDragClick(e) {
  if (!suppressClick || !e.detail) return
  suppressClick = false
  e.stopPropagation()
  e.preventDefault()
}
function setDisplay(key, value) {
  const opts = active.value.display
  if (value) opts[key] = value
  else delete opts[key]
}
const groups = computed(() => [
  ...new Set([...props.config.banners.map((b) => b.group), ...list.value.map((m) => m.filters?.group)].filter(Boolean)),
])
const directories = ref({ categories: [], circles: [] })
const width = (m) => (m.full ? 'full' : m.wide ? 'wide' : 'one')
function resize(value) {
  active.value.full = value === 'full'
  active.value.wide = value === 'wide'
}
async function open(m) {
  selected.value = m.id
  await nextTick()
  inspector.value?.scrollIntoView({ block: 'nearest' })
}
function add(key) {
  const item = newWidget(key)
  list.value.push(item)
  open(item)
}
async function remove(m) {
  const confirmed = await confirmAction({
    title: '移除组件',
    action: '移除',
    danger: true,
    message: `确定从首页移除「${m.title || names[m.key]}」组件吗？`,
  })
  const index = list.value.indexOf(m)
  if (!confirmed || index < 0) return
  list.value.splice(index, 1)
  selected.value = ''
}
function move(from, to) {
  if (!props.edit || from == null || from === to || to < 0 || to >= list.value.length) return
  list.value.splice(to, 0, list.value.splice(from, 1)[0])
}
function setFilter(key, value) {
  const filters = active.value.filters
  if (value) filters[key] = value
  else delete filters[key]
  if (key === 'scope' && value === 'public') delete filters.circle
}
const cursors = ref({})
const loading = ref({})
async function loadDirectory(kind) {
  if (loading.value[kind]) return
  loading.value[kind] = true
  try {
    const page = await fetchList(kind, { size: 50, cursor: cursors.value[kind] }, false)
    directories.value[kind].push(...page.items)
    cursors.value[kind] = page.cursor
  } catch (e) {
    toast(e.message)
  } finally {
    loading.value[kind] = false
  }
}
watch(
  () => active.value?.key,
  (key) => {
    if (key === 'posts')
      for (const kind of Object.keys(directories.value)) {
        if (!directories.value[kind].length) loadDirectory(kind)
      }
  },
)
</script>

<template>
  <section class="panel fields widget-editor" @click.capture="preventDragClick">
    <div class="row">
      <h3>
        首页组件 <small>{{ list.length }} / {{ capacity }}</small>
      </h3>
      <select aria-label="布局列数" v-model.number="config.columns" style="width: auto">
        <option v-for="(value, i) in ['单列', '双列', '三列']" :value="i + 1">{{ value }}</option>
      </select>
    </div>
    <div v-if="edit" class="library">
      <button
        v-for="(name, key) in names"
        :key="key"
        type="button"
        :disabled="atLimit(key) || (key === 'cards' && list.some((m) => m.key === 'cards'))"
        :aria-label="'添加' + name"
        @pointerdown="!$event.currentTarget.disabled && startDrag($event, newWidget(key))"
        @click="add(key)"
      >
        <component :is="icons[key]" />{{ name }}<Plus />
      </button>
    </div>
    <small v-if="edit">点击或拖入组件，选择卡片编辑。拖动手柄或用箭头排序，手机首页始终单列。</small>
    <div ref="board" class="board" :class="{ dragging }" :style="{ '--columns': config.columns }">
      <TransitionGroup name="sort">
        <article
          v-for="(m, i) in list"
          :key="m.id"
          :data-kind="m.key"
          :data-tile="m.id"
          class="tile"
          :class="{
            full: m.full,
            wide: !m.full && m.wide && config.columns > 1,
            hidden: !m.visible,
            selected: active === m,
            moving: dragging?.id === m.id,
          }"
          :style="{ '--tone': m.color || config.primary_color }"
          @pointerdown="startDrag($event, m)"
        >
          <button
            type="button"
            class="face"
            :aria-label="'编辑' + (m.title || names[m.key])"
            :aria-pressed="active === m"
            @click="open(m)"
          >
            <span class="symbol" :class="{ light: whiteContrast(m.color || config.primary_color) < 3 }"
              ><component :is="icons[m.key]"
            /></span>
            <span
              ><b>{{ m.title || names[m.key] }}</b>
              <small>{{ describe(m, true) }}</small>
            </span>
          </button>
          <div class="controls">
            <label class="check"
              ><input type="checkbox" :aria-label="names[m.key]" v-model="m.visible" />{{
                m.visible ? '显示' : '隐藏'
              }}</label
            >
            <button
              type="button"
              :aria-label="'上移' + (m.title || names[m.key])"
              :disabled="!i"
              @click="move(i, i - 1)"
            >
              <ArrowUp />
            </button>
            <button
              type="button"
              :aria-label="'下移' + (m.title || names[m.key])"
              :disabled="i === list.length - 1"
              @click="move(i, i + 1)"
            >
              <ArrowDown />
            </button>
            <span v-if="edit" class="handle" title="拖动排序"><GripVertical /></span>
          </div>
        </article>
      </TransitionGroup>
    </div>
    <datalist id="banner-groups"><option v-for="group in groups" :value="group" /></datalist>
    <div v-if="active" class="inspector" ref="inspector" :key="active.id">
      <div class="row">
        <div class="tools">
          <h3>{{ names[active.key] }}设置</h3>
          <button
            v-if="active.key === 'banner'"
            type="button"
            class="outline manage-banners"
            aria-label="管理 Banner"
            @click="emit('manage-banners')"
          >
            <img v-if="bannerThumbnail" :src="bannerThumbnail" alt="" />
            <Image v-else />管理 Banner <small>{{ config.banners.length }} / 10</small>
          </button>
        </div>
        <div class="tools">
          <button type="button" class="danger" @click="remove(active)"><Trash2 />移除组件</button>
          <button type="button" aria-label="收起设置" @click="selected = ''"><X /></button>
        </div>
      </div>
      <div class="admin-grid">
        <label v-if="active.key !== 'cards'"
          >组件标题<input
            v-model.trim="active.title"
            maxlength="40"
            :placeholder="active.key === 'banner' ? '默认使用首页标题' : names[active.key]"
        /></label>
        <label
          >组件宽度<select :value="width(active)" @change="resize($event.target.value)">
            <option value="one">一列</option>
            <option value="wide">两列</option>
            <option value="full">整行</option>
          </select></label
        >
        <label v-if="active.key !== 'cards'"
          >组件大小<select v-model="active.size">
            <option v-for="(label, key) in sizes" :value="key">{{ label }}</option>
          </select></label
        >
      </div>
      <div class="colors">
        <b>组件颜色</b>
        <button
          type="button"
          class="swatch"
          v-for="color in palette"
          :aria-label="'使用颜色 ' + color"
          :style="{ background: color }"
          @click="active.color = color"
        >
          <Check v-if="active.color === color" />
        </button>
        <input
          type="color"
          aria-label="自定义组件颜色"
          :value="active.color || config.primary_color"
          @input="active.color = $event.target.value"
        />
        <button type="button" @click="active.color = ''">{{ active.color ? '恢复跟随主题' : '已跟随主题' }}</button>
      </div>
      <template v-if="active.key !== 'cards'">
        <div class="admin-grid">
          <label
            >展示对象<select
              :value="active.display.audience || ''"
              @change="setDisplay('audience', $event.target.value)"
            >
              <option value="">所有人</option>
              <option value="guest">仅访客</option>
              <option value="member">仅登录成员</option>
            </select></label
          >
          <label
            >组件副标题<input
              maxlength="140"
              :value="active.display.subtitle"
              @input="setDisplay('subtitle', $event.target.value)"
              placeholder="可选说明"
          /></label>
          <template v-if="active.key === 'foot'">
            <label
              >对齐方式
              <select :value="active.display.align || 'center'" @change="setDisplay('align', $event.target.value)">
                <option value="left">左对齐</option>
                <option value="center">居中</option>
                <option value="right">右对齐</option>
              </select>
            </label>
          </template>
          <template v-else-if="active.key === 'banner'">
            <label
              >图片适配<select :value="active.display.fit || ''" @change="setDisplay('fit', $event.target.value)">
                <option value="">铺满裁切</option>
                <option value="contain">完整显示</option>
              </select></label
            >
            <label
              >自动轮播<select
                :value="active.display.interval || ''"
                @change="setDisplay('interval', $event.target.value)"
              >
                <option value="">手动切换</option>
                <option v-for="s in [3, 5, 8]" :value="s">{{ s }} 秒</option>
              </select></label
            >
            <label
              >无图主按钮<input
                maxlength="22"
                :placeholder="config.button"
                :value="active.display.button"
                @input="setDisplay('button', $event.target.value)"
            /></label>
            <label
              >无图按钮目标<input
                list="targets"
                :placeholder="config.destination"
                :value="active.display.destination"
                @input="setDisplay('destination', $event.target.value.trim())"
            /></label>
          </template>
          <template v-else>
            <label
              >内容排布<select :value="active.display.layout || ''" @change="setDisplay('layout', $event.target.value)">
                <option value="">默认布局</option>
                <option value="list">单列列表</option>
                <option value="grid">自适应网格</option>
              </select></label
            >
            <label v-if="!active.display.hideMore"
              >更多按钮文字<input
                maxlength="16"
                :value="active.display.more"
                @input="setDisplay('more', $event.target.value)"
            /></label>
            <label v-if="!active.display.hideEmpty"
              >无内容提示<input
                maxlength="60"
                :value="active.display.empty"
                @input="setDisplay('empty', $event.target.value)"
            /></label>
          </template>
        </div>
        <div v-if="active.key !== 'foot'" class="tools">
          <label
            class="check"
            v-for="key in active.key === 'banner'
              ? ['hideSecondary']
              : ['hideMore', 'hideEmpty', 'hideSummary', 'hideMeta']"
          >
            <input
              type="checkbox"
              :checked="!!active.display[key]"
              @change="setDisplay(key, $event.target.checked ? 'true' : '')"
            />{{ displayLabels[key] }}
          </label>
        </div>
      </template>
      <small v-if="active.key === 'cards'">仅登录后显示。个人卡片的内容和顺序由成员自行设置。</small>
      <template v-else-if="active.key === 'foot'">
        <FooterLinksEditor :block="active" />
        <label
          >版权说明
          <textarea
            rows="2"
            maxlength="300"
            placeholder="可填写版权年份、单位全称和权利声明"
            :value="active.display.copyright"
            @input="setDisplay('copyright', $event.target.value)"
          />
        </label>
        <div class="row">
          <b>备案信息</b>
          <small>备案号和 HTTPS 查询链接需成对填写。</small>
        </div>
        <div class="admin-grid" v-for="key in ['icp', 'police']" :key="key">
          <label
            >{{ displayLabels[key] }}
            <input
              :value="active.display[key]"
              maxlength="80"
              :required="!!active.display[key + 'Url']"
              @input="setDisplay(key, $event.target.value)"
            />
          </label>
          <label
            >{{ displayLabels[key + 'Url'] }}
            <input
              type="url"
              :value="active.display[key + 'Url']"
              maxlength="500"
              placeholder="https://"
              :required="!!active.display[key]"
              @input="setDisplay(key + 'Url', $event.target.value.trim())"
            />
          </label>
        </div>
      </template>
      <div v-else class="admin-grid">
        <label
          >展示数量<select v-model.number="active.count">
            <option v-for="n in active.key === 'banner' ? 10 : 30" :value="n">
              {{ n }} {{ active.key === 'banner' ? '张' : '条' }}
            </option>
          </select></label
        >
        <label
          >排序方式<select :value="active.filters.sort || ''" @change="setFilter('sort', $event.target.value)">
            <option v-for="(text, key) in sorts[active.key]" :value="key">{{ text }}</option>
          </select></label
        >
        <template v-if="active.key === 'banner'">
          <label
            >横幅分组<input
              list="banner-groups"
              maxlength="30"
              :value="active.filters.group"
              placeholder="留空显示全部组"
              @input="setFilter('group', $event.target.value.trim())"
          /></label>
        </template>
        <template v-else>
          <label
            >关键词<input
              :value="active.filters.keyword"
              maxlength="60"
              :placeholder="searchPlaceholder"
              @input="setFilter('keyword', $event.target.value.trim())"
          /></label>
          <label
            v-for="key in [
              'createdWithinDays',
              ...(active.key === 'posts' ? ['scope'] : active.key === 'activities' ? ['status'] : []),
            ]"
          >
            {{ conditions[key]
            }}<select :value="active.filters[key] || ''" @change="setFilter(key, $event.target.value)">
              <option value="">{{ choices[key][''] }}</option>
              <option v-for="value in Object.keys(choices[key]).filter(Boolean)" :value="value">
                {{ choices[key][value] }}
              </option>
            </select>
          </label>
          <template v-if="active.key === 'posts'">
            <template v-for="(kind, key) in { category: 'categories', circle: 'circles' }">
              <div v-if="key !== 'circle' || active.filters.scope !== 'public'">
                <label
                  >{{ conditions[key] }}
                  <select :value="active.filters[key] || ''" @change="setFilter(key, $event.target.value)">
                    <option value="">不限</option>
                    <option
                      v-if="active.filters[key] && !directories[kind].some((x) => String(x.id) === active.filters[key])"
                      :value="active.filters[key]"
                    >
                      #{{ active.filters[key] }}
                    </option>
                    <option v-for="item in directories[kind]" :value="item.id">{{ item.name }}</option>
                  </select>
                </label>
                <button v-if="cursors[kind]" type="button" :disabled="loading[kind]" @click="loadDirectory(kind)">
                  加载更多{{ key === 'circle' ? '圈子' : '板块' }}
                </button>
              </div>
            </template>
            <label class="check"
              ><input
                type="checkbox"
                :checked="active.filters.unanswered === 'true'"
                @change="setFilter('unanswered', $event.target.checked ? 'true' : '')"
              />仅无回复</label
            >
          </template>
          <template v-if="active.key === 'circles'">
            <label v-for="key in ['tag', 'scene']"
              >{{ conditions[key]
              }}<input
                maxlength="40"
                :value="active.filters[key]"
                placeholder="留空不限"
                @input="setFilter(key, $event.target.value.trim())"
            /></label>
          </template>
        </template>
      </div>
      <small v-if="active.key === 'banner'">填写分组后只展示同组图片。没有生效图片时显示标题与按钮。</small>
      <small v-if="active.key === 'posts' && (active.filters.scope === 'joined' || active.filters.circle)"
        >访客看不到圈内讨论，成员仅能查看有权访问的内容。</small
      >
    </div>
  </section>
</template>
<style scoped>
.library button {
  touch-action: none;
}
.board,
.library {
  user-select: none;
}
.dragging,
.dragging .tile .face {
  cursor: grabbing;
}
.handle {
  display: inline-flex;
  padding: 7px;
  cursor: grab;
  touch-action: none;
  user-select: none;
}
.moving {
  opacity: 0.6;
  outline: 2px dashed var(--accent);
}
.sort-move {
  transition: transform 0.18s ease;
}
@media (prefers-reduced-motion: reduce) {
  .sort-move {
    transition: none;
  }
}
.widget-editor {
  container-type: inline-size;
}
@container (max-width:650px) {
  .board .tile {
    grid-column: 1/-1;
  }
  .board {
    padding: 8px;
  }
}

.row,
.library,
.controls,
.colors,
.tools {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.row {
  justify-content: space-between;
}
h3 small {
  display: inline;
  font-weight: 400;
  margin-left: 6px;
}
.library button {
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 8px 11px;
  font-weight: 550;
}
.library button:hover,
.controls button:hover {
  background: var(--soft);
}
.library button svg:last-child {
  width: 14px;
}
.widget-editor button:disabled {
  cursor: default;
  opacity: 0.38;
}
.board {
  display: grid;
  grid-template-columns: repeat(var(--columns), minmax(0, 1fr));
  gap: 12px;
  padding: 14px;
  background: #f4f7f8;
  border-radius: 16px;
}
.full {
  grid-column: 1/-1;
}
.wide {
  grid-column: span 2;
}
.tile {
  display: grid;
  grid-template-rows: 1fr auto;
  background: white;
  border: 1px solid #dbe5e6;
  border-radius: 14px;
  min-width: 0;
  overflow: hidden;
}
.tile,
.tile .face {
  cursor: grab;
}
.tile.selected,
.tile:hover {
  border-color: var(--tone);
  box-shadow: 0 0 0 1px var(--tone);
}
.hidden {
  border-style: dashed;
  background: transparent;
}
.hidden .face {
  opacity: 0.58;
}
.face {
  justify-content: flex-start;
  gap: 12px;
  text-align: left;
  padding: 14px;
  color: #20383b;
  min-width: 0;
  background: linear-gradient(110deg, color-mix(in srgb, var(--tone) 8%, transparent), transparent);
}
.face b {
  font-size: 16px;
}
.face small {
  font-size: 12px;
  color: #5a6c71;
  line-height: 1.5;
}
.symbol {
  display: grid;
  place-items: center;
  background: var(--tone);
  color: white;
  width: 40px;
  height: 40px;
  flex: none;
  border-radius: 12px;
}
.symbol.light {
  color: #152c30;
  box-shadow: inset 0 0 0 1px #14282e24;
}
.symbol svg {
  width: 22px;
  height: 22px;
}
.controls {
  gap: 4px;
  padding: 4px 10px;
  border-top: 1px solid var(--line);
  color: var(--muted);
  font-size: 13px;
}
.controls button {
  padding: 7px;
  color: inherit;
  border-radius: 8px;
}
.widget-editor .controls label.check {
  margin-right: auto;
  cursor: pointer;
}
.inspector {
  border: 1px solid #c9dcdb;
  padding: 18px;
  display: grid;
  gap: 16px;
  grid-template-columns: minmax(0, 1fr);
  border-radius: 14px;
  scroll-margin: 24px;
}
.manage-banners {
  padding: 5px 10px;
}
.manage-banners img {
  width: 40px;
  height: 20px;
  object-fit: cover;
  border-radius: 4px;
}
.manage-banners small {
  font-variant-numeric: tabular-nums;
}
.inspector label {
  min-width: 0;
}
.inspector .colors input[type='color'] {
  width: 48px;
  height: 34px;
  padding: 3px;
  cursor: pointer;
}
.colors .swatch {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  color: white;
}
@media (max-width: 960px) {
  .board {
    grid-template-columns: minmax(0, 1fr);
    padding: 9px;
  }
  .wide {
    grid-column: auto;
  }
  .inspector {
    padding: 12px;
  }
}
</style>
