<script setup>
import { computed, ref, watch, onMounted } from 'vue'
import { request, types } from './store'
const emit = defineEmits(['ready'])
const route = defineModel({ required: true })
const props = defineProps({ row: { type: Object, default: () => ({}) }, readonly: Boolean })
const locked = computed(
  () =>
    props.readonly ||
    !!(
      props.row.route_locked &&
      props.row.product_code &&
      props.row.activity_type &&
      props.row.category_id &&
      props.row.feedback_type
    ),
)
const catalog = ref([]),
  products = ref([]),
  categories = ref([]),
  keyword = ref(''),
  error = ref(''),
  preview = ref()
watch(
  () => preview.value?.state === 'ready' || (preview.value?.state === 'fallback' && route.value.acceptFallback),
  (ready) => emit('ready', !!ready),
  { immediate: true },
)
onMounted(async () => {
  try {
    const [t, p, c] = await Promise.all([
      request('community/activity/types'),
      request('community/scope/options?dimension=product&all=true'),
      request('community/scope/options?dimension=category&all=true'),
    ])
    catalog.value = t.filter((i) => i.enabled)
    products.value = p.items
    categories.value = c.items
  } catch (e) {
    error.value = e.message
  }
})
const options = (items, id) =>
  items.filter((x) => String(id) === x.item || x.name.toLowerCase().includes(keyword.value.trim().toLowerCase()))
const product = computed(() => products.value.find((x) => x.item === route.value.productCode)?.name)
const category = computed(() => categories.value.find((x) => x.item === String(route.value.categoryId))?.name)
watch(
  () => [route.value.productCode, route.value.categoryId, route.value.activityType, route.value.feedbackType],
  (keys, _, cleanup) => {
    preview.value = null
    route.value.acceptFallback = false
    if (keys.some((x) => !x)) return
    let live = true
    const timer = setTimeout(async () => {
      try {
        const result = await request('community/activity/preview', route.value)
        if (live) preview.value = result
      } catch (e) {
        if (live) preview.value = { error: e.message }
      }
    }, 200)
    cleanup(() => {
      clearTimeout(timer)
      live = false
    })
  },
  { immediate: true },
)
</script>
<template>
  <section class="route-box">
    <strong>测试对象与反馈归属</strong>
    <small v-if="row.legacy_route">旧活动待补归属，补齐后仅影响新反馈。</small>
    <small v-if="locked && (!readonly || !row.activity_type)">{{
      readonly ? '如需补齐归属，请先编辑活动。' : '活动已有报名或反馈，归属与测试版本已锁定。'
    }}</small>
    <input
      v-if="!locked"
      type="search"
      placeholder="搜索产品或板块"
      aria-label="搜索产品或板块"
      v-model="keyword"
      @keydown.enter.prevent
    />
    <fieldset v-if="!readonly" :disabled="locked" class="routing-fields">
      <label
        >关联产品<select v-model="route.productCode" @change="route.productVersion = ''">
          <option value="">请选择产品</option>
          <option v-for="p in options(products, route.productCode)" :key="p.item" :value="p.item">
            {{ p.name }}
          </option>
        </select></label
      >
      <label
        >测试版本<input maxlength="50" v-model.trim="route.productVersion" placeholder="选填，如 2.3 内测版"
      /></label>
      <label
        >活动类型<select v-model="route.activityType">
          <option value="">请选择活动类型</option>
          <option v-for="t in catalog" :key="t.id" :value="t.id">{{ t.name }}</option>
        </select></label
      >
      <label
        >反馈板块<select v-model="route.categoryId">
          <option :value="null">请选择板块</option>
          <option v-for="c in options(categories, route.categoryId)" :key="c.item" :value="Number(c.item)">
            {{ c.name }}
          </option>
        </select></label
      >
      <label
        >反馈类型<select v-model="route.feedbackType">
          <option value="" disabled>请选择反馈类型</option>
          <option v-for="t in types" :key="t">{{ t }}</option>
        </select></label
      >
    </fieldset>
    <small v-if="error || preview?.error" role="alert">{{ error || preview.error }}</small>
    <template v-else-if="preview">
      <small>{{ route.feedbackType }} × {{ category }} × {{ product }}</small>
      <small v-if="preview.state === 'ready'">有专员可回复 {{ preview.roles.join('、') }}</small>
      <label class="check" v-else-if="preview.state === 'fallback'"
        ><input type="checkbox" v-model="route.acceptFallback" />仅兜底岗位可回复，确认由其处理</label
      >
      <small v-else class="danger">没有可回复人员，请保存草稿并联系授权管理员。</small>
    </template>
    <small v-else>发布前须确认产品、活动类型、板块和反馈类型。</small>
  </section>
</template>
<style scoped>
.route-box {
  display: grid;
  padding: 14px;
  gap: 10px;
  border-radius: 12px;
  background: var(--soft, #f4f7fb);
  min-width: 0;
  container-type: inline-size;
}
.routing-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  padding: 0;
  margin: 0;
  border: 0;
  min-width: 0;
  gap: 10px;
}
.routing-fields label {
  display: grid;
  min-width: 0;
  gap: 4px;
}
.route-box :is(select, input:not([type='checkbox'])) {
  min-width: 0;
  width: 100%;
}
.route-box .check {
  display: flex;
  gap: 7px;
  align-items: center;
}
.route-box small {
  white-space: normal;
}
@container (max-width:420px) {
  .routing-fields {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
