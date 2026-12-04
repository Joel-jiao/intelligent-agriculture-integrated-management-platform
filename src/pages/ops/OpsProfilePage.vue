<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { useAuth } from '@/composables/useAuth'
import { opApiKeys as apiKeysSeed, opSessions as devicesSeed, cloneRows } from '@/api/store'
import {
  changePassword as changePasswordApi,
  createApiKey,
  fetchMyProfile,
  revokeApiKey,
  updateMyProfile,
} from '@/api/endpoints'
import { ApiError } from '@/api/http'

const toast = useToast()
const { session } = useAuth()
const opsUser = session('ops').value

type TabKey = 'basic' | 'security' | 'keys' | 'notify'
const activeTab = ref<TabKey>('basic')

const tabs: { key: TabKey; label: string }[] = [
  { key: 'basic', label: '基本资料' },
  { key: 'security', label: '安全设置' },
  { key: 'keys', label: '密钥与设备' },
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
    sessionTimeout.value = String(me.sessionTimeout ?? 720)
    notify.alarm = me.notifyAlarm ?? true
    notify.weekly = me.notifyWeekly ?? false
    notify.sms = me.notifySms ?? true
    profileSnapshot = { ...profile }
    loaded.value = true
  } catch (error) {
    toast.error(`资料加载失败：${(error as Error).message}`)
  }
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
/**
 * 双因素认证**未启用**：真正实现需要 TOTP 密钥、登录二段式挑战与恢复码，
 * 属于独立安全专项。这里不做"存了开关但登录不校验"的假功能。
 */
const twoFactorSupported = false
const loginGuard = ref(true)
const sessionTimeout = ref('720')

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

/** 会话超时真的生效：后端按该值签发令牌有效期，下次登录开始适用 */
async function saveSession() {
  const minutes = Number(sessionTimeout.value)
  if (!Number.isFinite(minutes) || minutes < 5) {
    toast.error('会话超时时间需不小于 5 分钟')
    return
  }
  try {
    await updateMyProfile({ sessionTimeout: minutes })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  toast.success(`已保存，下次登录后令牌有效期按 ${minutes} 分钟生效（当前会话不受影响）`)
}

interface ApiKey {
  id: string
  name: string
  key: string
  scope: string
  createdAt: string
}

/**
 * API 密钥。
 *
 * 之前密钥是前端随机拼接、只存在内存里。现在由服务端随机生成并落库，
 * 列表里默认只显示掩码（完整值只在创建成功那一刻可见，符合"密钥只展示一次"的惯例）。
 */
const apiKeys = ref<ApiKey[]>([])
watch(
  () => (apiKeysSeed as unknown[]).length,
  () => {
    apiKeys.value = cloneRows<ApiKey>(apiKeysSeed)
  },
  { immediate: true },
)

const maskKey = (key: string) => (key.length <= 10 ? key : `${key.slice(0, 6)}****${key.slice(-4)}`)

const keyOpen = ref(false)
const keySubmitting = ref(false)
const keyForm = reactive({ name: '', scope: '只读' })
const scopeOptions = ['只读', '读写', '仅上报']

function openKeyCreate() {
  keyForm.name = ''
  keyForm.scope = '只读'
  keyOpen.value = true
}

async function createKey() {
  if (keySubmitting.value) return
  if (!keyForm.name.trim()) {
    toast.error('请填写密钥名称')
    return
  }
  keySubmitting.value = true
  try {
    const created = await createApiKey({ name: keyForm.name.trim(), scope: keyForm.scope })
    apiKeys.value.unshift({
      id: created.id,
      name: created.name,
      key: created.key,
      scope: created.scope,
      createdAt: created.createdAt,
    })
    keyOpen.value = false
    toast.success(`密钥已生成：${created.key}（仅本次展示，请立即复制保存）`)
  } catch (error) {
    toast.error(`生成失败：${(error as Error).message}`)
  } finally {
    keySubmitting.value = false
  }
}

function copyText(text: string, label: string) {
  const clipboard = navigator.clipboard
  if (clipboard) {
    void clipboard.writeText(text).catch(() => undefined)
  }
  toast.success(`${label}已复制到剪贴板`)
}

/** 轮换 = 新建同规格密钥 + 吊销旧的（后端没有原地轮换接口） */
async function regenerate(item: ApiKey) {
  try {
    const created = await createApiKey({ name: item.name, scope: item.scope })
    await revokeApiKey(item.id)
    const index = apiKeys.value.findIndex((entry) => entry.id === item.id)
    if (index >= 0) {
      apiKeys.value.splice(index, 1, {
        id: created.id,
        name: created.name,
        key: created.key,
        scope: created.scope,
        createdAt: created.createdAt,
      })
    }
    toast.success(`密钥「${item.name}」已轮换，旧密钥已吊销`)
  } catch (error) {
    toast.error(`轮换失败：${(error as Error).message}`)
  }
}

async function removeKey(item: ApiKey) {
  try {
    await revokeApiKey(item.id)
  } catch (error) {
    toast.error(`吊销失败：${(error as Error).message}`)
    return
  }
  apiKeys.value = apiKeys.value.filter((entry) => entry.id !== item.id)
  toast.success(`密钥「${item.name}」已吊销`)
}

interface SessionDevice {
  id: string
  device: string
  browser: string
  ip: string
  location: string
  time: string
  current: boolean
}

/**
 * 登录设备列表**只读**。
 *
 * `opSessions` 只是一张展示表，没有记录令牌（jti），删掉一行并不会让令牌失效。
 * 与其做一个"点了显示已下线、其实还能用"的按钮，不如如实标注：
 * 真正的强制下线需要「令牌吊销表 + 校验」，属独立改造。
 */
const devices = ref<SessionDevice[]>(cloneRows<SessionDevice>(devicesSeed))

const notify = reactive({
  alarm: true,
  backup: true,
  loginRisk: true,
  weekly: false,
  sms: true,
  channel: '站内 + 邮件',
})

/**
 * 通知偏好只落三个已有开关列：alarm→notifyAlarm、sms→notifySms、weekly→notifyWeekly。
 * `backup` 与 `channel` 还没有对应列，提示里如实说明，不假装保存。
 */
async function saveNotify() {
  try {
    await updateMyProfile({
      notifyAlarm: notify.alarm,
      notifySms: notify.sms,
      notifyWeekly: notify.weekly,
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  toast.warn('告警/短信/周报三项已保存；备份通知与推送渠道暂无对应字段，仅本次会话生效')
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
                <div class="setting-row__desc">登录时需输入手机动态口令，可显著降低账号被盗风险</div>
              </div>
              <label class="switch" :title="twoFactorSupported ? '' : '需 TOTP 挑战码流程，当前版本未启用'">
                <input type="checkbox" :checked="false" disabled />
                <span class="switch__track" />
                <span>未启用</span>
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>异地登录提醒</b>
                <div class="setting-row__desc">检测到非常用 IP 登录时发送站内与短信提醒</div>
              </div>
              <label class="switch">
                <input v-model="loginGuard" type="checkbox" />
                <span class="switch__track" />
                <span>{{ loginGuard ? '已开启' : '未开启' }}</span>
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>会话超时时间</b>
                <div class="setting-row__desc">无操作超过设定时间后自动退出登录</div>
              </div>
              <select v-model="sessionTimeout" class="select" style="width: 140px">
                <option value="15">15 分钟</option>
                <option value="30">30 分钟</option>
                <option value="60">60 分钟</option>
                <option value="120">120 分钟</option>
                <option value="720">12 小时（默认）</option>
              </select>
            </div>
            <div class="form-foot">
              <button class="btn btn--primary" type="button" @click="saveSession">保存安全策略</button>
            </div>
          </template>

          <template v-else-if="activeTab === 'keys'">
            <div class="section-head">
              <b>API 密钥</b>
              <span class="cell-muted">用于运维自动化脚本与监控系统调用</span>
              <button class="btn btn--sm btn--primary" type="button" style="margin-left: auto" @click="openKeyCreate">
                生成密钥
              </button>
            </div>
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>名称</th>
                    <th>密钥</th>
                    <th>作用域</th>
                    <th>创建时间</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="item in apiKeys" :key="item.id">
                    <td class="cell-strong">{{ item.name }}</td>
                    <td class="num" :title="maskKey(item.key)">{{ maskKey(item.key) }}</td>
                    <td class="cell-muted">{{ item.scope }}</td>
                    <td class="num">{{ item.createdAt }}</td>
                    <td>
                      <div class="table-actions">
                        <button class="link-action" type="button" @click="copyText(item.key, '密钥')">复制</button>
                        <button class="link-action" type="button" @click="regenerate(item)">轮换</button>
                        <button class="link-action link-action--danger" type="button" @click="removeKey(item)">吊销</button>
                      </div>
                    </td>
                  </tr>
                  <tr v-if="apiKeys.length === 0">
                    <td colspan="5">
                      <div class="empty"><span class="empty__mark">空</span>当前账号暂无 API 密钥</div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>

            <div class="section-head" style="margin-top: 20px">
              <b>登录设备</b>
              <span class="cell-muted">共 {{ devices.length }} 台设备保持登录</span>
            </div>
            <div class="device-list">
              <div v-for="item in devices" :key="item.id" class="device-row">
                <div class="device-row__mark">{{ item.device.slice(0, 1) }}</div>
                <div class="device-row__text">
                  <div class="device-row__title">
                    {{ item.device }}
                    <span v-if="item.current" class="tag tag--brand">当前设备</span>
                  </div>
                  <div class="device-row__meta">{{ item.browser }} · {{ item.ip }} · {{ item.location }}</div>
                  <div class="device-row__meta">最近活跃 {{ item.time }}</div>
                </div>
                <span v-if="!item.current" class="tag" title="会话记录只读：强制下线需令牌吊销表">记录</span>
                <span v-else class="tag tag--ok">在线</span>
              </div>
            </div>
          </template>

          <template v-else>
            <div class="setting-row">
              <div>
                <b>设备与告警通知</b>
                <div class="setting-row__desc">设备离线、故障与告警升级时推送提醒</div>
              </div>
              <label class="switch">
                <input v-model="notify.alarm" type="checkbox" />
                <span class="switch__track" />
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>备份执行结果</b>
                <div class="setting-row__desc">自动备份成功或失败时接收结果摘要</div>
              </div>
              <label class="switch">
                <input v-model="notify.backup" type="checkbox" />
                <span class="switch__track" />
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>登录异常提醒</b>
                <div class="setting-row__desc">异常登录、连续失败与账号锁定事件</div>
              </div>
              <label class="switch">
                <input v-model="notify.loginRisk" type="checkbox" />
                <span class="switch__track" />
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>运维周报摘要</b>
                <div class="setting-row__desc">每周一 09:00 推送上周系统健康与工单摘要</div>
              </div>
              <label class="switch">
                <input v-model="notify.weekly" type="checkbox" />
                <span class="switch__track" />
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>短信通道</b>
                <div class="setting-row__desc">紧急事件同时通过短信下发至值班手机</div>
              </div>
              <label class="switch">
                <input v-model="notify.sms" type="checkbox" />
                <span class="switch__track" />
              </label>
            </div>
            <div class="setting-row">
              <div>
                <b>通知方式</b>
                <div class="setting-row__desc">选择接收运维通知的渠道组合</div>
              </div>
              <select v-model="notify.channel" class="select" style="width: 160px">
                <option value="仅站内">仅站内</option>
                <option value="站内 + 邮件">站内 + 邮件</option>
                <option value="站内 + 短信">站内 + 短信</option>
                <option value="站内 + 邮件 + 短信">站内 + 邮件 + 短信</option>
              </select>
            </div>
            <div class="notice notice--brand" style="margin-top: 14px">
              <span>紧急告警不受通知偏好限制，将始终通过值班电话与短信触达。</span>
            </div>
            <div class="form-foot">
              <button class="btn btn--primary" type="button" @click="saveNotify">保存通知偏好</button>
            </div>
          </template>
        </div>
      </section>
    </div>
    <AppModal v-model="keyOpen" title="生成 API 密钥">
      <div class="form-grid">
        <label class="field">
          <span class="field__label">密钥名称</span>
          <input v-model="keyForm.name" class="input" placeholder="如：监控采集脚本" />
        </label>
        <label class="field">
          <span class="field__label">权限范围</span>
          <select v-model="keyForm.scope" class="select">
            <option v-for="item in scopeOptions" :key="item" :value="item">{{ item }}</option>
          </select>
        </label>
      </div>
      <div class="notice notice--brand" style="margin-top: 14px">
        <span>密钥由服务端随机生成，只在创建成功后展示一次，请立即复制保存。</span>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="keyOpen = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="keySubmitting" @click="createKey">
          {{ keySubmitting ? '生成中…' : '生成' }}
        </button>
      </template>
    </AppModal>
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
