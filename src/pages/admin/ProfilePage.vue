<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { useAuth } from '@/composables/useAuth'
import { changePassword as changePasswordApi, fetchMyProfile, updateMyProfile } from '@/api/endpoints'
import { ApiError } from '@/api/http'

const toast = useToast()
const { session } = useAuth()

/**
 * 管理员个人中心。
 *
 * ADMIN 没有 `users` 读取权限，不能扫用户表；本人档案统一走 `GET /system/me`
 * （登录即可）。`PATCH /me` 只接受 8 个白名单字段。
 */
const profile = reactive({
  name: '',
  account: '',
  role: '',
  phone: '',
  email: '',
  position: '',
  scope: '',
  lastLogin: '',
  createdAt: '',
})

const loading = ref(false)

/** 通知偏好：后端 TINYINT(1) 可能以 boolean 或 0/1 返回，统一归一为 boolean */
function toBool(value: unknown, fallback = true): boolean {
  if (typeof value === 'boolean') return value
  if (typeof value === 'number') return value !== 0
  if (value === null || value === undefined) return fallback
  return Boolean(value)
}

const notify = reactive({ sms: true, weekly: true, alarm: true })
const savingNotify = ref(false)

async function loadProfile() {
  loading.value = true
  try {
    const me = await fetchMyProfile()
    profile.name = me.name ?? ''
    profile.account = me.account ?? ''
    profile.role = session('admin').value?.role ?? ''
    profile.phone = me.phone ?? ''
    profile.email = me.email ?? ''
    profile.position = me.position ?? ''
    profile.scope = me.plotScope ?? ''
    profile.lastLogin = me.lastLogin ?? '—'
    profile.createdAt = me.createdAt ?? '—'
    notify.sms = toBool(me.notifySms)
    notify.weekly = toBool(me.notifyWeekly)
    notify.alarm = toBool(me.notifyAlarm)
  } catch (error) {
    toast.error(`资料加载失败：${(error as Error).message}`)
  } finally {
    loading.value = false
  }
}

/** 只提交三个通知开关；保存后用服务端真值覆盖本地，避免「看起来存了其实没存」 */
async function saveNotify() {
  if (savingNotify.value) return
  savingNotify.value = true
  try {
    await updateMyProfile({
      notifySms: notify.sms,
      notifyWeekly: notify.weekly,
      notifyAlarm: notify.alarm,
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  } finally {
    savingNotify.value = false
  }
  await loadProfile()
  toast.success('通知偏好已保存')
}

onMounted(loadProfile)

const avatarText = computed(() => profile.name.slice(0, 1) || '管')
const phoneMasked = computed(() =>
  profile.phone.length >= 11 ? `${profile.phone.slice(0, 3)}****${profile.phone.slice(7)}` : profile.phone,
)
const lastLogin = computed(() => profile.lastLogin || '—')
const createdAt = computed(() => profile.createdAt || '—')

const pwd = reactive({ old: '', next: '', confirm: '' })
const pwdError = ref('')

async function saveProfile() {
  if (!profile.name.trim()) {
    toast.error('请填写姓名')
    return
  }
  if (!/^1\d{10}$/.test(profile.phone)) {
    toast.error('请输入 11 位有效手机号')
    return
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(profile.email)) {
    toast.error('请输入有效的邮箱地址')
    return
  }
  try {
    await updateMyProfile({
      name: profile.name.trim(),
      phone: profile.phone.trim(),
      email: profile.email.trim(),
      position: profile.position.trim(),
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  await loadProfile()
  toast.success('个人资料已保存')
}

async function changePassword() {
  pwdError.value = ''
  if (!pwd.old) {
    pwdError.value = '请输入原密码'
    toast.error(pwdError.value)
    return
  }
  if (pwd.next.length < 6) {
    pwdError.value = '新密码长度不能少于 6 位'
    toast.error(pwdError.value)
    return
  }
  if (pwd.next !== pwd.confirm) {
    pwdError.value = '两次输入的新密码不一致'
    toast.error(pwdError.value)
    return
  }
  try {
    await changePasswordApi(pwd.old, pwd.next)
    pwd.old = ''
    pwd.next = ''
    pwd.confirm = ''
    toast.success('登录密码已更新，下次登录请使用新密码')
  } catch (error) {
    pwdError.value = error instanceof ApiError ? error.message : '修改失败，请稍后重试'
    toast.error(pwdError.value)
  }
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="ACCOUNT"
      title="个人信息修改"
      description="维护管理员个人资料、安全设置与消息偏好，保障账号与园区数据安全"
    >
      <template #actions>
        <button class="btn" type="button" :disabled="loading" @click="loadProfile">重新加载</button>
        <button class="btn btn--primary" type="button" @click="saveProfile">保存资料</button>
      </template>
    </PageHeader>

    <div class="grid grid--sidebar">
      <div class="stack">
        <section class="card">
          <div class="profile-hero">
            <div class="avatar avatar--xl">{{ avatarText }}</div>
            <div>
              <div style="font-size: 18px; font-weight: 700">{{ profile.name }}</div>
              <div style="font-size: 12px; color: var(--muted)">{{ profile.role }} · {{ profile.account }}</div>
              <div class="row wrap" style="gap: 6px; margin-top: 8px">
                <StatusTag text="账号启用" tone="ok" dot />
                <span class="tag tag--brand">{{ profile.scope }}</span>
              </div>
            </div>
          </div>
          <div class="card__body" style="padding-top: 8px">
            <div class="kv">
              <div class="kv__item"><span>最近登录</span><b>{{ lastLogin }}</b></div>
              <div class="kv__item"><span>账号创建</span><b>{{ createdAt }}</b></div>
              <div class="kv__item"><span>手机号</span><b>{{ phoneMasked }}</b></div>
              <div class="kv__item"><span>邮箱</span><b>{{ profile.email }}</b></div>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">账号绑定</div>
            <span class="tag tag--brand">安全等级 高</span>
          </div>
          <div class="card__body bind-list">
            <div class="bind-row">
              <div>
                <b>手机号</b>
                <span>{{ phoneMasked }}</span>
              </div>
              <StatusTag text="已绑定" tone="ok" />
            </div>
            <div class="bind-row">
              <div>
                <b>邮箱</b>
                <span>{{ profile.email }}</span>
              </div>
              <StatusTag text="已绑定" tone="ok" />
            </div>
            <div class="bind-row">
              <div>
                <b>微信</b>
                <span>用于接收告警与工单通知</span>
              </div>
              <StatusTag text="未绑定" tone="mute" />
            </div>
          </div>
        </section>

      </div>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">个人资料</div>
            <span class="tag tag--outline">管理员档案</span>
          </div>
          <div class="card__body">
            <div class="form-grid">
              <label class="field">
                <span class="field__label">姓名</span>
                <input v-model="profile.name" class="input" type="text" placeholder="请输入姓名" />
              </label>
              <label class="field">
                <span class="field__label">登录账号</span>
                <input v-model="profile.account" class="input" type="text" disabled />
              </label>
              <label class="field">
                <span class="field__label">手机号</span>
                <input v-model="profile.phone" class="input" type="tel" maxlength="11" placeholder="请输入手机号" />
              </label>
              <label class="field">
                <span class="field__label">邮箱</span>
                <input v-model="profile.email" class="input" type="email" placeholder="请输入邮箱" />
              </label>
              <label class="field">
                <span class="field__label">岗位</span>
                <input v-model="profile.position" class="input" type="text" placeholder="如 园区管理员" />
              </label>
              <label class="field">
                <span class="field__label">地块负责范围</span>
                <input :value="profile.scope" class="input" type="text" disabled />
              </label>
              <div class="field span-2">
                <span class="field__label">角色权限</span>
                <div class="notice notice--brand">
                  当前角色为{{ profile.role }}，拥有综合看板、物联网、农事、溯源、GIS、告警与报表等模块权限。
                </div>
              </div>
            </div>
            <div class="form-foot">
              <button class="btn" type="button" @click="loadProfile">取消</button>
              <button class="btn btn--primary" type="button" @click="saveProfile">保存修改</button>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">安全设置 <span class="card__sub">修改登录密码</span></div>
          </div>
          <div class="card__body">
            <div class="form-grid">
              <label class="field span-2">
                <span class="field__label">原密码</span>
                <input v-model="pwd.old" class="input" type="password" placeholder="请输入当前登录密码" autocomplete="current-password" />
              </label>
              <label class="field">
                <span class="field__label">新密码</span>
                <input v-model="pwd.next" class="input" type="password" placeholder="不少于 6 位" autocomplete="new-password" />
              </label>
              <label class="field">
                <span class="field__label">确认新密码</span>
                <input v-model="pwd.confirm" class="input" type="password" placeholder="再次输入新密码" autocomplete="new-password" />
              </label>
              <div v-if="pwdError" class="field span-2">
                <div class="notice notice--danger">{{ pwdError }}</div>
              </div>
            </div>
            <div class="form-foot">
              <button class="btn btn--primary" type="button" @click="changePassword">修改密码</button>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">消息偏好</div>
            <span class="tag tag--outline">通知开关</span>
          </div>
          <div class="card__body">
            <div class="setting-row">
              <div>
                <b>短信通知</b>
                <div class="setting-row__desc">接收短信提醒（通道暂未接入）</div>
              </div>
              <label class="switch">
                <input v-model="notify.sms" type="checkbox" />
                <span class="switch__track" />
                <span>{{ notify.sms ? '已开启' : '已关闭' }}</span>
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>周报通知</b>
                <div class="setting-row__desc">接收园区周报（通道暂未接入）</div>
              </div>
              <label class="switch">
                <input v-model="notify.weekly" type="checkbox" />
                <span class="switch__track" />
                <span>{{ notify.weekly ? '已开启' : '已关闭' }}</span>
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>告警通知</b>
                <div class="setting-row__desc">接收告警提醒（通道暂未接入）</div>
              </div>
              <label class="switch">
                <input v-model="notify.alarm" type="checkbox" />
                <span class="switch__track" />
                <span>{{ notify.alarm ? '已开启' : '已关闭' }}</span>
              </label>
            </div>
            <div class="notice" style="margin-top: 12px">
              仅记录偏好，暂未接入发送通道（短信 / 邮件 / 站内通知均未实现）。
            </div>
            <div class="form-foot">
              <button class="btn btn--primary" type="button" :disabled="savingNotify" @click="saveNotify">
                {{ savingNotify ? '保存中…' : '保存通知偏好' }}
              </button>
            </div>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.profile-hero {
  display: flex;
  align-items: center;
  gap: 15px;
  padding: 18px;
  border-bottom: 1px solid var(--line);
  background: linear-gradient(160deg, var(--brand-softer), #fff 78%);
  border-radius: 14px 14px 0 0;
}

.bind-list,
.device-list,
.pref-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.bind-row,
.device-row,
.pref-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 0;
  border-bottom: 1px dashed var(--line);
}

.bind-row:last-child,
.device-row:last-child,
.pref-row:last-child {
  border-bottom: 0;
}

.bind-row b,
.pref-row b {
  display: block;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}

.bind-row span,
.pref-row span {
  display: block;
  margin-top: 1px;
  font-size: 11px;
  color: var(--muted);
}

.device-row__body {
  min-width: 0;
}

.device-row__name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}

.device-row__meta {
  margin-top: 2px;
  font-size: 10.5px;
  color: var(--faint);
}

.profile-hero + .card__body {
  padding-top: 12px;
}

.setting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 0;
  border-bottom: 1px dashed var(--line);
}

.setting-row:last-of-type {
  border-bottom: 0;
}

.setting-row b {
  display: block;
  font-size: 12.5px;
  color: var(--ink);
}

.setting-row__desc {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--muted);
}
</style>
