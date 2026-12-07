<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { useResourceWrite } from '@/composables/useResourceWrite'
import { ENDPOINTS } from '@/api/endpoints'
import { callApi } from '@/api/client'
import { systemOpenApisKeyGet } from '@/api/generated'
import { openApis } from '@/api/store'
import type { OpenApi } from '@/data/types'
import { buildCsv, downloadText, nowDateTime } from '@/utils/format'

const toast = useToast()
const { createRow, patchRow, removeRow } = useResourceWrite()

const rows = computed(() => openApis)
const keyword = ref('')

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return rows.value
  return rows.value.filter((item) => [item.name, item.path, item.target, item.method].some((field) => field.toLowerCase().includes(kw)))
})

const enabledCount = computed(() => rows.value.filter((item) => item.enabled).length)

function copyText(text: string, label: string) {
  const clipboard = navigator.clipboard
  if (clipboard) {
    void clipboard.writeText(text).catch(() => undefined)
  }
  toast.success(`${label}已复制到剪贴板`)
}

async function toggleApi(api: OpenApi) {
  // 模板上 checkbox 用 v-model 绑定了 api.enabled，这里拿到的已经是翻转后的值
  const next = api.enabled
  const ok = await patchRow(
    ENDPOINTS.openApis,
    api.id,
    { enabled: next },
    [rows.value, openApis],
    { success: `接口「${api.name}」已${next ? '启用' : '停用'}` },
  )
  if (!ok) api.enabled = !next
}

const editOpen = ref(false)
const editForm = reactive({ name: '', path: '', target: '' })
const editId = ref<string | null>(null)

function openEdit(api: OpenApi) {
  editId.value = api.id
  editForm.name = api.name
  editForm.path = api.path
  editForm.target = api.target
  editOpen.value = true
}

async function saveEdit() {
  if (!editForm.name.trim() || !editForm.path.trim() || !editForm.target.trim()) {
    toast.error('接口名称、路径与对接目标不能为空')
    return
  }
  const id = editId.value
  if (!id) return
  const patch: Partial<OpenApi> = {
    name: editForm.name.trim(),
    path: editForm.path.trim(),
    target: editForm.target.trim(),
    updatedAt: nowDateTime(),
  }
  // 密钥由服务端生成与维护，本接口不接收密钥修改
  const ok = await patchRow(ENDPOINTS.openApis, id, patch, [rows.value, openApis], {
    success: `接口「${patch.name}」配置已更新`,
  })
  if (!ok) return
  editOpen.value = false
}

const keyTarget = ref<OpenApi | null>(null)
const keyValue = ref('')
const keyLoading = ref(false)
const keyOpen = computed({
  get: () => keyTarget.value !== null,
  set: (value: boolean) => {
    if (!value) keyTarget.value = null
  },
})

async function openKey(api: OpenApi) {
  keyTarget.value = api
  keyValue.value = ''
  keyLoading.value = true
  try {
    const data = await callApi<{ key: string }>(
      systemOpenApisKeyGet({ path: { id: Number(api.id) } }),
      `${ENDPOINTS.openApis}/${api.id}/key`,
    )
    keyValue.value = data?.key ?? ''
  } catch (error) {
    toast.error(error instanceof Error ? error.message : '访问密钥加载失败')
  } finally {
    keyLoading.value = false
  }
}

const addOpen = ref(false)
const addForm = reactive<{ name: string; path: string; method: 'GET' | 'POST' | 'PUT'; target: string }>({
  name: '',
  path: '/api/v1/open/',
  method: 'GET',
  target: '',
})

function openAdd() {
  addForm.name = ''
  addForm.path = '/api/v1/open/'
  addForm.method = 'GET'
  addForm.target = ''
  addOpen.value = true
}

async function createApi() {
  if (!addForm.name.trim() || !addForm.path.trim() || !addForm.target.trim()) {
    toast.error('接口名称、路径与对接目标不能为空')
    return
  }
  const payload = {
    name: addForm.name.trim(),
    path: addForm.path.trim(),
    method: addForm.method,
    target: addForm.target.trim(),
    enabled: true,
    updatedAt: nowDateTime(),
  }
  const local: OpenApi = { id: '', key: '', ...payload }
  const saved = await createRow<OpenApi>(ENDPOINTS.openApis, payload, [rows.value, openApis], {
    success: `接口「${payload.name}」已创建，请在「密钥」中复制访问密钥`,
    local,
    position: 'append',
  })
  if (!saved) return
  addOpen.value = false
}

const deleteTarget = ref<OpenApi | null>(null)
const deleteOpen = computed({
  get: () => deleteTarget.value !== null,
  set: (value: boolean) => {
    if (!value) deleteTarget.value = null
  },
})

async function confirmDelete() {
  const target = deleteTarget.value
  if (!target) return
  const ok = await removeRow(ENDPOINTS.openApis, target.id, [rows.value, openApis], {
    success: `接口「${target.name}」已删除，对接方将无法继续调用`,
  })
  if (!ok) return
  deleteTarget.value = null
}

function exportApis() {
  const list = filtered.value.map((item) => [item.no ?? item.id, item.name, item.path, item.method, item.target, item.enabled ? '启用' : '停用', item.updatedAt])
  downloadText('第三方接口清单_20261106.csv', buildCsv(['编号', '名称', '路径', '方法', '对接目标', '状态', '更新时间'], list))
  toast.success(`已导出 ${list.length} 条接口配置`)
}
</script>

<template>
  <div>
    <PageHeader eyebrow="OPEN API" title="第三方接口管理" description="维护对外接口的启用状态与对接目标；启用后可携带 X-API-Key 按登记的方法与路径调用">
      <template #actions>
        <button class="btn" type="button" @click="exportApis">导出配置</button>
        <button class="btn btn--primary" type="button" @click="openAdd">新增接口</button>
      </template>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="接口总数" :value="rows.length" unit="个" />
      <StatCard label="已启用" :value="enabledCount" unit="个" note="停用接口不对外响应" />
      <StatCard label="停用接口" :value="rows.length - enabledCount" unit="个" note="不对外响应" accent />
    </div>

    <section class="card">
      <div class="card__body" style="padding-bottom: 0">
        <div class="toolbar">
          <div class="field" style="flex: 1; min-width: 220px">
            <span class="field__label">关键词</span>
            <input v-model="keyword" class="input" placeholder="搜索接口名称 / 路径 / 对接目标" />
          </div>
          <button class="btn btn--sm" type="button" style="margin-top: 18px" @click="keyword = ''">重置</button>
          <div class="toolbar__spacer" />
          <span class="tag tag--brand" style="margin-top: 18px">已启用 {{ enabledCount }} 个</span>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>接口名称</th>
                <th>请求路径</th>
                <th>方法</th>
                <th>对接目标</th>
                <th>状态</th>
                <th>更新时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="api in filtered" :key="api.id">
                <td class="cell-strong">{{ api.name }}</td>
                <td class="num">{{ api.path }}</td>
                <td>
                  <span class="tag" :class="api.method === 'POST' ? 'tag--brand' : api.method === 'PUT' ? 'tag--warn' : 'tag--info'">{{ api.method }}</span>
                </td>
                <td class="cell-muted">{{ api.target }}</td>
                <td>
                  <label class="switch">
                    <input v-model="api.enabled" type="checkbox" @change="toggleApi(api)" />
                    <span class="switch__track" />
                    <span class="switch__text">{{ api.enabled ? '启用' : '停用' }}</span>
                  </label>
                </td>
                <td class="num">{{ api.updatedAt }}</td>
                <td>
                  <div class="table-actions">
                    <button class="link-action" type="button" @click="openEdit(api)">编辑</button>
                    <button class="link-action" type="button" @click="openKey(api)">密钥</button>
                    <button class="link-action link-action--danger" type="button" @click="deleteTarget = api">删除</button>
                  </div>
                </td>
              </tr>
              <tr v-if="filtered.length === 0">
                <td colspan="8">
                  <div class="empty"><span class="empty__mark">空</span>没有匹配的接口配置</div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <AppModal v-model="editOpen" title="编辑接口配置" size="lg">
      <div class="form-grid">
        <label class="field">
          <span class="field__label">接口名称</span>
          <input v-model="editForm.name" class="input" />
        </label>
        <label class="field">
          <span class="field__label">请求路径</span>
          <input v-model="editForm.path" class="input" />
        </label>
        <label class="field">
          <span class="field__label">对接目标</span>
          <input v-model="editForm.target" class="input" />
        </label>
      </div>
      <div class="notice notice--brand" style="margin-top: 14px">
        <span>访问密钥由服务端生成与维护，不在此修改；调用方需在「密钥」弹窗中查看。</span>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="editOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="saveEdit">保存配置</button>
      </template>
    </AppModal>

    <AppModal v-model="keyOpen" title="查看访问密钥">
      <div class="notice notice--brand">
        <span>访问密钥由平台生成，暂不支持自助轮换；如怀疑泄露，请删除该接口后重新创建。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>接口名称</span><b>{{ keyTarget?.name }}</b></div>
        <div class="kv__item"><span>对接目标</span><b>{{ keyTarget?.target }}</b></div>
        <div class="kv__item"><span>最后更新</span><b>{{ keyTarget?.updatedAt }}</b></div>
      </div>
      <div class="field" style="margin-top: 14px">
        <span class="field__label">当前密钥</span>
        <div class="row">
          <input class="input num" :value="keyLoading ? '加载中…' : keyValue || '—'" readonly />
          <button class="btn btn--sm" type="button" :disabled="!keyValue" @click="copyText(keyValue, '访问密钥')">复制密钥</button>
        </div>
      </div>
      <template #footer>
        <button class="btn btn--primary" type="button" @click="keyTarget = null">关闭</button>
      </template>
    </AppModal>

    <AppModal v-model="addOpen" title="新增接口">
      <div class="form-grid">
        <label class="field">
          <span class="field__label">接口名称</span>
          <input v-model="addForm.name" class="input" placeholder="如：土壤墒情同步" />
        </label>
        <label class="field">
          <span class="field__label">请求方法</span>
          <select v-model="addForm.method" class="select">
            <option value="GET">GET</option>
            <option value="POST">POST</option>
            <option value="PUT">PUT</option>
          </select>
        </label>
        <label class="field span-2">
          <span class="field__label">请求路径</span>
          <input v-model="addForm.path" class="input" placeholder="以 /api/v1/open/ 开头" />
        </label>
        <label class="field span-2">
          <span class="field__label">对接目标</span>
          <input v-model="addForm.target" class="input" placeholder="如：璧山区农业监管平台" />
        </label>
      </div>
      <div class="notice notice--brand" style="margin-top: 14px">
        <span>创建后由平台自动生成访问密钥并默认启用；路径需填写真实业务接口（如 /api/v1/farm/plots）。</span>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="addOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="createApi">创建接口</button>
      </template>
    </AppModal>

    <AppModal v-model="deleteOpen" title="删除接口">
      <div class="notice notice--danger">
        <span>删除后该接口将立即不可访问，且调用记录不再纳入统计，请确认对接方已停止调用。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>接口名称</span><b>{{ deleteTarget?.name }}</b></div>
        <div class="kv__item"><span>请求路径</span><b class="num">{{ deleteTarget?.path }}</b></div>
        <div class="kv__item"><span>状态</span><b>{{ deleteTarget?.enabled ? '启用' : '停用' }}</b></div>
        <div class="kv__item"><span>状态</span><b>{{ deleteTarget?.enabled ? '启用' : '停用' }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn btn--danger" type="button" @click="confirmDelete">确认删除</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.switch__text {
  white-space: nowrap;
}

.link-action--danger {
  color: var(--danger);
}
</style>
