<script setup>
import { facets as f, section as k } from './store'
</script>

<template>
  <select v-model="f.sort" aria-label="排序">
    <option :value="undefined">
      {{ { posts: '最新发布', signups: '最近报名' }[k] || '默认排序' }}
    </option>
    <template v-if="k === 'posts'"
      ><option value="recent">最近回复</option>
      <option value="replies">回复最多</option></template
    >
    <option v-if="['categories', 'circles'].includes(k)" value="created">最近创建</option>
    <option v-if="k === 'signups'" value="oldest">最早报名</option>
    <option v-if="k === 'circles'" value="members">成员最多</option>
    <template v-if="k === 'posts'"
      ><option value="hot">最热（近 7 天）</option>
      <option value="likes">点赞最多</option></template
    >
  </select>
</template>
