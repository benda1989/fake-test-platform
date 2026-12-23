<script setup>
import StatusTabs from './StatusTabs.vue'
import RelativeTime from './RelativeTime.vue'
import { computed, watch, ref, nextTick } from 'vue'
import { facets, show, openDiscussion, request, refreshId, navigateList, data } from './store'
import { MessageCircle, Heart, ChevronRight } from 'lucide-vue-next'
const tabs = { received: '收到的回复', sent: '我发出的回复', likes: '收到的赞', given: '我点的赞' }
const types = { posts: '主帖', replies: '评论', circles: '圈子', activities: '活动' }
const tab = computed(() => facets.value.tab || 'received')
const page = computed(() => facets.value.page || 1)
const result = ref(),
  error = ref('')
let seq = 0
async function read() {
  const id = ++seq
  error.value = ''
  try {
    const response = await request('community/mine/interactions?tab=' + tab.value + '&page=' + page.value)
    if (id !== seq) return
    result.value = response
    const saved = history.state?.discussionList
    if (saved?.who === data.value.username) {
      await nextTick()
      window.scrollTo(0, saved.y)
    }
  } catch (e) {
    if (id === seq) {
      error.value = e.message
      result.value = null
    }
  }
}
watch(
  [tab, page],
  () => {
    result.value = null
    read()
  },
  { immediate: true },
)
watch(refreshId, read)
function visit(item) {
  if (item.post_id) openDiscussion(item.post_id, null, item.kind === 'replies' ? item.id : null)
  else if (item.kind === 'activities') show('activityInfo', { id: item.id })
  else navigateList('circles', { id: item.id })
}
</script>
<template>
  <section class="panel">
    <StatusTabs
      :tabs="Object.keys(tabs)"
      :labels="tabs"
      :selected="tab"
      hide-counts
      group-label="互动类型"
      @select="facets = { tab: $event }"
    />
    <div class="empty" v-if="error">{{ error }} <button @click="read">重试</button></div>
    <div class="empty" v-else-if="!result">正在加载互动…</div>
    <template v-else>
      <button class="topic event" v-for="item in result.items" @click="visit(item)">
        <Heart v-if="tab === 'likes' || tab === 'given'" /><MessageCircle v-else />
        <span>
          <small
            >{{ tab === 'given' || tab === 'sent' ? '我' : item.person }} ·
            {{ tab === 'likes' || tab === 'given' ? '点赞了' : '回复了' }}{{ types[item.kind] }} ·
            <RelativeTime :value="item.happened"
          /></small>
          <h3>{{ item.title }}</h3>
          <p>{{ item.excerpt }}</p> </span
        ><ChevronRight />
      </button>
      <div class="empty" v-if="!result.total">暂无{{ tabs[tab] }}</div>
      <div class="bar actions" v-else>
        <small>共 {{ result.total }} 条</small
        ><button :disabled="result.page === 1" @click="facets.page = result.page - 1">上一页</button
        ><span>{{ result.page }} / {{ Math.ceil(result.total / 20) }}</span
        ><button :disabled="result.page * 20 >= result.total" @click="facets.page = result.page + 1">下一页</button>
      </div>
    </template>
  </section>
</template>
<style scoped>
.bar.actions {
  justify-content: center;
  border: none;
  border-top: 1px solid var(--line);
  gap: 14px;
}
.event {
  width: 100%;
  white-space: normal;
  align-items: flex-start;
}
.event span {
  min-width: 0;
  flex: 1;
  overflow-wrap: anywhere;
}
.event h3 {
  margin: 6px 0;
}
.event svg {
  color: var(--accent);
  flex-shrink: 0;
}
.event:hover {
  background: var(--soft);
}
</style>
