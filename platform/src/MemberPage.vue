<script setup>
import UserAvatar from './UserAvatar.vue'
import EntryLogo from './EntryLogo.vue'
import { computed, ref, watch } from 'vue'
import { ArrowLeft, UserPlus } from 'lucide-vue-next'
import { memberRoute } from './feedback'
import { fetchList, refreshId, data, can, go, request, save, busy, stamp, toast, confirmAction, searchPlaceholder } from './store'
const circle = computed(
  () => can('circle:manage') && data.value.circles.find((c) => String(c.id) === memberRoute.value),
)
const members = computed(() => data.value.members.filter((m) => m.circle_id === circle.value?.id))
const adding = ref(false),
  search = ref(''),
  order = ref('最近加入'),
  page = ref(1)
const candidates = ref([]),
  loading = ref(false)
const total = ref(0), displayedPage = ref(1), size = ref(20)
const pages = computed(() => Math.max(1, Math.ceil(total.value / size.value)))
watch(
  [adding, search, order, page, size, circle, refreshId],
  async (_, old, cleanup) => {
    if (adding.value || !circle.value) return
    let stale = false
    cleanup(() => (stale = true))
    try {
      const res = await fetchList('members', {
        circle: circle.value.id,
        keyword: search.value,
        page: page.value,
        size: size.value,
        sort: order.value === '最近加入' ? '' : 'oldest',
      })
      if (stale) return
      total.value = res.total
      data.value.members = res.items
      displayedPage.value = page.value = res.page
    } catch (e) {
      toast(e.message)
    }
  },
  { immediate: true },
)
watch([search, order, size], () => (page.value = 1))
watch(adding, () => {
  search.value = ''
  page.value = 1
})
watch([adding, search, page, refreshId], ([visible, key, n], _, cleanup) => {
  if (!visible || !circle.value) return
  let stale = false
  loading.value = true
  candidates.value = []
  const timer = setTimeout(async () => {
    try {
      const rows = await request(
        'community/member/candidates?keyword=' + encodeURIComponent(key) + '&page=' + n + '&circle=' + circle.value.id,
      )
      if (!stale) candidates.value = rows
    } catch (e) {
      if (!stale) toast(e.message)
    } finally {
      if (!stale) loading.value = false
    }
  }, 180)
  cleanup(() => {
    stale = true
    clearTimeout(timer)
  })
})
const rows = computed(() => (adding.value ? candidates.value.slice(0, 20) : members.value))
async function change(m) {
  const user = m.user_id || m.username
  const action = adding.value ? '添加' : '移出'
  const confirmed = await confirmAction({
    title: action + '成员',
    action,
    danger: !adding.value,
    user: { realname: m.realname, login_name: m.login_name || user, avatar: m.avatar },
    message: `确定将该用户${adding.value ? '加入' : '移出'}「${circle.value.name}」吗？`,
  })
  if (!confirmed) return
  await save(
    'member/' + circle.value.id + '/' + encodeURIComponent(user),
    adding.value ? {} : null,
    adding.value ? 'POST' : 'DELETE',
    adding.value ? '已添加成员' : '已移出成员',
  )
}
</script>
<template>
  <div class="members">
    <button @click="go('circles')"><ArrowLeft />返回圈子管理</button>
    <template v-if="circle">
      <div class="section-title">
        <h1><EntryLogo kind="circles" :item="circle" /> {{ circle.name }} · {{ circle.members }} 位成员</h1>
        <button v-if="adding" class="outline" @click="adding = false">返回成员列表</button>
        <button v-else-if="circle.status" class="primary" @click="adding = true"><UserPlus />添加成员</button
        ><span v-else>圈子已停用</span>
      </div>
      <section class="panel">
        <div class="bar">
          <h2>{{ adding ? '添加成员' : '成员列表' }}</h2>
          <input v-model="search" type="search" :placeholder="searchPlaceholder" aria-label="搜索姓名或账号" />
          <select v-if="!adding" v-model="order" aria-label="加入顺序">
            <option>最近加入</option>
            <option>最早加入</option>
          </select>
        </div>
        <div v-for="m in rows" :key="m.user_id || m.username" class="row">
          <div class="record-title">
            <UserAvatar :version="m.avatar" :name="m.realname" />
            <div><b>{{ m.realname || m.login_name }}</b><small>{{ m.login_name || m.user_id || m.username }}</small></div>
          </div>
          <template v-if="adding"
            ><span v-if="m.joined" class="tag">已加入</span
            ><button v-else class="outline" :disabled="busy || !circle.status" @click="change(m)">
              添加
            </button></template
          >
          <template v-else
            ><small>{{ stamp(m.join_time) }} 加入</small
            ><button class="danger" :disabled="busy" @click="change(m)">移出</button></template
          >
        </div>
        <div v-if="!rows.length" class="empty">
          {{ adding && loading ? '正在查询…' : !adding && !circle.members && !search ? '还没有人加入。' : '没有符合条件的用户' }}
        </div>
        <div class="bar" v-if="!adding && total > 20">
          <small>共 {{ total }} 人</small>
          <select aria-label="每页条数" v-model="size"><option :value="20">20 条</option><option :value="50">50 条</option></select>
          <input type="number" aria-label="跳页" min="1" :max="pages" :value="displayedPage" style="width:70px" @change="page = Math.min(pages,Math.max(1,+$event.target.value))"/>
        </div>
        <footer class="row">
          <button :disabled="page === 1" @click="page--">上一页</button>第 {{ adding ? page : displayedPage }} 页<button
            :disabled="adding ? candidates.length <= 20 : page >= pages"
            @click="page++"
          >
            下一页
          </button>
        </footer>
      </section>
    </template>
    <div v-else class="panel empty">圈子不存在或当前账号无权管理成员</div>
  </div>
</template>
<style scoped>
.members {
  max-width: 880px;
  margin: auto;
}
h1 {
  font-size: 23px;
}
input {
  width: 230px;
}
.row {
  padding: 14px 20px;
  border-bottom: 1px solid var(--line);
  gap: 14px;
}
.row > div {
  flex: 1;
  min-width: 0;
}
.bar h2 {
  margin-right: auto;
}
@media (max-width: 560px) {
  input {
    width: 100%;
    order: 3;
  }
  .row {
    padding: 14px;
  }
  .row > small {
    max-width: 120px;
  }
}
</style>
