<script setup lang="ts">
/**
 * RBAC 角色权限配置。
 *
 * 2026-12-01 修复三处断裂：
 *  1. 权限项不再前端硬编码（之前多了后端不认识的 `linkage`，又漏了 tenants /
 *     sup-quality / sup-pesticide / screen / app-home / app-plot / app-mine），
 *     改为从 `GET /system/permissions` 拉取，前后端同一份清单；
 *  2. 「保存」真正落库（`PATCH /system/roles/{id}`），后端保存后会让权限缓存失效；
 *  3. 新增/删除角色接后端，成员数 > 0 时由服务端拒绝删除。
 *
 * 注意：已登录用户的权限是**登录时**写进会话的，改完需要重新登录才在菜单上生效；
 * 页面文案已如实标注，不再宣称"即时生效"。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import { useResourceWrite } from '@/composables/useResourceWrite'
import { fetchPermissionModules } from '@/api/endpoints'
import { roles } from '@/api/store'
import type { PermissionModuleItem, Role } from '@/data/types'

const toast = useToast()
const { createRow, patchRow, removeRow } = useResourceWrite()

interface PermissionItem {
  key: string
  label: string
}

interface PermissionModule {
  title: string
  items: PermissionItem[]
}

const modules = ref<PermissionModule[]>([])
const loading = ref(false)

function groupModules(items: PermissionModuleItem[]): PermissionModule[] {
  const groups: PermissionModule[] = []
  for (const item of items) {
    let group = groups.find((entry) => entry.title === item.group)
    if (!group) {
      group = { title: item.group, items: [] }
      groups.push(group)
    }
    group.items.push({ key: item.key, label: item.label })
  }
  return groups
}

const allKeys = computed(() => modules.value.flatMap((module) => module.items.map((item) => item.key)))
const roleList = ref<Role[]>([])
const activeId = ref('')

const currentRole = computed(
  () => roleList.value.find((item) => item.id === activeId.value) ?? roleList.value[0],
)

onMounted(async () => {
  roleList.value = roles.map((item) => ({ ...item, permissions: [...(item.permissions ?? [])] }))
  activeId.value = roleList.value[0]?.id ?? ''
  loading.value = true
  try {
    modules.value = groupModules(await fetchPermissionModules())
  } catch (error) {
    toast.error(`权限模块加载失败：${(error as Error).message}`)
  } finally {
    loading.value = false
  }
})

function isChecked(key: string): boolean {
  return (currentRole.value?.permissions ?? []).includes(key)
}

function togglePermission(key: string, checked: boolean) {
  const role = currentRole.value
  if (!role) return
  if (checked) {
    if (!role.permissions.includes(key)) role.permissions.push(key)
  } else {
    role.permissions = role.permissions.filter((item) => item !== key)
  }
}

function onToggle(key: string, event: Event) {
  const target = event.target as HTMLInputElement
  togglePermission(key, target.checked)
}

function selectAll() {
  const role = currentRole.value
  if (!role) return
  role.permissions = [...allKeys.value]
  toast.info('已勾选全部权限，请记得保存')
}

function clearAll() {
  const role = currentRole.value
  if (!role) return
  role.permissions = []
  toast.warn('已清空当前角色权限，请记得保存')
}

async function savePermissions() {
  const role = currentRole.value
  if (!role) return
  const ok = await patchRow(
    '/system/roles',
    role.id,
    { permissions: [...role.permissions], description: role.description },
    [roleList.value, roles],
    { success: `角色「${role.name}」的 ${role.permissions.length} 项权限已保存，相关用户重新登录后生效` },
  )
  if (!ok) return
}

async function saveDescription() {
  const role = currentRole.value
  if (!role) return
  await patchRow(
    '/system/roles',
    role.id,
    { description: role.description },
    [roleList.value, roles],
    { success: `角色「${role.name}」的权限说明已更新` },
  )
}

const addOpen = ref(false)
const addForm = reactive({ name: '', code: '', description: '' })

function openAdd() {
  addForm.name = ''
  addForm.code = ''
  addForm.description = ''
  addOpen.value = true
}

async function createRole() {
  const name = addForm.name.trim()
  const code = addForm.code.trim().toUpperCase()
  if (!name || !code) {
    toast.error('角色名称与角色编码不能为空')
    return
  }
  if (roleList.value.some((item) => item.code === code)) {
    toast.error(`角色编码 ${code} 已存在`)
    return
  }
  const local: Role = {
    id: '',
    name,
    code,
    members: 0,
    description: addForm.description.trim() || '未填写角色说明',
    permissions: [],
  }
  const saved = await createRow<Role>(
    '/system/roles',
    { name, code, members: 0, description: local.description, permissions: [] },
    [roleList.value, roles],
    { local, success: (row) => `角色「${row.name}」已创建，请为其分配权限` },
  )
  if (!saved) return
  activeId.value = saved.id
  addOpen.value = false
}

const deleteTarget = ref<Role | null>(null)
const deleteOpen = computed({
  get: () => deleteTarget.value !== null,
  set: (value: boolean) => {
    if (!value) deleteTarget.value = null
  },
})

function openDelete(role: Role) {
  if (role.members > 0) {
    toast.error(`角色「${role.name}」下仍有 ${role.members} 名成员，请先调整成员角色`)
    return
  }
  deleteTarget.value = role
}

function openDeleteCurrent() {
  const role = currentRole.value
  if (role) openDelete(role)
}

async function confirmDelete() {
  const target = deleteTarget.value
  if (!target) return
  const ok = await removeRow('/system/roles', target.id, [roleList.value, roles], {
    success: `角色「${target.name}」已删除`,
  })
  if (!ok) return
  activeId.value = roleList.value[0]?.id ?? ''
  deleteTarget.value = null
}
</script>

<template>
  <div>
    <PageHeader eyebrow="RBAC" title="RBAC 角色权限配置"
                description="按角色分配功能权限，遵循最小权限原则，变更将实时写入审计日志">
      <template #actions>
        <button class="btn" type="button" @click="selectAll">全选权限</button>
        <button class="btn btn--primary" type="button" @click="openAdd">新增角色</button>
      </template>
    </PageHeader>

    <div class="grid grid--sidebar">
      <section class="card role-card">
        <div class="card__head">
          <div class="card__title">角色列表 <span class="card__sub">{{ roleList.length }} 个</span></div>
        </div>
        <div class="card__body role-list">
          <button
              v-for="role in roleList"
              :key="role.id"
              class="role-item"
              :class="{ 'role-item--active': role.id === activeId }"
              type="button"
              @click="activeId = role.id"
          >
            <span class="role-item__top">
              <b>{{ role.name }}</b>
              <span class="tag" :class="role.id === activeId ? 'tag--brand' : ''">{{ role.code }}</span>
            </span>
            <span class="role-item__meta">
              <span>{{ role.members }} 名成员</span>
              <span>{{ role.permissions.length }} 项权限</span>
            </span>
          </button>
          <div class="notice notice--brand" style="margin-top: 12px">
            <span>权限变更保存后对「下次登录」生效（会话里的权限是登录时下发的），建议在业务低峰期调整。</span>
          </div>
        </div>
      </section>

      <section v-if="currentRole" class="card">
        <div class="card__head">
          <div class="card__title">
            {{ currentRole.name }}
            <span class="card__sub">{{ currentRole.code }} · {{ currentRole.members }} 名成员</span>
          </div>
          <div class="row">
            <button class="btn btn--sm" type="button" @click="clearAll">清空</button>
            <button class="btn btn--sm btn--primary" type="button" @click="savePermissions">保存权限</button>
          </div>
        </div>
        <div class="card__body">
          <div class="toolbar" style="margin-bottom: 16px">
            <span class="tag tag--brand">已选 {{ currentRole.permissions.length }} / {{ allKeys.length }} 项</span>
            <span class="cell-muted" style="font-size: 11.5px">勾选模块下的功能项即可授予对应权限</span>
            <div class="toolbar__spacer"/>
            <button class="link-action" type="button" @click="selectAll">全选</button>
            <button class="link-action" type="button" @click="clearAll">清空</button>
            <button class="link-action" style="color: var(--danger)" type="button" @click="openDeleteCurrent">删除角色
            </button>
          </div>

          <div class="perm-grid">
            <div v-for="module in modules" :key="module.title" class="perm-module">
              <div class="perm-module__head">
                <b>{{ module.title }}</b>
                <span>{{ module.items.filter((item) => isChecked(item.key)).length }}/{{ module.items.length }}</span>
              </div>
              <label v-for="item in module.items" :key="item.key" class="perm-item">
                <input type="checkbox" :checked="isChecked(item.key)" @change="onToggle(item.key, $event)"/>
                <span>{{ item.label }}</span>
                <small>{{ item.key }}</small>
              </label>
            </div>
          </div>

          <div class="field" style="margin-top: 18px">
            <span class="field__label">角色说明</span>
            <textarea v-model="currentRole.description" class="textarea" placeholder="描述该角色的职责与适用场景"/>
          </div>
          <div class="form-foot">
            <button class="btn" type="button" @click="saveDescription">保存说明</button>
            <button class="btn btn--primary" type="button" @click="savePermissions">保存全部变更</button>
          </div>
        </div>
      </section>
    </div>

    <AppModal v-model="addOpen" title="新增角色">
      <div class="form-grid">
        <label class="field">
          <span class="field__label">角色名称</span>
          <input v-model="addForm.name" class="input" placeholder="如：设备维护员"/>
        </label>
        <label class="field">
          <span class="field__label">角色编码</span>
          <input v-model="addForm.code" class="input" placeholder="大写英文，如 MAINTAINER"/>
        </label>
        <label class="field span-2">
          <span class="field__label">角色说明</span>
          <textarea v-model="addForm.description" class="textarea" placeholder="描述职责范围（可选）"/>
        </label>
      </div>
      <div class="notice notice--brand" style="margin-top: 14px">
        <span>新角色默认不含任何权限，创建后请在权限矩阵中勾选并保存。</span>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="addOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="createRole">创建角色</button>
      </template>
    </AppModal>

    <AppModal v-model="deleteOpen" title="删除角色">
      <div class="notice notice--danger">
        <span>角色「{{ deleteTarget?.name }}」删除后不可恢复，权限配置将一并移除。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>角色编码</span><b>{{ deleteTarget?.code }}</b></div>
        <div class="kv__item"><span>成员数</span><b>{{ deleteTarget?.members }} 人</b></div>
        <div class="kv__item"><span>权限项</span><b>{{ deleteTarget?.permissions.length }} 项</b></div>
        <div class="kv__item"><span>角色说明</span><b>{{ deleteTarget?.description }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn btn--danger" type="button" @click="confirmDelete">确认删除</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.role-card {
  align-self: start;
}

.role-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.role-item {
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
  text-align: left;
  transition: 0.18s;
}

.role-item:hover {
  border-color: var(--brand);
}

.role-item--active {
  border-color: var(--brand);
  background: var(--brand-softer);
  box-shadow: inset 3px 0 0 var(--brand);
}

.role-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.role-item__top b {
  font-size: 13px;
  color: var(--ink);
}

.role-item__meta {
  display: flex;
  gap: 10px;
  margin-top: 4px;
  font-size: 11px;
  color: var(--muted);
}

.perm-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.perm-module {
  padding: 12px 13px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}

.perm-module__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 12.5px;
  color: var(--ink);
}

.perm-module__head span {
  font-size: 11px;
  color: var(--faint);
  font-family: var(--font-num), monospace;
}

.perm-item {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 3px 0;
  font-size: 12px;
  color: var(--ink-2);
  cursor: pointer;
}

.perm-item input {
  accent-color: var(--brand);
}

.perm-item small {
  margin-left: auto;
  font-size: 10px;
  color: var(--faint);
  font-family: var(--font-num), monospace;
}

@media (max-width: 900px) {
  .perm-grid {
    grid-template-columns: 1fr;
  }
}
</style>
