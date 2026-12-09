<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { useAuth } from '@/composables/useAuth'
import { changePassword as changePasswordApi, fetchMyProfile, updateMyProfile } from '@/api/endpoints'
import { ApiError } from '@/api/http'

const toast = useToast()
const { session } = useAuth()
const opsUser = session('ops').value

type TabKey = 'basic' | 'security' | 'notify'
const activeTab = ref<TabKey>('basic')

const tabs: { key: TabKey; label: string }[] = [
  { key: 'basic', label: '基本资料' },
  { key: 'security', label: '安全设置' },
  { key: 'notify', label: '通知偏好' },
]

const profile = reactive({
  name: opsUser?.name ?? '',
  account: opsUser?.account ?? '',
  phone: '',
  email: '',
  department: '',
  position: '',
  office: '',
  dutyPhone: '',
  bio: '',
  lastLogin: '',
})

let profileSnapshot = { ...profile }
const loaded = ref(false)

/** 通知偏好：后端 TINYINT(1) 可能以 boolean 或 0/1 返回，统一归一为 boolean */
function toBool(value: unknown, fallback = true): boolean {
  if (typeof value === 'boolean') return value
  if (typeof value === 'number') return value !== 0
  if (value === null || value === undefined) return fallback
  return Boolean(value)
}

const notify = reactive({ sms: true, weekly: true, alarm: true })
const savingNotify = ref(false)

/** 库里是 null，输入框需要 ''；否则会显示 "null" */
const text = (value: unknown) => (value === null || value === undefined ? '' : String(value))

/** 用本人档案回填（`GET /system/me`，登录即可，不要求用户管理权限） */
async function loadProfile() {
  try {
    const me = await fetchMyProfile()
    profile.name = text(me.name)
    profile.account = text(me.account)
    profile.phone = text(me.phone)
    profile.email = text(me.email)
    profile.department = text(me.department)
    profile.position = text(me.position)
    profile.office = text(me.office)
    profile.dutyPhone = text(me.dutyPhone)
    profile.bio = text(me.bio)
    profile.lastLogin = text(me.lastLogin)
    notify.sms = toBool(me.notifySms)
    notify.weekly = toBool(me.notifyWeekly)
    notify.alarm = toBool(me.notifyAlarm)
    sessionTimeout.value = typeof me.sessionTimeout === 'number' ? me.sessionTimeout : 720
    profileSnapshot = { ...profile }
    loaded.value = true
  } catch (error) {
    toast.error(`资料加载失败：${(error as Error).message}`)
  }
}

/** 只提交三个通知开关；保存后用服务端真值覆盖本地 */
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

/** 会话超时（分钟）；number 输入框在 Vue 3 下会被自动转成 number，空值仍是 '' */
const sessionTimeout = ref<string | number>(720)
const savingTimeout = ref(false)

/** 只接受 5 ~ 43200 的整数分钟；后端签发链路对 <= 0 会静默回落 12 小时，所以前端先挡住 */
function parseTimeout(raw: string | number): number | null {
  const value = typeof raw === 'number' ? raw : Number(raw)
  if (!Number.isInteger(value) || value < 5 || value > 43200) return null
  return value
}

/** 保存会话超时；仅新签发的令牌按新值生效 */
async function saveTimeout() {
  if (savingTimeout.value) return
  const minutes = parseTimeout(sessionTimeout.value)
  if (minutes === null) {
    toast.error('会话超时需为 5 ~ 43200 之间的整数（分钟）')
    return
  }
  savingTimeout.value = true
  try {
    await updateMyProfile({ sessionTimeout: minutes })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  } finally {
    savingTimeout.value = false
  }
  await loadProfile()
  toast.success('会话超时已保存，下次登录生效')
}

onMounted(loadProfile)

/**
 * 保存个人资料。
 *
 * 走 `PATCH /system/me`：只提交白名单内的 8 个字段，
 * `role / status / plotScope` 即使被篡改也会被后端丢弃（防提权）。
 * 保存后重新拉一次 `/me`，用服务端真值覆盖本地，避免"看起来存了其实没存"。
 */
async function saveProfile() {
  if (!profile.name.trim()) {
    toast.error('姓名不能为空')
    return
  }
  if (!profile.email.trim() || !profile.email.includes('@')) {
    toast.error('请输入有效的邮箱地址')
    return
  }
  if (!profile.phone.trim()) {
    toast.error('手机号不能为空')
    return
  }
  try {
    await updateMyProfile({
      name: profile.name.trim(),
      phone: profile.phone.trim(),
      email: profile.email.trim(),
      department: profile.department.trim(),
      position: profile.position.trim(),
      office: profile.office.trim(),
      dutyPhone: profile.dutyPhone.trim(),
      bio: profile.bio.trim(),
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  await loadProfile()
  toast.success('个人资料已保存')
}

function resetProfile() {
  Object.assign(profile, profileSnapshot)
  toast.info('已恢复为上次保存的个人资料')
}

const pwdForm = reactive({ current: '', next: '', confirm: '' })
const pwdError = ref('')

async function changePassword() {
  pwdError.value = ''
  if (!pwdForm.current) {
    pwdError.value = '请输入当前登录密码'
  } else if (pwdForm.next.length < 8) {
    pwdError.value = '新密码长度不得少于 8 位'
  } else if (!/[A-Za-z]/.test(pwdForm.next) || !/\d/.test(pwdForm.next)) {
    pwdError.value = '新密码需同时包含字母与数字'
  } else if (pwdForm.next !== pwdForm.confirm) {
    pwdError.value = '两次输入的新密码不一致'
  } else if (pwdForm.next === pwdForm.current) {
    pwdError.value = '新密码不能与当前密码相同'
  }
  if (pwdError.value) {
    toast.error(pwdError.value)
    return
  }
  try {
    await changePasswordApi(pwdForm.current, pwdForm.next)
    pwdForm.current = ''
    pwdForm.next = ''
    pwdForm.confirm = ''
    toast.success('登录密码已更新，其他设备上的会话将在 5 分钟内失效')
  } catch (error) {
    pwdError.value = error instanceof ApiError ? error.message : '修改失败，请稍后重试'
    toast.error(pwdError.value)
  }
}
</script>

<template>
  <div>
    <PageHeader eyebrow="OPS ACCOUNT" title="运维个人设置" description="维护运维账号的基础资料、安全策略、API 密钥与通知偏好">
      <template #actions>
        <button class="btn btn--primary" type="button" @click="saveProfile">保存资料</button>
      </template>
    </PageHeader>

    <div class="grid grid--sidebar">
      <section class="card profile-card">
        <div class="card__body profile-card__body">
          <div class="avatar avatar--xl">{{ profile.name.slice(0, 1) }}</div>
          <b class="profile-card__name">{{ profile.name }}</b>
          <span class="profile-card__account">账号 {{ profile.account }}</span>
          <div class="row" style="justify-content: center; margin-top: 6px">
            <span class="tag tag--brand">运维</span>
            <StatusTag text="在线" tone="ok" dot />
            <span class="tag">系统全部</span>
          </div>
          <div class="kv" style="margin-top: 18px; grid-template-columns: 1fr">
            <div class="kv__item"><span>所属部门</span><b>{{ profile.department }} · {{ profile.position }}</b></div>
            <div class="kv__item"><span>办公位置</span><b>{{ profile.office }}</b></div>
            <div class="kv__item"><span>手机号</span><b>{{ profile.phone }}</b></div>
            <div class="kv__item"><span>邮箱</span><b>{{ profile.email }}</b></div>
            <div class="kv__item"><span>值班电话</span><b>{{ profile.dutyPhone }}</b></div>
            <div class="kv__item"><span>最后登录</span><b>{{ profile.lastLogin || '—' }}</b></div>
            <div class="kv__item"><span>双因素认证</span><b>未启用</b></div>
          </div>
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div class="title-group">
            <div class="card__title">账号设置</div>
          </div>
          <div class="tabs">
            <button
              v-for="tab in tabs"
              :key="tab.key"
              class="tab"
              :class="{ 'tab--active': activeTab === tab.key }"
              type="button"
              @click="activeTab = tab.key"
            >
              {{ tab.label }}
            </button>
          </div>
        </div>
        <div class="card__body">
          <template v-if="activeTab === 'basic'">
            <div class="form-grid">
              <label class="field">
                <span class="field__label">姓名</span>
                <input v-model="profile.name" class="input" />
              </label>
              <label class="field">
                <span class="field__label">登录账号</span>
                <input v-model="profile.account" class="input" disabled />
              </label>
              <label class="field">
                <span class="field__label">手机号</span>
                <input v-model="profile.phone" class="input" />
              </label>
              <label class="field">
                <span class="field__label">邮箱</span>
                <input v-model="profile.email" class="input" type="email" />
              </label>
              <label class="field">
                <span class="field__label">所属部门</span>
                <input v-model="profile.department" class="input" />
              </label>
              <label class="field">
                <span class="field__label">岗位</span>
                <input v-model="profile.position" class="input" />
              </label>
              <label class="field">
                <span class="field__label">办公位置</span>
                <input v-model="profile.office" class="input" />
              </label>
              <label class="field">
                <span class="field__label">值班电话</span>
                <input v-model="profile.dutyPhone" class="input" />
              </label>
              <label class="field span-2">
                <span class="field__label">个人简介</span>
                <textarea v-model="profile.bio" class="textarea" />
              </label>
            </div>
            <div class="form-foot">
              <button class="btn" type="button" @click="resetProfile">重置</button>
              <button class="btn btn--primary" type="button" @click="saveProfile">保存资料</button>
            </div>
          </template>

          <template v-else-if="activeTab === 'security'">
            <div class="form-grid">
              <label class="field span-2">
                <span class="field__label">当前密码</span>
                <input v-model="pwdForm.current" class="input" type="password" placeholder="请输入当前登录密码" />
              </label>
              <label class="field">
                <span class="field__label">新密码</span>
                <input v-model="pwdForm.next" class="input" type="password" placeholder="至少 8 位，含字母与数字" />
              </label>
              <label class="field">
                <span class="field__label">确认新密码</span>
                <input v-model="pwdForm.confirm" class="input" type="password" placeholder="请再次输入新密码" />
              </label>
            </div>
            <div v-if="pwdError" class="notice notice--danger" style="margin-top: 12px">
              <span>{{ pwdError }}</span>
            </div>
            <div class="form-foot" style="justify-content: flex-start">
              <button class="btn btn--primary" type="button" @click="changePassword">修改密码</button>
            </div>

            <div class="divider" />

            <div class="setting-row">
              <div>
                <b>双因素认证</b>
                <div class="setting-row__desc">需 TOTP 密钥与登录二段式挑战，当前版本未启用</div>
              </div>
              <label class="switch" title="需 TOTP 挑战码流程，当前版本未启用">
                <input type="checkbox" :checked="false" disabled />
                <span class="switch__track" />
                <span>未启用</span>
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>会话超时（分钟）</b>
                <div class="setting-row__desc">登录令牌有效期，5 ~ 43200 的整数；修改后下次登录生效</div>
              </div>
              <input
                v-model="sessionTimeout"
                class="input"
                type="number"
                min="5"
                max="43200"
                step="1"
                style="width: 120px"
              />
            </div>
            <div class="form-foot" style="justify-content: flex-start">
              <button class="btn btn--primary" type="button" :disabled="savingTimeout" @click="saveTimeout">
                {{ savingTimeout ? '保存中…' : '保存会话超时' }}
              </button>
            </div>
            <div class="notice" style="margin-top: 14px">
              <span>异地登录会通过站内消息提醒（按登录 IP 与上次成功登录比对判定）；短信通道仍未接入。</span>
            </div>
          </template>

          <template v-else>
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
            <div class="notice" style="margin-top: 14px">
              <span>仅记录偏好，暂未接入发送通道（短信 / 邮件 / 站内通知均未实现）。</span>
            </div>
            <div class="form-foot" style="justify-content: flex-start">
              <button class="btn btn--primary" type="button" :disabled="savingNotify" @click="saveNotify">
                {{ savingNotify ? '保存中…' : '保存通知偏好' }}
              </button>
            </div>
          </template>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.profile-card {
  align-self: start;
}

.profile-card__body {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-top: 24px;
}

.profile-card__name {
  margin-top: 12px;
  font-size: 18px;
  font-weight: 700;
  color: var(--ink);
}

.profile-card__account {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--muted);
  font-family: var(--font-num), monospace;
}

.profile-card .kv {
  width: 100%;
  padding-top: 16px;
  border-top: 1px solid var(--line);
}

.title-group {
  display: flex;
  align-items: center;
  gap: 12px;
}

.divider {
  height: 1px;
  margin: 20px 0 4px;
  background: var(--line);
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

.section-head {
  display: flex;
  align-items: baseline;
  gap: 9px;
  margin-bottom: 10px;
  font-size: 13px;
  color: var(--ink);
}

.section-head b {
  font-weight: 650;
}

.section-head .cell-muted {
  font-size: 11.5px;
}

.device-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.device-row {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}

.device-row__mark {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 13px;
  font-weight: 700;
  flex: 0 0 auto;
}

.device-row__text {
  flex: 1;
  min-width: 0;
}

.device-row__title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}

.device-row__meta {
  font-size: 11px;
  color: var(--muted);
}

.link-action--danger {
  color: var(--danger);
}
</style>
