<script setup>
import { reactive, ref, watch } from 'vue'
import { request, section, refreshId, toast, go, stamp, searchPlaceholder } from './store'
import { Search } from 'lucide-vue-next'
import PeoplePager from './PeoplePager.vue'
import UserDetail from './UserDetail.vue'
import UserAvatar from './UserAvatar.vue'
const params = reactive({ keyword: '', state: '', sort: '', page: 1, size: 20 })
const selected = ref(section.value.split('/')[1])
const result = ref({ items: [] })
function closeDetail() {
  selected.value = null
  if (section.value !== 'users') go('users')
}
let serial = 0
async function read() {
  const n = ++serial
  try {
    const res = await request('community/users?' + new URLSearchParams(params))
    if (n !== serial) return
    const lastPage = Math.max(1, Math.ceil(res.total / params.size))
    if (params.page > lastPage) params.page = lastPage
    else result.value = res
  } catch (e) {
    toast(e.message)
  }
}
watch(
  () => [params.keyword, params.state, params.sort, params.size],
  () => (params.page = 1),
)
watch([params, refreshId], read, { immediate: true })
</script>
<template>
  <div class="panel">
    <div class="management-tools users">
      <label class="search">
        <Search /><input type="search" aria-label="搜索用户" v-model="params.keyword" :placeholder="searchPlaceholder" />
      </label>
      <select v-model="params.state" aria-label="筛选状态">
        <option value="">全部状态</option>
        <option v-for="s in ['正常', '禁言中', '已拉黑']" :key="s">{{ s }}</option>
      </select>
      <select v-model="params.sort" aria-label="排序">
        <option value="">最近注册</option>
        <option value="expiry">禁言到期时间</option>
      </select>
    </div>
    <div class="scroll">
      <table class="admin-table user-list">
        <thead>
          <tr>
            <th>用户</th>
            <th>登录名与编号</th>
            <th>注册时间</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="u in result.items" :key="u.id">
            <td>
              <div class="record-title">
                <UserAvatar :version="u.avatar" :name="u.realname" /><b>{{ u.realname || u.login_name }}</b>
              </div>
            </td>
            <td>{{ u.login_name }} · {{ u.id }}</td>
            <td>{{ stamp(u.create_time) }}</td>
            <td>
              {{ u.state }} <small v-if="u.state === '禁言中'">{{ stamp(u.muted_until) }}</small>
            </td>
            <td><button aria-haspopup="dialog" @click="selected = u.id">用户详情</button></td>
          </tr>
        </tbody>
      </table>
    </div>
    <PeoplePager v-model:page="params.page" v-model:size="params.size" :total="result.total" />
  </div>
  <UserDetail v-if="selected" :key="selected" :id="selected" @close="closeDetail" @changed="read" />
</template>
