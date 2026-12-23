<script setup>
import { inWindow, phase, range } from './activityPlan'
import MoreChoices from './MoreChoices.vue'
import { computed, reactive, ref, watch } from 'vue'
import { ClipboardList } from 'lucide-vue-next'
import RichTextEditor from './components/editor/RichTextEditor.vue'
import { plainText } from './components/editor/sanitize'
import { richPayload, editorFields, templateHtml } from './components/forms/richFields'
import { useFormDraft } from './components/forms/useFormDraft'
import { data as d, load, request, toast, types, canSubmitActivityFeedback } from './store'
import { back, openIssue } from './feedback'
import ProductPicker from './ProductPicker.vue'
const activity = history.state?.who === d.value.username ? history.state.activity : null
const f = reactive({
  type: activity ? '测试反馈' : '改进建议',
  activity: activity || null,
  actualVersion: '',
  category: null,
  title: '',
  productCode: '',
  productVersion: '',
  contentHtml: '',
  attachmentIds: [],
})
const { pending, status, discard, restore } = useFormDraft(
  f,
  JSON.stringify([d.value.username, 'issue', null, activity || null]),
)
const uploading = ref(false),
  busy = ref(false),
  error = ref('')
const canInsert = computed(() => !plainText(f.contentHtml).trim() && !/<(img|table|hr)\b/i.test(f.contentHtml))
const selected = computed(() => d.value.activities.find((a) => String(a.id) === String(f.activity)))
const linked = computed(() =>
  selected.value?.activity_type &&
  selected.value?.category_id &&
  selected.value?.product_code &&
  selected.value?.feedback_type
    ? selected.value
    : null,
)
watch(
  () => f.activity,
  () => (f.actualVersion = ''),
  { flush: 'sync' },
)
const blocked = computed(() => {
  if (!f.activity) return ''
  const item = selected.value
  if (!item || phase(item) !== '进行中') return '仅进行中的活动可提交反馈，请重新选择'
  if (!canSubmitActivityFeedback(item.participation)) return '仅能为已报名的活动提交测试反馈'
  if (!inWindow(item, 'feedback')) return '问题与建议开放时间为 ' + range(item, 'feedback')
  return ''
})
async function submit() {
  if (busy.value || uploading.value || pending.value || blocked.value) return
  busy.value = true
  error.value = ''
  try {
    const body = richPayload('issue', f, editorFields('issue'))
    delete body.actualVersion
    const a = linked.value
    if (a)
      Object.assign(body, {
        type: a.feedback_type,
        category: a.category_id,
        productCode: a.product_code,
        productVersion: a.product_version || f.actualVersion,
      })
    const { id } = await request('community/issue', body)
    discard()
    await load().catch(() => toast('已提交，请刷新查看'))
    openIssue(id, null, true)
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <form class="panel issue-form" @submit.prevent="submit">
    <div class="bar"><h1>提交反馈</h1></div>
    <div class="resume" v-if="pending">
      <b>有未提交的草稿 · {{ pending.title || '未命名' }}</b>
      <button type="button" @click="discard">丢弃草稿</button
      ><button type="button" @click="restore">恢复草稿</button>
    </div>
    <div class="fields" :inert="!!pending || busy">
      <label>标题<input v-model="f.title" required maxlength="100" placeholder="用一句话概括" /></label>
      <div class="choices">
        <label v-if="!linked"
          >反馈类型<select v-model="f.type">
            <option v-for="t in types" :key="t">{{ t }}</option>
          </select></label
        >
        <label v-if="!linked"
          >板块<select v-model="f.category">
            <option :value="null">暂不分类</option>
            <option v-for="c in d.categories.filter((x) => x.status)" :key="c.id" :value="c.id">
              {{ c.name }}
            </option>
          </select></label
        >
        <label
          >关联测试<select v-model="f.activity">
            <option :value="null">不关联活动</option>
            <option v-for="a in d.activities.filter((x) => inWindow(x, 'feedback'))" :key="a.id" :value="a.id">
              {{ a.title }}
            </option>
          </select></label
        >
      </div>
      <MoreChoices kind="activities" @select="f.activity = $event" /><MoreChoices
        v-if="!linked"
        kind="categories"
        @select="f.category = $event"
      />
      <div v-if="linked">
        <b>沿用活动归属</b>
        <p>
          {{ linked.feedback_type }} · {{ linked.category_name }} · {{ linked.product_name }}
          {{ linked.product_version }}
        </p>
        <label v-if="!linked.product_version"
          >实际测试版本<input v-model.trim="f.actualVersion" maxlength="50" placeholder="选填"
        /></label>
      </div>
      <ProductPicker v-else v-model:code="f.productCode" v-model:version="f.productVersion" />
      <div class="row">
        <b>详细内容</b
        ><button
          type="button"
          :disabled="!canInsert || uploading"
          @click="f.contentHtml = templateHtml(linked?.feedback_type || f.type)"
        >
          <ClipboardList />插入模板
        </button>
      </div>
      <RichTextEditor
        v-model="f.contentHtml"
        v-model:attachments="f.attachmentIds"
        :limit="1000"
        label="详细内容"
        @uploading="uploading = $event"
      />
      <p v-if="error" class="danger" role="alert">{{ error }}</p>
      <div class="foot">
        <small>{{ uploading ? '正在上传文件…' : status }}</small
        ><button type="button" @click="back">取消</button>
        <small v-if="blocked" role="status">{{ blocked }}</small>
        <button v-else class="primary" :disabled="busy || uploading || !!pending">提交反馈</button>
      </div>
    </div>
  </form>
</template>
<style scoped>
.choices {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
h1 {
  font-size: 22px;
}
@media (max-width: 600px) {
  .choices {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .choices label:last-child {
    grid-column: 1/-1;
  }
}
</style>
