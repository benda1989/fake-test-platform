<script setup>
import { computed, defineAsyncComponent, ref } from 'vue'
import { busy } from './store'
const RichTextEditor = defineAsyncComponent(() => import('./components/editor/RichTextEditor.vue'))
const props = defineProps({ target: String, limit: Number })
const draft = defineModel({ required: true })
const emit = defineEmits(['submit', 'cancel'])
const uploading = ref(false)
const action = computed(() => (draft.value.id ? '保存' : props.target ? '回复评论' : '发布评论'))
const label = computed(() => (draft.value.id ? '编辑回复' : props.target ? '回复 ' + props.target : '评论内容'))
const hint = computed(
  () =>
    (props.target ? '回复 ' + props.target + '…' : '写下你的评论…') +
    '\n可以分享使用场景、遇到的问题或改进建议。\n请勿公开个人联系方式等隐私信息。',
)
</script>

<template>
  <form
    class="composer"
    :class="{ inline: target || draft.id }"
    :aria-label="label"
    :inert="busy"
    @submit.prevent="!uploading && !busy && emit('submit')"
  >
    <RichTextEditor
      comment
      v-model="draft.contentHtml"
      v-model:attachments="draft.attachmentIds"
      :label="label"
      :limit="limit"
      :placeholder="hint"
      :autofocus="!!target || !!draft.id"
      @uploading="uploading = $event"
    />
    <div class="actions">
      <button class="primary" :disabled="busy || uploading">{{ action }}</button>
      <button v-if="target || draft.id" type="button" class="outline" :disabled="busy" @click="emit('cancel')">
        取消
      </button>
    </div>
  </form>
</template>

<style scoped>
.composer {
  padding: 22px var(--gutter);
  margin-top: 18px;
}
.composer.inline {
  margin-top: 10px;
  padding: 16px;
  background: #f2f5f5;
  border-radius: 10px;
}
.actions {
  margin-top: 14px;
  gap: 10px;
}
@media (max-width: 560px) {
  .composer {
    padding: 14px;
    margin-top: 12px;
  }
  .composer.inline {
    padding: 9px;
  }
  .actions {
    margin-top: 10px;
  }
  .actions button {
    padding: 9px 14px;
  }
}
</style>
