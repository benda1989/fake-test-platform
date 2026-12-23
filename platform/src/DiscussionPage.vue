<script setup>
import Picture from './Picture.vue'
import RelativeTime from './RelativeTime.vue'
import Like from './Like.vue'
import { admin, anchorId, replySort, replyWindow as win, windowPage } from './store'
import { computed, defineAsyncComponent, onMounted, nextTick, ref, watch } from 'vue'
import {
  ArrowLeft,
  BadgeCheck,
  Globe2,
  LockKeyhole,
  ChevronDown,
  PencilLine,
  MessageCircle,
  Trash2,
} from 'lucide-vue-next'
import { busy, can, data, online, remove, replies, save, show, toast } from './store'
import RichTextViewer from './components/editor/RichTextViewer.vue'
import { attachments, prepareEditors, richPayload } from './components/forms/richFields'

import CommentComposer from './CommentComposer.vue'
const UserDetail = defineAsyncComponent(() => import('./UserDetail.vue'))
const selectedAuthor = ref(null)
const props = defineProps({ post: { type: Object, required: true } })
defineEmits(['back'])

const author = computed(() => props.post.author || '社区成员')
const comments = computed(() => replies(props.post.id))
const moderate = computed(() => can('post:moderate'))
const canEdit = computed(() => moderate.value || (can('post:edit') && data.value.username === props.post.create_by))
const field = { key: 'content', label: '评论', limit: 2000 }
const emptyDraft = () => ({ contentHtml: '', attachmentIds: [] })
const draft = ref(emptyDraft())
const drafts = ref({})
const replyingTo = ref(null)
const collapsed = ref(new Set())
const edit = ref(null)
const sorting = ref(false)
const byId = computed(() => new Map(comments.value.map((comment) => [comment.id, comment])))
// Keep each loaded conversation together, even if a child ranks before its parent.
const threads = computed(() => {
  const groups = new Map()
  const byReply = new Map()
  for (const reply of [...comments.value].sort((a, b) => a.floor_no - b.floor_no)) {
    const group = byReply.get(reply.parent_reply_id) || { id: reply.id, rows: [] }
    group.rows.push(reply)
    byReply.set(reply.id, group)
  }
  for (const reply of comments.value) {
    const group = byReply.get(reply.id)
    groups.set(group.id, group)
  }
  return [...groups.values()]
})
function toggleThread(id) {
  if (collapsed.value.has(id)) collapsed.value.delete(id)
  else collapsed.value.add(id)
}

const highlight = ref(),
  origin = ref()
onMounted(async () => {
  const id = anchorId.value
  if (!id || !online.value) return
  const reply = comments.value.find((r) => String(r.id) === id)
  if (!reply) return toast('该评论已不可见')
  highlight.value = reply.id
  await nextTick()
  document.getElementById('reply-' + id)?.scrollIntoView({ block: 'center' })
})
function authorPage(item) {
  selectedAuthor.value = {
    id: item.author_id,
    source: (item.floor_no ? '回复 #' : '讨论 #') + item.id,
  }
}
async function jumpTo(id, from) {
  if (!(await windowPage('replies', 1, id))) return
  collapsed.value.clear()
  origin.value = from
  highlight.value = id
  await nextTick()
  document.getElementById('reply-' + id)?.scrollIntoView({ block: 'center' })
}
function target(reply) {
  drafts.value[reply.id] ??= emptyDraft()
  replyingTo.value = reply.id
}
async function sortBy(sort) {
  if (replySort.value === sort || busy.value || sorting.value) return
  sorting.value = true
  replySort.value = sort
  origin.value = highlight.value = replyingTo.value = null
  collapsed.value.clear()
  try {
    await windowPage('replies')
  } finally {
    sorting.value = false
  }
}
function editComment(reply) {
  replyingTo.value = null
  const form = { id: reply.id, content: reply.content }
  prepareEditors(form, [field], reply)
  edit.value = form
}

// The page can refresh while a moderator is editing a reply removed elsewhere.
watch(comments, (items) => {
  if (replyingTo.value && !byId.value.has(replyingTo.value)) replyingTo.value = null
  if (edit.value && (!moderate.value || !items.some((item) => item.id === edit.value.id))) {
    edit.value = null
    toast('回复已变更，无法继续编辑')
  }
})

async function submit(form, parentId) {
  if (busy.value) return
  let body
  try {
    body = richPayload('reply', { ...form, post: props.post.id, parentReplyId: parentId }, [field])
  } catch (error) {
    toast(error.message)
    return
  }
  const message = form.id ? '回复已更新' : parentId ? '已回复评论' : '评论已发布'
  const ok = await save('reply', body, 'POST', message, false)
  if (!ok) return
  if (form.id) {
    edit.value = null
    return
  }
  if (parentId) {
    delete drafts.value[parentId]
    replyingTo.value = null
  } else draft.value = emptyDraft()
  await jumpTo(ok.id)
}
</script>

<template>
  <div class="discussion-page">
    <div class="row page-actions">
      <button class="outline" @click="$emit('back')"><ArrowLeft />返回列表</button>
      <button v-if="canEdit" @click="show('post', post)"><PencilLine />编辑帖子</button>
    </div>
    <article class="panel original">
      <div class="context">
        <span class="tag">{{ post.category }}</span>
        <span v-if="post.circle_id"><LockKeyhole />{{ post.circle }} · 圈内讨论</span>
        <span v-else><Globe2 />公开讨论</span>
      </div>
      <div class="byline">
        <Picture :version="post.avatar"
          ><span class="avatar" aria-hidden="true">{{ author.slice(0, 1) }}</span></Picture
        >
        <button v-if="admin && post.author_id" aria-haspopup="dialog" @click="authorPage(post)">{{ author }}</button>
        <b v-else>{{ author }}</b>
        <span class="tag" v-if="post.honors">{{ post.honors }}</span>
        <small><RelativeTime :value="post.create_time" /></small>
        <Like kind="posts" :item="post" />
      </div>
      <h1>{{ post.title }}</h1>
      <RichTextViewer :html="post.content_html" :text="post.content" :attachments="attachments(post)" />
    </article>
    <CommentComposer
      v-if="online && can('reply:add')"
      class="panel main-comment"
      v-model="draft"
      :limit="field.limit"
      @submit="submit(draft)"
    />
    <section class="panel conversation" aria-labelledby="discussion-replies">
      <div class="reply-heading">
        <h2 id="discussion-replies">评论区</h2>
        <small
          >共 <b>{{ post.comments || 0 }}</b> 条评论</small
        >
        <div class="sorting" v-if="online && post.comments" role="group" aria-label="评论排序">
          <button :aria-pressed="replySort === 'hot'" :disabled="busy || !!edit || sorting" @click="sortBy('hot')">
            按热度
          </button>
          <button :aria-pressed="!replySort" :disabled="busy || !!edit || sorting" @click="sortBy('')">按时间</button>
        </div>
      </div>
      <div v-if="!online" class="guest">
        <button class="primary" @click="show('login')">登录查看回复与参与讨论</button>
      </div>
      <template v-else>
        <p class="guest" v-if="!comments.length">暂无评论</p>
        <div class="row navigation" v-if="win.page > 1 || origin">
          <button v-if="win.page > 1" @click="windowPage('replies', win.page - 1)">上一页回复</button>
          <button v-if="origin" @click="jumpTo(origin)">返回刚才的位置</button>
        </div>
        <div v-for="group in threads" :key="group.id" class="thread">
          <article
            v-for="(reply, index) in group.rows"
            v-show="!index || !collapsed.has(group.id)"
            :id="'reply-' + reply.id"
            :key="reply.id"
            class="comment"
            :class="{ highlight: highlight === reply.id, nested: index > 0 }"
          >
            <Picture :version="reply.avatar">
              <span class="avatar" aria-hidden="true">{{ reply.author?.slice(0, 1) }}</span>
            </Picture>
            <div class="byline">
              <button v-if="admin && reply.author_id" aria-haspopup="dialog" @click="authorPage(reply)">
                {{ reply.author }}
              </button>
              <b v-else>{{ reply.author }}</b>
              <span class="tag" v-if="reply.honors">{{ reply.honors }}</span>
              <span v-if="reply.reply_by_role === '公司回应'" class="role"><BadgeCheck />公司回应</span>
              <span v-else-if="reply.create_by === post.create_by" class="role">（作者）</span>
              <span v-if="reply.parent_reply_id" class="quote">
                <button
                  v-if="reply.parent_floor"
                  :title="reply.parent_text"
                  :aria-label="'查看 ' + reply.parent_author + ' 的原评论'"
                  @click="jumpTo(reply.parent_reply_id, reply.id)"
                >
                  回复
                  <Picture :version="byId.get(reply.parent_reply_id)?.avatar">
                    <span class="avatar" aria-hidden="true">{{ reply.parent_author?.slice(0, 1) }}</span>
                  </Picture>
                  <b>{{ reply.parent_author }}</b>
                  <span class="role" v-if="byId.get(reply.parent_reply_id)?.create_by === post.create_by"
                    >（作者）</span
                  >
                </button>
                <small v-else>原回复已删除</small>
              </span>
            </div>
            <RelativeTime :value="reply.create_time" />
            <div class="message">
              <CommentComposer
                v-if="edit?.id === reply.id"
                v-model="edit"
                :limit="field.limit"
                @submit="submit(edit)"
                @cancel="edit = null"
              />
              <template v-else>
                <p v-if="reply.parent_floor && !index" class="excerpt">{{ reply.parent_text }}</p>
                <RichTextViewer :html="reply.content_html" :text="reply.content" :attachments="attachments(reply)" />
                <div class="reply-actions">
                  <button
                    v-if="can('reply:add') && !edit"
                    :aria-expanded="replyingTo === reply.id"
                    @click="replyingTo === reply.id ? (replyingTo = null) : target(reply)"
                  >
                    <MessageCircle />回复
                  </button>
                  <Like kind="replies" :item="reply" />
                  <template v-if="moderate">
                    <button :disabled="busy || !!edit" @click="editComment(reply)"><PencilLine />编辑</button>
                    <button class="danger" :disabled="busy || !!edit" @click="remove('reply/' + reply.id, '回复')">
                      <Trash2 />删除
                    </button>
                  </template>
                </div>
                <CommentComposer
                  v-if="replyingTo === reply.id"
                  v-model="drafts[reply.id]"
                  :target="reply.author || '社区成员'"
                  :limit="field.limit"
                  @submit="submit(drafts[reply.id], reply.id)"
                  @cancel="replyingTo = null"
                />
              </template>
            </div>
          </article>
          <button
            v-if="group.rows.length > 1 && !edit"
            class="fold"
            :aria-expanded="!collapsed.has(group.id)"
            @click="toggleThread(group.id)"
          >
            {{ collapsed.has(group.id) ? '展开' : '收起' }} {{ group.rows.length - 1 }} 条回复 <ChevronDown />
          </button>
        </div>
        <button class="outline load-comments" v-if="win.cursor" @click="windowPage('replies', win.page + 1, '', true)">
          加载更多回复
        </button>
      </template>
    </section>
  </div>
  <UserDetail
    v-if="admin && selectedAuthor && can('users:view')"
    v-bind="selectedAuthor"
    @close="selectedAuthor = null"
  />
</template>

<style scoped>
.discussion-page {
  width: min(940px, 100%);
  margin: 0 auto;
  --gutter: clamp(16px, 3vw, 28px);
}
.page-actions {
  margin: 0 0 16px;
}
.page-actions .outline {
  padding: 8px 14px;
}
.original {
  padding: 28px var(--gutter) 34px;
}
.context,
.context > span,
.byline,
.role {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  color: var(--muted);
  font-size: 13px;
  overflow-wrap: anywhere;
}
.context {
  margin-bottom: 16px;
}
.context .tag,
.role {
  color: var(--accent);
}
.role {
  gap: 3px;
  font-weight: 600;
}
.context svg,
.role svg,
.reply-actions svg,
.fold svg {
  width: 15px;
  height: 15px;
}
.original .vote {
  margin-left: auto;
}
.original h1 {
  margin: 16px 0 12px;
}
.avatar,
.comment > :deep(.portrait) {
  width: var(--face, 32px);
  height: var(--face, 32px);
  border-radius: 50%;
}
.avatar {
  display: grid;
  place-items: center;
  font-size: 13px;
  font-weight: 650;
  color: var(--accent);
  background: var(--soft);
}
.original > .rich-viewer,
.original :deep(.rich-body) {
  font-size: 16px;
  line-height: 1.9;
}
.conversation {
  margin-top: 18px;
  --indent: 62px;
  padding-bottom: 8px;
}
.reply-heading,
.sorting,
.reply-actions {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}
.reply-heading {
  padding: 18px var(--gutter);
  border-bottom: 1px solid var(--line);
}
.reply-heading h2 {
  margin-right: auto;
  font-size: 18px;
}
.reply-heading b {
  color: var(--accent);
}
.sorting button,
.reply-actions button:not(.danger),
.fold,
.quote button {
  font-size: 13px;
  color: var(--muted);
}
.sorting button {
  min-height: 30px;
}
.sorting button[aria-pressed='true'] {
  color: var(--accent);
  font-weight: 650;
}
.guest {
  text-align: center;
  padding: 32px 0;
}
.navigation {
  margin: 14px var(--gutter) 0;
}
.thread {
  padding: 22px var(--gutter);
}
.thread + .thread {
  border-top: 1px solid var(--line);
}
.comment {
  --face: 46px;
  display: grid;
  grid-template-columns: var(--face) minmax(0, 1fr) auto;
  gap: 5px 16px;
  align-items: start;
}
.comment > .avatar,
.comment > :deep(.portrait) {
  grid-row: 1 / 3;
}
.comment.nested {
  --face: 24px;
  padding: 14px 16px;
  margin: 12px 0 0 var(--indent);
  border-radius: 9px;
  background: #f7f9f9;
  column-gap: 8px;
  align-items: center;
}
.comment.nested > .avatar,
.comment.nested > :deep(.portrait) {
  grid-row: 1;
}
.nested .message {
  grid-column: 1 / -1;
  margin-top: 4px;
}
.comment .byline {
  min-height: 24px;
  gap: 4px;
  font-size: 15px;
  line-height: 1.5;
  min-width: 0;
}
.comment .byline b {
  color: #18393c;
}
.comment.nested .byline,
.nested .role {
  font-size: 13px;
}
.comment time {
  text-align: right;
  font-size: 12px;
  line-height: 24px;
  color: var(--muted);
}
.message {
  grid-column: 2 / -1;
  min-width: 0;
}
.message .rich-viewer {
  margin: 0;
}
.message .rich-viewer,
.message :deep(.rich-viewer .rich-body) {
  font-size: 15px;
  line-height: 1.8;
}
.excerpt {
  margin-bottom: 8px;
  padding-left: 12px;
  border-left: 3px solid var(--line);
  font-size: 13px;
}
.reply-actions {
  margin-top: 6px;
  gap: 5px 16px;
}
.reply-actions button {
  min-height: 30px;
  gap: 5px;
}
.reply-actions .vote :deep(button) {
  font-size: 13px;
  padding-inline: 5px;
}
.reply-actions .vote :deep(small) {
  font-size: 11px;
}
.reply-actions button:hover,
.fold:hover,
.quote button:hover,
.sorting button:hover,
.reply-actions button[aria-expanded='true'] {
  color: var(--accent);
}
.fold {
  margin: 12px 0 0 var(--indent);
  gap: 3px;
}
.fold[aria-expanded='true'] svg {
  transform: rotate(180deg);
}
.quote {
  min-width: 0;
  max-width: 100%;
}
.quote button {
  --face: 22px;
  text-align: left;
  max-width: 100%;
  white-space: normal;
  flex-wrap: wrap;
  gap: 5px;
}
.quote :deep(.portrait) {
  width: 22px;
  height: 22px;
  border-radius: 50%;
}
.quote .avatar,
.nested .avatar {
  font-size: 11px;
}
.load-comments {
  display: flex;
  margin: 10px auto 18px;
}
.comment.highlight {
  animation: locate 1.5s ease-out;
  border-radius: 8px;
}
@keyframes locate {
  from {
    background: var(--soft);
  }
}
@media (max-width: 620px) {
  .original {
    padding-block: 17px;
  }
  .original h1 {
    font-size: 22px;
  }
  .discussion-page {
    padding-bottom: 20px;
    --gutter: 14px;
  }
  .conversation {
    margin-top: 12px;
    --indent: 14px;
  }
  .reply-heading {
    gap: 10px;
    padding-block: 12px;
  }
  .reply-heading h2 {
    font-size: 16px;
  }
  .reply-heading small {
    font-size: 12px;
  }
  .sorting {
    gap: 10px;
  }
  .thread {
    padding-block: 16px;
  }
  .comment {
    --face: 32px;
    gap: 6px 8px;
    align-items: center;
  }
  .comment > .avatar,
  .comment > :deep(.portrait) {
    grid-row: 1;
  }
  .comment .byline {
    font-size: 14px;
    gap: 2px;
  }
  .comment .message {
    grid-column: 1 / -1;
  }
  .comment.nested {
    align-items: start;
    --face: 22px;
    padding: 12px;
    margin-top: 9px;
  }
  .nested .quote {
    flex-basis: 100%;
  }
  .comment time {
    font-size: 12px;
    line-height: 1.5;
    align-self: start;
    padding-top: 4px;
  }
  .comment .reply-actions {
    gap: 4px 10px;
  }
  .byline small {
    font-size: 12px;
  }
}
</style>
