<script setup>
import { computed, ref, nextTick } from 'vue'
import BasicProfile from './BasicProfile.vue'
import {
  data,
  online,
  blocked,
  admin,
  staff,
  can,
  load,
  logout,
  show,
  go,
  toast,
  request,
  section,
  save,
} from './store'
import { list } from './feedback'
const p = computed(() => data.value.profile || {})
const followOptions = computed(() =>
  Object.entries({ primary_color: '主色', columns: '列数', hero_text: '首页标题' }).filter(([key]) =>
    Object.hasOwn(data.value.overrides || {}, key),
  ),
)
const [mode, token] = section.value.split('/')
const recovery = ['forgot', 'reset', 'bind'].includes(mode)
const justLogin = () => {
  go('home')
  show('login')
}
const forms = ref({
  login: { login: p.value.login_name },
  password: {},
  email: {},
  reset: {},
  forgot: {},
  bind: {},
})
const security = ref()
async function changeMail() {
  security.value.open = true
  await nextTick()
  security.value.querySelector('[type=email]')?.focus()
}
const pending = ref(false),
  message = ref('')
const heading = {
  login: '社区登录名',
  password: '修改密码',
  email: '绑定或更换邮箱',
  reset: '设置新密码',
  forgot: '忘记密码',
  bind: '验证邮箱',
}
async function submit(action) {
  if (pending.value) return
  pending.value = true
  const f = forms.value[action]
  const path = {
    email: 'email/request',
    bind: 'email/bind',
    forgot: 'public/mail/request',
    reset: 'public/mail/reset',
  }[action]
  try {
    await request('community/' + (path || 'profile/' + action), path ? { ...f, token, admin } : f)
    if (['reset', 'password', 'login'].includes(action)) {
      await logout()
      justLogin()
      toast('修改成功，请重新登录')
    } else if (['forgot', 'email'].includes(action)) {
      message.value =
        action === 'forgot'
          ? '如已绑定邮箱，请查收重置链接。未绑定请联系平台支持。'
          : '请在 15 分钟内打开邮件链接完成验证。'
      f.password = ''
      toast(message.value)
    } else {
      await load()

      if (action === 'bind') go('profile')
      toast('已保存')
    }
  } catch (e) {
    toast(e.message)
  } finally {
    pending.value = false
  }
}
</script>
<template>
  <section class="settings">
    <div v-if="admin || recovery" class="section-title">
      <h1>{{ recovery ? heading[mode] : '个人设置' }}</h1>
      <button @click="go('home')">返回首页</button>
    </div>
    <div v-if="!online && !['forgot', 'reset'].includes(mode)" class="panel fields">
      <button class="primary" @click="show('login')">请先登录</button>
    </div>
    <div v-else-if="blocked" class="panel fields">
      <h2>{{ data.name }}</h2>
      <small>登录名 {{ p.login_name }}</small>
      <small>已验证邮箱 · {{ p.email || '未绑定' }}</small>
    </div>
    <template v-else>
      <div class="panel fields" v-if="admin && !recovery">
        <h2>{{ data.name }} · {{ can('users:manage') ? '社区管理员' : staff ? '后台人员' : '社区成员' }}</h2>
        <small>编号 {{ p.id }} · 登录名 {{ p.login_name }}</small>
        <div class="actions">
          <button v-if="can('activities:view')" @click="go('activities')">测试活动</button>
          <button v-if="can('issues:view')" @click="list()">反馈管理</button>
          <button v-if="can('users:view')" @click="go('users')">用户管理</button>
        </div>
      </div>
      <BasicProfile v-if="!recovery" @email="changeMail" />
      <div v-if="!admin && followOptions.length" class="actions">
        <button
          v-for="[key, label] in followOptions"
          :key="key"
          class="outline"
          @click="save('follow/' + key, {}, 'POST', label + '已跟随站点')"
        >
          {{ label }}跟随站点
        </button>
      </div>
      <details ref="security" :open="recovery" class="account-settings">
        <summary v-if="!recovery">账号安全 · 登录名、密码与邮箱</summary>
        <div class="settings-grid">
          <form
            v-for="k in recovery ? [mode] : ['email', 'login', 'password']"
            :key="k"
            class="panel fields"
            @submit.prevent="submit(k)"
          >
            <h2 v-if="!recovery">{{ heading[k] }}</h2>
            <template v-if="k === 'login'"
              ><label
                >新登录名<input v-model.trim="forms.login.login" required maxlength="48" autocomplete="username"
              /></label>
              <small>修改后旧登录名将停用，需重新登录。帖子与报名仍归你所有。</small></template
            >
            <template v-if="k === 'email'"
              ><small>已验证邮箱 · {{ p.email || '未绑定' }}</small
              ><label>新邮箱<input v-model.trim="forms.email.account" required type="email" /></label
              ><small v-if="!data.mailReady">邮件服务尚未配置，请联系平台支持。</small></template
            >
            <label v-if="k === 'forgot'"
              >社区登录名或已验证邮箱<input v-model.trim="forms.forgot.account" required
            /></label>
            <p v-if="k === 'bind'">为当前账号 {{ p.login_name }} 验证此邮箱。</p>
            <label v-if="['login', 'password', 'email'].includes(k)"
              >当前密码<input type="password" autocomplete="current-password" v-model="forms[k].password" required
            /></label>
            <template v-if="['reset', 'password'].includes(k)"
              ><label
                >新密码<input
                  type="password"
                  autocomplete="new-password"
                  minlength="8"
                  maxlength="64"
                  required
                  placeholder="8 至 64 位，包含字母和数字"
                  v-model="forms[k].next"
              /></label>
              <label
                >确认新密码<input
                  type="password"
                  autocomplete="new-password"
                  required
                  v-model="forms[k].confirm" /></label
            ></template>
            <small v-if="message && ['forgot', 'email'].includes(k)">{{ message }}</small>
            <button class="primary" :disabled="pending">
              {{
                {
                  login: '更换登录名',
                  email: '发送验证邮件',
                  forgot: '发送重置链接',
                  bind: '确认绑定',
                  reset: '重置密码',
                }[k] || '修改密码'
              }}
            </button>
            <button type="button" v-if="recovery" @click="justLogin">返回登录</button>
          </form>
        </div>
      </details></template
    >
  </section>
</template>
<style>
.account-settings summary {
  cursor: pointer;
  margin: 22px 0 14px;
  font-weight: 600;
  color: var(--accent);
}
.settings {
  max-width: 980px;
  margin: auto;
  padding-block: 28px;
}
.settings-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 350px), 1fr));
  gap: 18px;
  margin-top: 18px;
}
.settings-grid form:only-child {
  width: min(100%, 480px);
  margin: auto;
}
.settings .fields {
  align-content: start;
  min-width: 0;
}
.settings .fields label {
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
}
.settings .fields input {
  min-width: 0;
  width: 100%;
}
.settings .actions {
  flex-wrap: wrap;
}
.mine-page .settings {
  padding: 0;
  max-width: none;
}
.mine-page .settings-grid {
  margin-top: 0;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.mine-page .settings form > .primary {
  margin-top: auto;
}
.mine-page .settings h2 {
  font-size: 17px;
}
@media (max-width: 790px) {
  .mine-page .settings-grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 14px;
  }
  .mine-page .settings .fields {
    padding: 18px;
  }
}
</style>
