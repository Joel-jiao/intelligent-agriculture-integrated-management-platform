<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import { useToast } from '@/composables/useToast'
import { useAuth } from '@/composables/useAuth'
import { myLoginLogs, myOperationLogs, myProfile, reloadData } from '@/api/store'
import { changePassword as changePasswordApi, updateMyProfile } from '@/api/endpoints'
import { ApiError } from '@/api/http'
import { nowDateTime } from '@/utils/format'

interface SecurityRecord {
  id: string
  time: string
  action: string
  module: string
  ip: string
  result: '成功' | '失败'
}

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

const notify = reactive({
  sms: false,
  weekly: false,
})

watch(
  () => myProfile,
  (row) => {
    // 按需加载完成前容器是空对象，不能用它覆盖用户正在输入的内容
    if (!row || !row.account) return
    profile.account = row.account
    profile.name = row.name ?? ''
    // users.role 是角色展示名，position 才是本人可改的「岗位」
    profile.position = row.position ?? row.role ?? ''
    profile.phone = row.phone ?? ''
    profile.email = row.email ?? ''
    profile.unit = row.unit ?? ''
    profile.jurisdiction = row.jurisdiction ?? ''
    profile.address = row.address ?? ''
    profile.remark = row.remark ?? ''
    notify.sms = row.notifySms ?? false
    notify.weekly = row.notifyWeekly ?? false
    Object.assign(savedProfile, profile)
  },
  { immediate: true, deep: true },
)

const pwd = reactive({
  old: '',
  next: '',
  confirm: '',
})

/** 账号状态：没有档案时如实显示「未知」，不再无条件写「正常」 */
const statusBadge = computed(() => {
  if (myProfile.status === '启用') return { text: '账号状态：正常', cls: 'tag--ok' }
  if (myProfile.status === '停用') return { text: '账号状态：已停用', cls: 'tag--danger' }
  return { text: '账号状态：未知', cls: 'tag--outline' }
})

/**
 * 安全记录 = 本人登录日志 + 本人操作日志。
 *
 * 之前这里混着两条硬编码记录（「修改登录密码」「绑定监管短信通道」，IP 固定 10.20.5.118），
 * 而真实日志就在同一个数组里被压在下面 —— 安全记录不允许造假。
 */
const securityRecords = computed<SecurityRecord[]>(() => {
  const account = profile.account || (supUser?.account ?? '')
  if (!account) return []
  return [...myLoginLogs, ...myOperationLogs]
    .filter((item) => item.account === account)
    .map((item) => ({
      id: item.id,
      time: item.time,
      action: item.action,
      module: item.module,
      ip: item.ip,
      result: item.result,
    }))
    .sort((a, b) => b.time.localeCompare(a.time))
    .slice(0, 8)
})

async function saveProfile() {
  if (!profile.name.trim() || !profile.unit.trim() || !profile.jurisdiction.trim()) {
    toast.warn('请完善姓名、所属单位与辖区范围')
    return
  }
  // 单位 / 辖区 / 地址 / 备注 / 岗位 均在后端 SELF_EDITABLE 白名单内，走 /me 落库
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

async function saveNotify() {
  try {
    await updateMyProfile({ notifySms: notify.sms, notifyWeekly: notify.weekly })
  } catch (error) {
    toast.error(`保存失败：${(error as Error).message}`)
    return
  }
  toast.success(`通知偏好已保存：预警短信${notify.sms ? '开启' : '关闭'}，监管周报${notify.weekly ? '开启' : '关闭'}`)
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
                <input v-model="profile.unit" class="input" />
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
                <input v-model="profile.jurisdiction" class="input" />
              </div>
              <div class="field span-2">
                <span class="field__label">办公地址</span>
                <input v-model="profile.address" class="input" />
              </div>
              <div class="field span-2">
                <span class="field__label">监管职责说明</span>
                <textarea v-model="profile.remark" class="textarea" />
              </div>
            </div>
            <div class="form-foot">
              <button class="btn" type="button" @click="resetProfile">还原</button>
              <button class="btn btn--primary" type="button" @click="saveProfile">保存资料</button>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="card__head">
            <div class="card__title">账号安全记录 <span class="card__sub">最近 8 条</span></div>
            <span class="tag tag--outline">登录与敏感操作</span>
          </div>
          <div class="table-wrap" style="border: 0; border-radius: 0 0 14px 14px">
            <table class="data-table">
              <thead>
                <tr>
                  <th>时间</th>
                  <th>操作</th>
                  <th>模块</th>
                  <th>IP 地址</th>
                  <th>结果</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="item in securityRecords" :key="item.id">
                  <td class="num cell-muted">{{ item.time }}</td>
                  <td class="cell-strong">{{ item.action }}</td>
                  <td>{{ item.module }}</td>
                  <td class="num">{{ item.ip }}</td>
                  <td><StatusTag :text="item.result" :tone="item.result === '成功' ? 'ok' : 'danger'" dot /></td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </div>

      <div class="stack">
        <section class="card">
          <div class="card__head">
            <div class="card__title">通知偏好</div>
            <span class="tag tag--brand">即时生效</span>
          </div>
          <div class="card__body">
            <div class="pref-row">
              <div>
                <div class="pref-row__title">预警短信</div>
                <div class="pref-row__desc">高危预警发生时通过短信推送至绑定手机号</div>
              </div>
              <label class="switch">
                <input v-model="notify.sms" type="checkbox" />
                <span class="switch__track" />
              </label>
            </div>
            <div class="pref-row">
              <div>
                <div class="pref-row__title">监管周报</div>
                <div class="pref-row__desc">每周一推送辖区质量、溯源与预警处置摘要</div>
              </div>
              <label class="switch">
                <input v-model="notify.weekly" type="checkbox" />
                <span class="switch__track" />
              </label>
            </div>
            <div class="notice notice--brand" style="margin-top: 14px">
              <span v-if="!profile.phone">尚未填写联系电话，开启短信通知前请先补充手机号。</span>
              <span v-else-if="notify.sms">短信通道已绑定 {{ profile.phone }}，修改联系电话后需重新验证。</span>
              <span v-else>已关闭预警短信，不会向 {{ profile.phone }} 推送任何通知。</span>
            </div>
            <button class="btn btn--primary btn--full" type="button" style="margin-top: 14px" @click="saveNotify">保存通知偏好</button>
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
