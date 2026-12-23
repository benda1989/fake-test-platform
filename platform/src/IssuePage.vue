<script setup>
import { ArrowLeft } from 'lucide-vue-next'
import { admin, can, show } from './store'
import { issueRoute, ticket, back } from './feedback'
import IssueForm from './IssueForm.vue'
import IssueDetail from './IssueDetail.vue'
</script>
<template>
  <div class="issue-page">
    <div class="section-title">
      <button @click="back"><ArrowLeft />返回列表</button>
      <button
        v-if="ticket && admin && ticket.allowed?.includes('issue:manage')"
        class="outline"
        @click="show('classify', ticket)"
      >
        分类
      </button>
    </div>
    <IssueForm v-if="issueRoute === 'new' && !admin && can('issue:add')" />
    <IssueDetail v-else-if="ticket" />
    <div v-else class="panel empty">反馈不存在或当前账号无权查看</div>
  </div>
</template>
<style>
.issue-page {
  max-width: 900px;
  margin: 0 auto;
}
.issue-page .fields > * {
  min-width: 0;
}
.issue-page .fields label {
  grid-template-columns: minmax(0, 1fr);
}
.issue-page .fields .row {
  flex-wrap: wrap;
  gap: 10px;
}
.issue-page .foot {
  display: flex;
  justify-content: flex-end;
  gap: 16px;
  align-items: center;
  flex-wrap: wrap;
}
.issue-page .foot small {
  margin-right: auto;
}
.issue-page .resume {
  background: var(--soft);
  padding: 12px;
  border-radius: 10px;
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}
.issue-page .resume b {
  flex: 1;
}
.issue-page .fields[inert] {
  opacity: 0.5;
}
@media (max-width: 600px) {
  .issue-page .fields {
    padding: 16px;
  }
}
</style>
