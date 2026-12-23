<script setup>
import { ref } from 'vue'
import { ThumbsUp } from 'lucide-vue-next'
import { online, admin, blocked, show, request, toast, facets, replySort, data } from './store'
const props = defineProps({ kind: String, item: Object, hot: Boolean })
const pending = ref(false)
async function vote() {
  if (!online.value) return show('login')
  if (pending.value) return
  pending.value = true
  const { kind, item } = props,
    who = data.value.username
  try {
    const res = await request('community/like/' + kind + '/' + item.id, { liked: !item.liked })
    if (data.value.username !== who) return
    const rows = [
      item,
      ...(data.value[kind] || []),
      ...(data.value.homeBlocks || []).filter((m) => m.key === kind).flatMap((m) => m.items),
      ...(data.value.dashboard?.cards || []).filter((c) => c.rule.source === kind).flatMap((c) => c.items || []),
    ]
    rows.filter((r) => r.id === item.id).forEach((r) => Object.assign(r, res))
  } catch (e) {
    toast(e.message)
  } finally {
    pending.value = false
  }
}
</script>
<template>
  <span class="vote"
    ><small v-if="admin">近 7 天 {{ item.hot || 0 }} · 总赞 {{ item.likes || 0 }}</small>
    <template v-else
      ><button
        type="button"
        :aria-label="(item.liked ? '取消点赞' : '点赞') + ' ' + (item.likes || 0)"
        :aria-pressed="!!item.liked"
        :disabled="pending || blocked"
        @click.prevent.stop="vote"
      >
        <ThumbsUp />{{ item.likes || 0 }}
      </button>
      <small v-if="hot || (kind === 'replies' ? replySort : facets.sort) === 'hot'"
        >近 7 天 {{ item.hot || 0 }}</small
      ></template
    ></span
  >
</template>
<style scoped>
.vote {
  display: inline-flex;
  gap: 5px;
  align-items: center;
  flex-wrap: wrap;
  white-space: nowrap;
}
.vote button {
  padding: 4px 8px;
  border-radius: 8px;
  color: var(--muted);
  font-size: 13px;
}
.vote button:hover,
.vote button[aria-pressed='true'] {
  background: var(--soft);
  color: var(--accent);
}
.vote button[aria-pressed='true'] svg {
  fill: currentColor;
}
.vote svg {
  width: 15px;
  height: 15px;
}
</style>
