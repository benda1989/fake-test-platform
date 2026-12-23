<script setup>
import { computed } from 'vue'
import { ArrowUp, ArrowDown, Plus, Trash2 } from 'lucide-vue-next'

const props = defineProps({ block: Object })
const links = computed(() => props.block.links || [])
const options = computed(() => props.block.display)
function add() {
  props.block.links ??= []
  props.block.links.push({ label: '', href: '', newTab: true })
}
function move(index, by) {
  const list = links.value
  list.splice(index + by, 0, list.splice(index, 1)[0])
}
</script>

<template>
  <section class="footer-links">
    <div class="row">
      <b
        >友情链接 <small>{{ links.length }} / 20</small></b
      >
      <button type="button" class="outline" :disabled="links.length >= 20" @click="add"><Plus />添加链接</button>
    </div>
    <small>链接显示在版权说明和备案信息上方。支持 HTTPS 网址或站内栏目，可用箭头调整顺序。</small>
    <div v-if="links.length" class="admin-grid">
      <label
        >链接栏名称
        <input
          :value="options.linkLabel ?? '友情链接'"
          maxlength="30"
          placeholder="留空隐藏名称"
          @input="options.linkLabel = $event.target.value"
        />
      </label>
      <label
        >链接排布
        <select :value="options.linkLayout || 'horizontal'" @change="options.linkLayout = $event.target.value">
          <option value="horizontal">横向排列</option>
          <option value="vertical">纵向排列</option>
        </select>
      </label>
      <label v-if="options.linkLayout !== 'vertical'"
        >链接分隔符
        <select :value="options.separator || 'bar'" @change="options.separator = $event.target.value">
          <option value="bar">竖线 ｜</option>
          <option value="dot">圆点 ·</option>
          <option value="space">空格</option>
        </select>
      </label>
    </div>
    <datalist id="footer-targets">
      <option value="#home">社区首页</option>
      <option value="#posts">交流讨论</option>
      <option value="#categories">探索板块</option>
      <option value="#circles">兴趣圈子</option>
      <option value="#activities">测试活动</option>
      <option value="#profile">我的</option>
      <option value="#signups">我的测试活动</option>
      <option value="#my-issues">问题与建议</option>
    </datalist>
    <div v-for="(link, i) in links" :key="i" class="link-row" role="group" :aria-label="'链接 ' + (i + 1)">
      <label
        >链接文字
        <input v-model.trim="link.label" required maxlength="60" placeholder="如：关于我们" />
      </label>
      <label
        >跳转地址
        <input
          v-model.trim="link.href"
          required
          maxlength="500"
          list="footer-targets"
          placeholder="https:// 或 #activities"
        />
      </label>
      <div class="buttons">
        <label class="check"><input type="checkbox" v-model="link.newTab" />新窗口打开</label>
        <button type="button" aria-label="上移链接" :disabled="!i" @click="move(i, -1)"><ArrowUp /></button>
        <button type="button" aria-label="下移链接" :disabled="i === links.length - 1" @click="move(i, 1)">
          <ArrowDown />
        </button>
        <button type="button" class="danger" aria-label="删除链接" @click="links.splice(i, 1)"><Trash2 /></button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.footer-links {
  container-type: inline-size;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  border-block: 1px solid var(--line);
  padding-block: 16px;
}
.row,
.buttons {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.row {
  justify-content: space-between;
}
b small {
  display: inline;
  margin-left: 6px;
}
.link-row {
  display: grid;
  gap: 12px;
  align-items: end;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.6fr) auto;
  padding-top: 12px;
  border-top: 1px dashed var(--line);
}
.link-row label {
  min-width: 0;
}
.buttons {
  min-height: 42px;
}
.buttons button {
  padding: 7px;
  border-radius: 6px;
}
.buttons button:hover {
  background: var(--soft);
}
.buttons button:disabled {
  opacity: 0.35;
  cursor: default;
}
@container (max-width:660px) {
  .link-row {
    grid-template-columns: minmax(0, 1fr);
  }
  .buttons label {
    margin-right: auto;
  }
}
</style>
