<script setup>
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { PencilLine, Mail } from 'lucide-vue-next'
import { data, admin, load, request, toast, profileDirty, leaveProfile } from './store'
import UserAvatar from './UserAvatar.vue'
import PictureField from './PictureField.vue'
import Honors from './Honors.vue'
const emit = defineEmits(['email'])
const p = computed(() => data.value.profile)
const draft = ref(),
  busy = ref(false),
  error = ref(''),
  nameField = ref(),
  editButton = ref()
const fields = (value) => [
  ...new Set(
    (value || '')
      .split(/[,，]/)
      .map((x) => x.trim())
      .filter(Boolean),
  ),
]
let initial = ''
watch(draft, (value) => (profileDirty.value = !!value && JSON.stringify(value) !== initial), {
  deep: true,
  flush: 'sync',
})
function beforeLeave(e) {
  if (profileDirty.value) {
    e.preventDefault()
    e.returnValue = ''
  }
}
window.addEventListener('beforeunload', beforeLeave)
onUnmounted(() => {
  profileDirty.value = false
  window.removeEventListener('beforeunload', beforeLeave)
})
function edit() {
  const { realname, bio, expertise, profession, city, profile_revision } = p.value
  const form = {
    name: realname,
    bio: bio || '',
    expertise: expertise || '',
    profession: profession || '',
    city: city || '',
    revision: profile_revision,
  }
  initial = JSON.stringify(form)
  draft.value = form
  error.value = ''
  nextTick(() => nameField.value?.focus())
}
function cancel() {
  draft.value = null
  error.value = ''
  nextTick(() => editButton.value?.focus())
}
function email() {
  if (!leaveProfile()) return
  draft.value = null
  emit('email')
}
async function save() {
  if (busy.value) return
  const f = draft.value
  if (!f.name.trim()) {
    error.value = '请填写展示名'
    nameField.value.focus()
    return
  }
  const tags = fields(f.expertise)
  if (tags.length > 5 || tags.some((x) => x.length > 20)) {
    error.value = '专业领域最多 5 项，每项最多 20 字'
    return
  }
  busy.value = true
  try {
    await request('community/profile/display', { ...f, name: f.name.trim(), expertise: tags.join('，') })
    await load()
    cancel()
    toast('个人资料已更新')
  } catch (e) {
    error.value = e.status === 409 ? '资料已在其他页面修改，请保留需要的内容并刷新后再编辑。' : e.message
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="profile-layout" :class="{ single: admin }">
    <article class="panel basic">
      <div class="profile-row">
        <UserAvatar :name="p.realname" :version="p.avatar" />
        <div class="identity-text">
          <h2>{{ p.realname }}</h2>
          <small>{{ admin ? '后台人员' : '社区成员' }} · {{ p.login_name }}</small>
        </div>
        <button ref="editButton" class="primary" v-if="!draft && !p.muted_until" @click="edit">
          <PencilLine />编辑资料
        </button>
      </div>
      <p v-if="p.muted_until">禁言期间暂时无法编辑资料。</p>
      <dl v-if="!draft">
        <div class="wide">
          <dt>详细介绍</dt>
          <dd class="bio">{{ p.bio || '未填写' }}</dd>
        </div>
        <div class="wide">
          <dt>专业领域</dt>
          <dd>
            <span class="tag" v-for="v in fields(p.expertise)" :key="v">{{ v }}</span
            >{{ p.expertise ? '' : '未填写' }}
          </dd>
        </div>
        <div>
          <dt>职业身份</dt>
          <dd>{{ p.profession || '未填写' }}</dd>
        </div>
        <div>
          <dt>所在城市</dt>
          <dd>{{ p.city || '未填写' }}</dd>
        </div>
      </dl>
      <form v-else class="fields" @submit.prevent="save" :inert="busy">
        <label>展示名<input ref="nameField" required v-model="draft.name" maxlength="32" /></label>
        <PictureField v-model="draft.picture" label="头像" :version="p.avatar" />
        <label
          >详细介绍<textarea
            v-model="draft.bio"
            rows="4"
            maxlength="500"
            placeholder="介绍你的经历、专长和感兴趣的话题"
          ></textarea
          ><small>{{ draft.bio.length }} / 500</small></label
        >
        <label>专业领域<input v-model="draft.expertise" placeholder="用逗号分隔，最多 5 项，每项最多 20 字" /></label>
        <label>职业身份<input v-model.trim="draft.profession" maxlength="40" placeholder="例如 测试工程师" /></label>
        <label>所在城市<input v-model.trim="draft.city" maxlength="40" placeholder="例如 广州" /></label>
        <p role="alert" v-if="error">{{ error }}</p>
        <div class="actions">
          <button type="button" @click="cancel">取消</button
          ><button class="primary" :disabled="busy">{{ busy ? '保存中…' : '保存修改' }}</button>
        </div>
      </form>
      <div class="mail">
        <small>邮箱 · 仅自己可见</small>
        <div class="profile-row">
          <Mail :size="17" /><span class="identity-text">{{ p.email || '未绑定' }}</span
          ><span v-if="p.email" class="tag">已验证</span>
          <button :disabled="busy" @click="email">{{ p.email ? '更换邮箱' : '绑定邮箱' }}</button>
        </div>
      </div>
    </article>
    <Honors v-if="!admin" summary />
  </div>
</template>
<style scoped>
.profile-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(280px, 30%);
  gap: 20px;
  align-items: start;
}
.profile-layout.single {
  grid-template-columns: minmax(0, 1fr);
}
.basic {
  padding: 26px;
  min-width: 0;
  --avatar-size: 72px;
  overflow-wrap: anywhere;
}
.profile-row {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.identity-text {
  flex: 1;
  min-width: 86px;
}
.basic .identity-text h2 {
  font-size: 22px;
}
.basic dl,
.basic form,
.mail {
  border-top: 1px solid var(--line);
  padding-top: 20px;
  margin: 22px 0 0;
}
.basic dl {
  display: grid;
  gap: 20px;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.basic dt {
  color: var(--muted);
  font-size: 14px;
}
.basic dd {
  margin: 6px 0 0;
}
.basic .tag {
  white-space: normal;
  margin: 0 6px 4px 0;
}
.basic .wide {
  grid-column: 1/-1;
}
.bio {
  white-space: pre-wrap;
}
.basic form {
  padding-inline: 0;
  display: grid;
  gap: 14px;
}
.basic textarea {
  width: 100%;
  resize: vertical;
}
.basic [role='alert'] {
  color: #ad3824;
}
.mail .profile-row {
  margin-top: 6px;
  gap: 8px;
}
@media (max-width: 820px) {
  .profile-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .basic {
    padding: 18px;
    --avatar-size: 52px;
  }
  .profile-row {
    gap: 9px;
  }
  .basic .identity-text h2 {
    font-size: 19px;
  }
}
@media (max-width: 480px) {
  .basic dl {
    grid-template-columns: 1fr;
  }
}
</style>
