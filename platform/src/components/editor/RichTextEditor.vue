<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { EditorContent, useEditor } from '@tiptap/vue-3'
import { Selection } from '@tiptap/pm/state'
import StarterKit from '@tiptap/starter-kit'
import { Image } from '@tiptap/extension-image'
import { TableKit } from '@tiptap/extension-table'
import {
  Bold,
  Italic,
  Underline,
  Strikethrough,
  Heading2,
  Heading3,
  List,
  ListOrdered,
  Quote,
  CodeXml,
  Link2,
  Unlink,
  Table2,
  Undo2,
  Redo2,
  ImagePlus,
  Smile,
  Paperclip,
  Maximize2,
  Minimize2,
  Check,
  X,
  Ellipsis,
  Eye,
  PencilLine,
} from 'lucide-vue-next'
import { allowedLink, cleanHtml, plainText } from './sanitize'
import { imageAccept, attachmentAccept, imageId, loadImage, upload } from './files'
import Attachment from './Attachment.vue'
import RichTextViewer from './RichTextViewer.vue'
import './rich.css'

const props = defineProps({
  label: String,
  limit: Number,
  compact: Boolean,
  comment: Boolean,
  placeholder: String,
  autofocus: Boolean,
})
const value = defineModel({ type: String, default: '' })
const attachments = defineModel('attachments', { type: Array })
const emit = defineEmits(['uploading'])
const length = computed(() => plainText(value.value).length)
const error = ref('')
const expanded = ref(false)
const more = ref(false)
const showEmoji = ref(false)
const preview = ref(false)
function togglePreview() {
  showEmoji.value = false
  link.value = null
  preview.value = !preview.value
  if (!preview.value) nextTick(() => editor.value?.commands.focus())
}
const emoji = ['😀', '😄', '😂', '🥲', '🤔', '👍', '👏', '🙏', '🎉', '❤️', '🚀', '✅']
function insertEmoji(symbol) {
  editor.value.chain().focus().insertContent(symbol).run()
  showEmoji.value = false
}
const link = ref(null)
const linkInput = ref()
const picture = ref()
const file = ref()
const sending = ref(false)
const controller = new AbortController()

// Serialized HTML contains the file reference, while the editable DOM uses a disposable blob.
const UploadedImage = Image.extend({
  addInputRules() {
    return []
  },
  addNodeView() {
    return ({ node }) => {
      const dom = document.createElement('img')
      dom.alt = node.attrs.alt || '插图'
      const destroy = loadImage(dom, imageId(node.attrs.src))
      return { dom, destroy }
    }
  },
})

const editor = useEditor({
  content: cleanHtml(value.value),
  autofocus: props.autofocus ? 'end' : false,
  extensions: [
    StarterKit.configure({
      link: { openOnClick: false, autolink: false, linkOnPaste: false, isAllowedUri: allowedLink },
    }),
    TableKit,
    UploadedImage,
  ],
  editorProps: {
    attributes: {
      class: 'rich-body',
      'aria-label': props.label,
      'aria-multiline': 'true',
      role: 'textbox',
      'aria-required': 'true',
    },
    transformPastedHTML: cleanHtml,
    handlePaste: (_, event) => transferFiles(event.clipboardData),
    handleDrop: (_, event, __, moved) => !moved && transferFiles(event.dataTransfer),
  },
  onUpdate({ editor }) {
    value.value = editor.getHTML()
  },
})
watch(value, (html) => {
  if (editor.value && html !== editor.value.getHTML()) {
    editor.value.commands.setContent(cleanHtml(html), { emitUpdate: false })
    error.value = ''
    preview.value = false
    link.value = null
    showEmoji.value = false
  }
})
onBeforeUnmount(() => {
  controller.abort()
  if (sending.value) emit('uploading', false)
})

const primary = [
  ['加粗', Bold, 'bold', 'toggleBold'],
  ['斜体', Italic, 'italic', 'toggleItalic'],
  ['无序列表', List, 'bulletList', 'toggleBulletList'],
  ['有序列表', ListOrdered, 'orderedList', 'toggleOrderedList'],
]
const extra = [
  ['下划线', Underline, 'underline', 'toggleUnderline'],
  ['删除线', Strikethrough, 'strike', 'toggleStrike'],
  ['引用', Quote, 'blockquote', 'toggleBlockquote'],
  ['代码块', CodeXml, 'codeBlock', 'toggleCodeBlock'],
  ...(!props.compact
    ? [
        ['段落样式 H2', Heading2, 'heading', 'toggleHeading', { level: 2 }],
        ['段落样式 H3', Heading3, 'heading', 'toggleHeading', { level: 3 }],
      ]
    : []),
]
function format(command, options) {
  editor.value.chain().focus()[command](options).run()
}

async function editLink() {
  if (link.value !== null) return closeLink()
  link.value = editor.value.getAttributes('link').href || ''
  await nextTick()
  linkInput.value?.focus()
}
function closeLink() {
  error.value = ''
  link.value = null
  editor.value.commands.focus()
}
function saveLink(remove = false) {
  const href = link.value.trim()
  if (!remove && !allowedLink(href)) {
    error.value = '请输入以 http:// 或 https:// 开头的有效链接'
    return
  }
  const ed = editor.value
  const chain = ed.chain().focus().extendMarkRange('link')
  if (remove) chain.unsetLink()
  else if (ed.state.selection.empty && !ed.isActive('link')) {
    chain.insertContent({ type: 'text', text: href, marks: [{ type: 'link', attrs: { href } }] })
  } else chain.setLink({ href })
  chain.run()
  closeLink()
}

function transferFiles(transfer) {
  if (!transfer?.files.length) return false
  sendFiles([...transfer.files])
  return true
}
function picked(event, asPicture) {
  const files = [...event.target.files]
  event.target.value = ''
  sendFiles(files, asPicture)
}
async function sendFiles(files, asPicture) {
  if (!files.length || sending.value) return
  error.value = ''
  let count = attachments.value?.length || 0
  editor.value.state.doc.descendants((node) => {
    if (node.type.name === 'image') count++
  })
  if (count + files.length > 10) {
    error.value = '每条内容最多包含 10 个文件（含图片）'
    return
  }
  sending.value = true
  emit('uploading', true)
  try {
    for (const f of files) {
      const image = asPicture ?? f.type.startsWith('image/')
      if (!image && !attachments.value) throw Error('此处仅支持粘贴或拖入图片')
      const meta = await upload(f, image, controller.signal)
      if (controller.signal.aborted) return
      if (image) {
        // Insert after any selection so an asynchronous upload cannot replace freshly typed text.
        const ed = editor.value
        const inserted = ed
          .chain()
          .focus()
          .insertContentAt(ed.state.selection.to, {
            type: 'image',
            attrs: { src: '/community-file/' + meta.id, alt: meta.name },
          })
          .run()
        if (!inserted) throw Error('请将光标移至正文段落后重试')
        const { selection, tr } = ed.state
        if (selection.node?.type.name === 'image') {
          const next = Selection.findFrom(selection.$to, 1, true)
          if (next) ed.view.dispatch(tr.setSelection(next).scrollIntoView())
        }
      } else attachments.value = [...attachments.value, meta.id]
    }
  } catch (e) {
    error.value = e instanceof TypeError ? '上传失败，请检查网络后重试' : e.message
  } finally {
    sending.value = false
    if (!controller.signal.aborted) emit('uploading', false)
  }
}
</script>

<template>
  <div
    class="rich-editor"
    :class="{ compact, expanded, 'comment-editor': comment, preview }"
    @focusout="showEmoji && !$event.currentTarget.contains($event.relatedTarget) && (showEmoji = false)"
    @keydown.esc="expanded && ($event.preventDefault(), (expanded = false))"
  >
    <div class="edit-panel">
      <div class="tools" v-if="editor" role="group" aria-label="文本格式" @mousedown.prevent>
        <button
          type="button"
          v-for="[label, icon, mark, command] in primary"
          :key="mark"
          :aria-label="label"
          :title="label"
          :aria-pressed="editor.isActive(mark)"
          @click="format(command)"
        >
          <component :is="icon" />
        </button>
        <button
          type="button"
          title="链接"
          aria-label="链接"
          :aria-pressed="editor.isActive('link') || link !== null"
          @click="editLink"
        >
          <Link2 />
        </button>
        <i />
        <button
          type="button"
          title="插入图片（最多 5 MB）"
          aria-label="插入图片"
          :disabled="sending"
          @click="picture.click()"
        >
          <ImagePlus /><span>图片</span>
        </button>
        <button
          v-if="attachments"
          type="button"
          title="上传附件（最多 20 MB）"
          aria-label="上传附件"
          :disabled="sending"
          @click="file.click()"
        >
          <Paperclip /><span>附件</span>
        </button>
        <button
          v-if="comment"
          type="button"
          aria-label="插入表情"
          title="插入表情"
          :aria-expanded="showEmoji"
          @click="showEmoji = !showEmoji"
        >
          <Smile />
        </button>
        <button
          class="more-tools"
          type="button"
          title="更多格式"
          aria-label="更多格式"
          :aria-expanded="more"
          @click="more = !more"
        >
          <Ellipsis />
        </button>
        <button
          v-if="comment"
          type="button"
          class="preview-toggle"
          :title="preview ? '继续编辑' : '预览评论'"
          :aria-label="preview ? '继续编辑' : '预览评论'"
          :aria-pressed="preview"
          @click="togglePreview"
        >
          <PencilLine v-if="preview" /><Eye v-else />
        </button>
        <button
          v-if="!compact"
          class="expand"
          type="button"
          :aria-label="expanded ? '退出全屏' : '全屏编辑'"
          :title="expanded ? '退出全屏' : '全屏编辑'"
          @click="expanded = !expanded"
        >
          <Minimize2 v-if="expanded" /><Maximize2 v-else />
        </button>
        <div class="second formats" v-if="more || comment" :class="{ open: more }">
          <button
            type="button"
            v-for="[label, icon, mark, command, options] in extra"
            :key="label"
            :aria-label="label"
            :title="label"
            :aria-pressed="editor.isActive(mark, options)"
            @click="format(command, options)"
          >
            <component :is="icon" />
          </button>
          <button
            v-if="!compact"
            type="button"
            title="插入表格"
            aria-label="插入表格"
            @click="format('insertTable', { rows: 3, cols: 3, withHeaderRow: true })"
          >
            <Table2 />
          </button>
          <i />
          <button type="button" title="撤销" aria-label="撤销" :disabled="!editor.can().undo()" @click="format('undo')">
            <Undo2 />
          </button>
          <button type="button" title="重做" aria-label="重做" :disabled="!editor.can().redo()" @click="format('redo')">
            <Redo2 />
          </button>
        </div>
        <div class="second" v-if="editor.isActive('table')">
          <button type="button" @click="format('addRowAfter')">加行</button>
          <button type="button" @click="format('addColumnAfter')">加列</button>
          <button type="button" @click="format('deleteRow')">删行</button>
          <button type="button" @click="format('deleteColumn')">删列</button>
          <button type="button" @click="format('deleteTable')">删除表格</button>
        </div>
      </div>
      <div class="link-row" v-if="link !== null">
        <input
          ref="linkInput"
          v-model="link"
          aria-label="链接地址"
          placeholder="https://"
          @keydown.enter.prevent="saveLink()"
          @keydown.esc.stop.prevent="closeLink"
        />
        <button type="button" aria-label="确认链接" @click="saveLink()"><Check /></button>
        <button v-if="editor.isActive('link')" type="button" aria-label="移除链接" @click="saveLink(true)">
          <Unlink />
        </button>
        <button type="button" aria-label="取消链接" @click="closeLink"><X /></button>
      </div>
      <input
        type="file"
        hidden
        multiple
        ref="picture"
        aria-label="插入图片"
        :accept="imageAccept"
        @change="picked($event, true)"
      />
      <input
        type="file"
        v-if="attachments"
        hidden
        multiple
        ref="file"
        aria-label="上传附件"
        :accept="attachmentAccept"
        @change="picked($event, false)"
      />
      <div v-if="showEmoji" class="emoji" role="group" aria-label="表情">
        <button type="button" v-for="symbol in emoji" :key="symbol" @click="insertEmoji(symbol)">{{ symbol }}</button>
      </div>
      <RichTextViewer v-if="preview" class="canvas comment-preview" :html="value" :text="placeholder" />
      <EditorContent
        v-show="!preview"
        class="canvas"
        :editor="editor"
        :data-hint="comment && (!value || value === '<p></p>') ? placeholder : undefined"
      />
      <div class="status">
        <span v-if="sending" role="status">正在上传…</span>
        <span v-else-if="error" class="danger" role="alert">{{ error }}</span>
        <span v-else-if="!comment">支持粘贴截图</span>
        <span v-else></span>
        <span :class="{ danger: length > limit }">{{ length }} / {{ limit }}</span>
      </div>
    </div>
    <Attachment
      v-for="id in attachments"
      :key="id"
      :id="id"
      editable
      @remove="attachments = attachments.filter((item) => item !== id)"
    />
  </div>
</template>
<style scoped>
.rich-editor {
  min-width: 0;
  max-width: 100%;
  font-weight: 400;
  container-type: inline-size;
}
.edit-panel {
  border: 1px solid #d9e3e3;
  border-radius: 10px;
  overflow: hidden;
  background: white;
}
.edit-panel:focus-within {
  border-color: var(--accent);
  box-shadow: 0 0 0 2px var(--soft);
}
.tools,
.second,
.link-row,
.status {
  display: flex;
  align-items: center;
  gap: 3px;
}
.tools,
.link-row {
  padding: 6px 8px;
  background: #f6f9f9;
  border-bottom: 1px solid var(--line);
  flex-wrap: wrap;
}
.second {
  flex-wrap: wrap;
  flex-basis: 100%;
  border-top: 1px solid var(--line);
  padding-top: 4px;
  margin-top: 2px;
}
.tools button,
.link-row button {
  font-size: 13px;
  gap: 3px;
  padding: 0 6px;
  min-width: 30px;
  min-height: 30px;
  border-radius: 6px;
  color: #486165;
}
.tools button:hover,
.tools button[aria-pressed='true'],
.tools button[aria-expanded='true'] {
  background: var(--soft);
  color: var(--accent);
}
.tools button:disabled {
  opacity: 0.45;
  cursor: default;
}
.tools i {
  height: 16px;
  width: 1px;
  margin: 0 3px;
  background: #d8e2e2;
}
.tools svg {
  width: 16px;
  height: 16px;
}
.tools .expand {
  margin-left: auto;
}
.link-row input {
  padding: 6px;
  flex: 1;
}
.canvas {
  overflow: auto;
  max-height: 40dvh;
}
.canvas :deep(.rich-body) {
  padding: 12px;
  outline: none;
  min-height: 140px;
  white-space: pre-wrap;
}
.compact .canvas :deep(.rich-body) {
  min-height: 80px;
}
.status {
  justify-content: space-between;
  color: var(--muted);
  font-size: 12px;
  padding: 5px 12px;
  gap: 12px;
  overflow-wrap: anywhere;
}
.status span:last-child {
  white-space: nowrap;
}
.expanded {
  position: fixed;
  inset: 0;
  z-index: 4;
  background: white;
  overflow: auto;
  padding: 12px max(12px, calc((100vw - 960px) / 2));
}
.expanded .edit-panel {
  display: flex;
  flex-direction: column;
  height: calc(100dvh - 24px);
}
.expanded .canvas {
  flex: 1;
  max-height: none;
}
.expanded .canvas :deep(.rich-body) {
  height: auto;
  min-height: 100%;
}
@container (max-width:440px) {
  .tools button span,
  .tools i {
    display: none;
  }
  .tools {
    gap: 1px;
    padding: 5px 3px;
  }
  .tools button {
    min-width: 27px;
    padding: 0 4px;
  }
}
.comment-editor .tools button span {
  display: none;
}
.comment-editor .canvas {
  position: relative;
}
.comment-editor .canvas[data-hint]::before {
  content: attr(data-hint);
  position: absolute;
  top: 14px;
  left: 16px;
  right: 12px;
  color: #708387;
  white-space: pre-line;
  pointer-events: none;
  font-size: 14px;
  line-height: 1.85;
}
.comment-editor:not(.expanded) .canvas:not(.comment-preview) :deep(.rich-body),
.comment-preview {
  min-height: 124px;
  padding: 14px 16px;
}
.comment-preview {
  margin: 0;
  white-space: pre-line;
}
.comment-editor .comment-preview :deep(.rich-body) {
  padding: 0;
  min-height: auto;
}
.comment-editor .preview-toggle {
  margin-left: auto;
  order: 2;
}
.comment-editor .expand {
  margin-left: 0;
  order: 3;
}
.comment-editor .second {
  order: 4;
}
.comment-editor .formats:not(.open) {
  display: none;
}
.comment-editor.preview .tools > :not(.preview-toggle, .expand) {
  display: none;
}
.comment-editor .tools .formats button {
  flex-shrink: 0;
}
@container (min-width: 690px) {
  .comment-editor .tools .formats {
    display: contents;
  }
  .comment-editor .more-tools {
    display: none;
  }
  .comment-editor .tools .formats > * {
    order: 1;
  }
}
@container (max-width: 385px) {
  .comment-editor .tools {
    column-gap: 0;
  }
  .comment-editor .tools button {
    padding: 0 3px;
    min-width: 25px;
  }
  .comment-editor .canvas[data-hint]::before {
    left: 12px;
    font-size: 13px;
    line-height: 1.65;
  }
  .comment-editor:not(.expanded) .canvas:not(.comment-preview) :deep(.rich-body) {
    padding-inline: 12px;
    min-height: 136px;
  }
}
.emoji {
  display: flex;
  flex-wrap: wrap;
  gap: 2px;
  padding: 5px;
  border-bottom: 1px solid var(--line);
}
.emoji button {
  width: 32px;
  height: 32px;
  font-size: 18px;
  border-radius: 6px;
}
.emoji button:hover {
  background: var(--soft);
}
</style>
