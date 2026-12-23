<script setup>
import { signupStates } from './activityPlan'
import { Search } from 'lucide-vue-next'
import ListSort from './ListSort.vue'
import MoreChoices from './MoreChoices.vue'
import { admin, facets as f, filter, section as k, data, can, searchPlaceholder } from './store'
</script>

<template>
  <div class="management-tools" :class="k">
    <label v-if="k !== 'signups'" class="search">
      <Search /><input type="search" v-model="filter" :placeholder="searchPlaceholder" aria-label="关键词" />
    </label>
    <template v-if="k === 'posts'">
      <select v-model="f.category" aria-label="板块">
        <option :value="undefined">全部板块</option>
        <option v-for="c in data.categories" :key="c.id" :value="c.id">{{ c.name }}</option>
      </select>
      <select v-model="f.circle" aria-label="圈子">
        <option :value="undefined">全部圈子</option>
        <option v-for="c in data.circles" :key="c.id" :value="c.id">{{ c.name }}</option>
      </select>
      <select v-model="f.scope" aria-label="讨论范围">
        <option :value="undefined">全部范围</option>
        <option value="public">公开讨论</option>
        <option value="private">圈内讨论</option>
        <option value="joined">我加入的圈子</option>
        <option value="mine">我的发帖</option>
      </select>
    </template>
    <template v-else-if="k === 'signups'">
      <select v-model="f.activity" aria-label="测试活动">
        <option :value="undefined">全部活动</option>
        <option v-for="a in data.activities" :key="a.id" :value="a.id">{{ a.title }}</option>
      </select>
      <select v-model="f.status" aria-label="参与状态">
        <option :value="undefined">全部参与状态</option>
        <option v-for="s in signupStates" :key="s">{{ s }}</option>
      </select>
      <input v-model="f.author" aria-label="参与人" :placeholder="searchPlaceholder" />
    </template>
    <template v-else>
      <select v-model="f.status" aria-label="筛选状态">
        <option :value="undefined">全部状态</option>
        <template v-if="k === 'circles'">
          <option value="1">启用</option>
          <option value="0">停用</option>
        </template>
        <template v-else>
          <option value="发布">招募中</option>
          <option>待测试</option>
          <option>进行中</option>
          <option>结束</option>
          <option>草稿</option>
        </template>
      </select>
      <template v-if="admin && k === 'activities'">
        <select v-model="f.product" aria-label="筛选产品">
          <option :value="undefined">全部产品</option>
          <option v-for="p in data.products" :value="p.code">{{ p.name }}</option>
        </select>
        <select v-model="f.activityType" aria-label="筛选活动类型">
          <option :value="undefined">全部活动类型</option>
          <option v-for="t in data.activityTypes" :value="t.id">{{ t.name }}</option>
        </select>
      </template>
      <template v-if="k === 'activities' && can('signup:add')">
        <label class="check"><input type="checkbox" v-model="f.signed" />我已报名</label>
        <label class="check"><input type="checkbox" v-model="f.available" />我可报名</label>
      </template>
    </template>
    <div v-if="k !== 'posts'" class="date-range">
      <input type="date" v-model="f.from" aria-label="开始日期" />
      <span>至</span>
      <input type="date" v-model="f.to" aria-label="结束日期" />
    </div>
    <ListSort v-if="k === 'circles' || k === 'signups'" />
    <MoreChoices v-if="k === 'signups'" kind="activities" @select="f.activity = $event" />
  </div>
</template>

<style scoped>
.management-tools.signups {
  display: grid;
  grid-template-columns: minmax(0, 1.5fr) minmax(128px, 1fr) minmax(122px, 1fr) auto minmax(104px, 1fr);
}
.signups > :is(select, input) {
  padding-inline: 8px;
}
.check,
.date-range {
  display: flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
  color: var(--muted);
  font-size: 14px;
}
.check input {
  width: 16px;
  height: 16px;
  accent-color: var(--accent);
}
.date-range input {
  width: 142px;
  height: 40px;
  padding: 6px;
  font-variant-numeric: tabular-nums;
}
.management-tools :deep(details) {
  flex-basis: 100%;
  grid-column: 1/-1;
  order: 2;
}
@media (max-width: 1180px) {
  .management-tools.signups {
    grid-template-columns: minmax(0, 1fr) 116px 114px auto 96px;
    gap: 7px;
    padding: 12px;
  }
  .signups > :is(select, input),
  .date-range input {
    font-size: 13px;
  }
  .date-range input {
    width: 125px;
  }
}
@media (max-width: 1000px) {
  .management-tools.signups {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .signups > :is(select:first-child, input) {
    grid-column: 1/-1;
  }
  .signups > input {
    grid-row: 2;
  }
  .date-range {
    grid-column: 1/-1;
    order: 1;
  }
  .date-range input {
    flex: 1;
  }
}
@media (max-width: 380px) {
  .management-tools.activities > :is(.search, select) {
    grid-column: 1/-1;
  }
}
@media (max-width: 580px) {
  .management-tools.posts {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .posts .search {
    grid-column: 1/-1;
  }
}
</style>
