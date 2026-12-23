<script setup>
import { computed, ref } from 'vue'
import { data, searchPlaceholder } from './store'
const code = defineModel('code')
const version = defineModel('version')
const keyword = ref('')
const products = computed(() =>
  data.value.products.filter(
    (p) =>
      p.status &&
      (p.code === code.value || (p.name + ' ' + p.code).toLowerCase().includes(keyword.value.trim().toLowerCase())),
  ),
)
</script>
<template>
  <div class="product">
    <label>搜索产品<input v-model="keyword" type="search" :placeholder="searchPlaceholder" /></label>
    <label
      >关联产品<select v-model="code" @change="version = ''">
        <option value="">不关联产品</option>
        <option v-for="p in products" :key="p.code" :value="p.code">{{ p.name }}</option>
      </select></label
    >
    <label>产品版本<input v-model.trim="version" maxlength="50" :disabled="!code" placeholder="选填，如 2.0" /></label>
  </div>
</template>
<style scoped>
.product {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.product label {
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
}
@media (max-width: 600px) {
  .product {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .product label:last-child {
    grid-column: 1/-1;
  }
}
</style>
