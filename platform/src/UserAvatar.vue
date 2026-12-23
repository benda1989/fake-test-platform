<script setup>
import { computed } from 'vue'
import { UserRound } from 'lucide-vue-next'
import Picture from './Picture.vue'

const props = defineProps({ name: String, version: String })
const initial = computed(() => Array.from(props.name?.trim() || '')[0]?.toUpperCase())
</script>

<template>
  <span class="user-avatar" aria-hidden="true">
    <Picture :version="version">
      <span v-if="initial" class="avatar-initial">{{ initial }}</span>
      <UserRound v-else />
    </Picture>
  </span>
</template>

<style scoped>
.user-avatar {
  display: inline-grid;
  place-items: center;
  vertical-align: middle;
  flex: none;
  width: var(--avatar-size, 32px);
  height: var(--avatar-size, 32px);
  overflow: hidden;
  border-radius: 50%;
  background: var(--soft);
  color: var(--accent);
  font-size: calc(var(--avatar-size, 32px) * 0.42);
  font-weight: 600;
  line-height: 1;
}
.user-avatar :deep(img) {
  width: 100%;
  height: 100%;
  border-radius: inherit;
  object-fit: cover;
}
</style>
