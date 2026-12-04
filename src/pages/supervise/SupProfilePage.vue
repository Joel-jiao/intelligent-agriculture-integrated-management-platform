<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/ui/PageHeader.vue'
import { useToast } from '@/composables/useToast'
import { useAuth } from '@/composables/useAuth'
import { myProfile, reloadData } from '@/api/store'
import { changePassword as changePasswordApi, updateMyProfile } from '@/api/endpoints'
import { ApiError } from '@/api/http'
import { nowDateTime } from '@/utils/format'

const toast = useToast()
const router = useRouter()
const { session, forceLogout } = useAuth()
const supUser = session('sup').value

/**
 * 资料全部来自后端 `GET /system/me`（store 的 `myProfile`）。
 *
 * 这里不写任何默认中文文案：以前单位/电话/邮箱/辖区/地址/职责都是写死的「璧山区」演示值，
 * 换个账号进来看到的还是同一套假资料，保存后刷新又变回去。
 */
const profile = reactive({
  name: '',
  account: supUser?.account ?? '',
  position: '',
  phone: '',
  email: '',
  unit: '',
  jurisdiction: '',
  address: '',
  remark: '',
})

/** 「还原」的基准：后端最近一次返回的档案 */
const savedProfile = reactive({ ...profile })
const lastSavedAt = ref('—')

/** 通知偏好：后端 TINYINT(1) 可能以 boolean 或 0/1 返回，统一归一为 boolean */
function toBool(value: unknown, fallback = true): boolean {
  if (typeof value === 'boolean') return value
  if (typeof value === 'number') return value !== 0
  if (value === null || value === undefined) return fallback
  return Boolean(value)
}

const notify = reactive({ sms: true, weekly: true, alarm: true })
const savingNotify = ref(false)

watch(
  myProfile,
  (row) => {
    // 按需加载完成前容器是空对象，不能用它覆盖用户正在输入的内容
    if (!row || !row.account) return
    profile.account = row.account
    profile.name = row.name ?? ''
    // users.role 是角色展示名，position 才是本人可改的「岗位」
    profile.position = row.position ?? row.role ?? ''
    profile.phone = row.phone ?? ''
    profile.email = row.email ?? ''
    // 监管端专属字段：直接读真实列 unit / jurisdiction / address / remark
    profile.unit = row.unit ?? ''
    profile.jurisdiction = row.jurisdiction ?? ''
    profile.address = row.address ?? ''
    profile.remark = row.remark ?? ''
    notify.sms = toBool(row.notifySms)
    notify.weekly = toBool(row.notifyWeekly)
    notify.alarm = toBool(row.notifyAlarm)
    Object.assign(savedProfile, profile)
  },
  { immediate: true },
)

const pwd = reactive({
  old: '',
  next: '',
  confirm: '',
})

/**
 * 账号状态：没有档案时如实显示「未知」，不再无条件写「正常」
 */
const statusBadge = computed(() => {
  if (myProfile.status === '启用') return { text: '账号状态：正常', cls: 'tag--ok' }
  if (myProfile.status === '停用') return { text: '账号状态：已停用', cls: 'tag--danger' }
  return { text: '账号状态：未知', cls: 'tag--outline' }
})

async function saveProfile() {
  if (!profile.name.trim() || !profile.phone.trim() || !profile.email.trim()) {
    toast.warn('请完善姓名、联系电话与工作邮箱')
    return
  }
  // 仅提交 /me 白名单字段；监管专属资料用真实列 unit/jurisdiction/address/remark
  try {
    await updateMyProfile({
      name: profile.name.trim(),
      position: profile.position.trim(),
      phone: profile.phone.trim(),
      email: profile.email.trim(),
      unit: profile.unit.trim(),
      jurisdiction: profile.jurisdiction.trim(),
      address: profile.address.trim(),
      remark: profile.remark.trim(),
    })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  try {
    await reloadData(['myProfile'])
  } catch {
    // 刷新失败不影响「已保存」的结论：下次进页面会重新拉取
  }
  Object.assign(savedProfile, profile)
  lastSavedAt.value = nowDateTime()
  toast.success('监管人员资料已保存')
}

function resetProfile() {
  Object.assign(profile, savedProfile)
  toast.info('已还原为上次保存的监管人员资料')
}

/** 只提交三个通知开关；保存后重拉 `myProfile`，用服务端真值覆盖本地 */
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
  try {
    await reloadData(['myProfile'])
  } catch {
    // 刷新失败不影响「已保存」的结论：下次进页面会重新拉取
  }
  toast.success('通知偏好已保存')
}

async function changePassword() {
  if (!pwd.old) {
    toast.warn('请输入原密码')
    return
  }
  if (pwd.next.length < 8) {
    toast.error('新密码长度不能少于 8 位')
    return
  }
  if (!/[A-Za-z]/.test(pwd.next) || !/\d/.test(pwd.next)) {
    toast.error('新密码需同时包含字母与数字')
    return
  }
  if (pwd.next !== pwd.confirm) {
    toast.error('两次输入的新密码不一致')
    return
  }
  try {
    await changePasswordApi(pwd.old, pwd.next)
    pwd.old = ''
    pwd.next = ''
    pwd.confirm = ''
    // 后端改密会 revokeAccount 立刻作废本账号所有令牌，这里主动退出到登录页，
    // 而不是让用户停在页面上「看起来还登录着」，等到下一个请求才 401。
    toast.success('密码已修改，请使用新密码重新登录')
    forceLogout()
    await router.replace({ path: '/sup/login', query: { expired: '1' } })
  } catch (error) {
    toast.error(error instanceof ApiError ? error.message : '修改失败，请稍后重试')
  }
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="SUPERVISION ACCOUNT"
      title="监管账号设置"
      :description="`监管人员资料、通知偏好与账号安全设置 · 监管账号 ${profile.account || '—'}`"
    >
      <template #actions>
        <span class="tag" :class="statusBadge.cls">{{ statusBadge.text }}</span>
      </template>
    </PageHeader>

    <div class="grid grid--main">
      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">监管人员资料 <span class="card__sub">上次保存 {{ lastSavedAt }}</span></div>
            <span v-if="profile.unit" class="tag tag--brand">{{ profile.unit }}</span>
          </div>
          <div class="card__body">
            <div class="form-grid">
              <div class="field">
                <span class="field__label">姓名</span>
                <input v-model="profile.name" class="input" />
              </div>
              <div class="field">
                <span class="field__label">监管账号</span>
                <input v-model="profile.account" class="input" readonly style="background: var(--surface-2); color: var(--muted)" />
              </div>
              <div class="field">
                <span class="field__label">所属单位</span>
                <input v-model="profile.unit" class="input" maxlength="128" />
              </div>
              <div class="field">
                <span class="field__label">岗位</span>
                <input v-model="profile.position" class="input" />
              </div>
              <div class="field">
                <span class="field__label">联系电话</span>
                <input v-model="profile.phone" class="input" />
              </div>
              <div class="field">
                <span class="field__label">工作邮箱</span>
                <input v-model="profile.email" class="input" />
              </div>
              <div class="field span-2">
                <span class="field__label">辖区范围</span>
                <input v-model="profile.jurisdiction" class="input" maxlength="128" />
              </div>
              <div class="field span-2">
                <span class="field__label">办公地址</span>
                <input v-model="profile.address" class="input" maxlength="255" />
              </div>
              <div class="field span-2">
                <span class="field__label">监管职责说明</span>
                <textarea v-model="profile.remark" class="textarea" maxlength="500" />
              </div>
            </div>
            <div class="form-foot">
              <button class="btn" type="button" @click="resetProfile">还原</button>
              <button class="btn btn--primary" type="button" @click="saveProfile">保存资料</button>
            </div>
          </div>
        </section>
      </div>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">通知偏好</div>
            <span class="tag tag--outline">通知开关</span>
          </div>
          <div class="card__body">
            <div class="pref-row">
              <div>
                <div class="pref-row__title">短信通知</div>
                <div class="pref-row__desc">接收短信提醒（通道暂未接入）</div>
              </div>
              <label class="switch">
                <input v-model="notify.sms" type="checkbox" />
                <span class="switch__track" />
                <span>{{ notify.sms ? '已开启' : '已关闭' }}</span>
              </label>
            </div>
            <div class="pref-row">
              <div>
                <div class="pref-row__title">周报通知</div>
                <div class="pref-row__desc">接收园区周报（通道暂未接入）</div>
              </div>
              <label class="switch">
                <input v-model="notify.weekly" type="checkbox" />
                <span class="switch__track" />
                <span>{{ notify.weekly ? '已开启' : '已关闭' }}</span>
              </label>
            </div>
            <div class="pref-row">
              <div>
                <div class="pref-row__title">告警通知</div>
                <div class="pref-row__desc">接收告警提醒（通道暂未接入）</div>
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
            <button
              class="btn btn--primary btn--full"
              type="button"
              style="margin-top: 12px"
              :disabled="savingNotify"
              @click="saveNotify"
            >
              {{ savingNotify ? '保存中…' : '保存通知偏好' }}
            </button>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">修改密码</div>
            <span class="tag tag--outline">至少 8 位</span>
          </div>
          <div class="card__body">
            <div class="field" style="margin-bottom: 12px">
              <span class="field__label">原密码</span>
              <input v-model="pwd.old" type="password" class="input" placeholder="请输入当前登录密码" />
            </div>
            <div class="field" style="margin-bottom: 12px">
              <span class="field__label">新密码</span>
              <input v-model="pwd.next" type="password" class="input" placeholder="需包含字母与数字，不少于 8 位" />
            </div>
            <div class="field" style="margin-bottom: 14px">
              <span class="field__label">确认新密码</span>
              <input v-model="pwd.confirm" type="password" class="input" placeholder="再次输入新密码" @keyup.enter="changePassword" />
            </div>
            <div class="notice notice--warn" style="margin-bottom: 14px">
              密码修改后本账号的所有登录令牌会立即失效，需用新密码重新登录。
            </div>
            <button class="btn btn--primary btn--full" type="button" @click="changePassword">确认修改密码</button>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.pref-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 10px 0;
  border-bottom: 1px dashed var(--line);
}

.pref-row:last-of-type {
  border-bottom: 0;
}

.pref-row__title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}

.pref-row__desc {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--muted);
}
</style>
