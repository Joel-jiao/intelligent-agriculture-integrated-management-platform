<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { useToast } from '@/composables/useToast'
import {
  createDictItem,
  createResource,
  deleteDictItem,
  fetchDictItems,
  updateDictItem,
} from '@/api/endpoints'
import { dictTypes, reloadData } from '@/api/store'
import type { DictItem, DictType } from '@/data/types'

const toast = useToast()

/** 类型来自 store；字典项独立加载（后端 dict-items 按 dictId 关联） */
const typeList = computed(() => dictTypes)
const items = ref<DictItem[]>([])
const itemsLoading = ref(false)

const activeId = ref('')
const keyword = ref('')

watch(
  dictTypes,
  (list) => {
    if (!list.some((item) => item.id === activeId.value)) activeId.value = list[0]?.id ?? ''
  },
  { immediate: true },
)

const currentType = computed(
  () => typeList.value.find((item) => item.id === activeId.value) ?? typeList.value[0],
)

async function loadItems() {
  itemsLoading.value = true
  try {
    items.value = await fetchDictItems()
  } catch (error) {
    toast.error(`字典项加载失败：${(error as Error).message}`)
  } finally {
    itemsLoading.value = false
  }
}

onMounted(loadItems)

function itemsOf(typeId?: string): DictItem[] {
  return items.value.filter((item) => item.dictId === typeId)
}

const filteredItems = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  const list = itemsOf(currentType.value?.id)
  if (!kw) return list
  return list.filter(
    (item) => item.itemCode.toLowerCase().includes(kw) || item.itemLabel.toLowerCase().includes(kw),
  )
})

watch(activeId, () => {
  keyword.value = ''
})

function selectType(id: string) {
  activeId.value = id
}

const itemOpen = ref(false)
const editingId = ref<string | null>(null)
const itemForm = reactive<{ itemCode: string; itemLabel: string; sortNo: number }>({
  itemCode: '',
  itemLabel: '',
  sortNo: 1,
})

function openItem(item?: DictItem) {
  editingId.value = item?.id ?? null
  itemForm.itemCode = item?.itemCode ?? ''
  itemForm.itemLabel = item?.itemLabel ?? ''
  itemForm.sortNo = item?.sortNo ?? itemsOf(currentType.value?.id).length + 1
  itemOpen.value = true
}

async function saveItem() {
  const type = currentType.value
  if (!type) return
  if (!itemForm.itemCode.trim() || !itemForm.itemLabel.trim()) {
    toast.error('字典编码与名称不能为空')
    return
  }
  const payload = {
    dictId: Number(type.id),
    itemCode: itemForm.itemCode.trim().toUpperCase(),
    itemLabel: itemForm.itemLabel.trim(),
    sortNo: Number(itemForm.sortNo) || 1,
  }
  try {
    if (editingId.value) {
      await updateDictItem(editingId.value, payload)
    } else {
      await createDictItem(payload)
    }
    await loadItems()
  } catch (error) {
    toast.error(`字典项保存失败：${(error as Error).message}`)
    return
  }
  toast.success(editingId.value ? `字典项「${payload.itemLabel}」已更新` : `字典项「${payload.itemLabel}」已新增`)
  itemOpen.value = false
}

const deleteTarget = ref<DictItem | null>(null)
const deleteOpen = computed({
  get: () => deleteTarget.value !== null,
  set: (value: boolean) => {
    if (!value) deleteTarget.value = null
  },
})

async function confirmDelete() {
  const target = deleteTarget.value
  if (!target) return
  try {
    await deleteDictItem(target.id)
    await loadItems()
  } catch (error) {
    toast.error(`删除失败：${(error as Error).message}`)
    return
  }
  toast.success(`字典项「${target.itemLabel}」已删除`)
  deleteTarget.value = null
}

const typeOpen = ref(false)
const typeForm = reactive({ name: '', code: '', desc: '' })

function openType() {
  typeForm.name = ''
  typeForm.code = ''
  typeForm.desc = ''
  typeOpen.value = true
}

async function createType() {
  const name = typeForm.name.trim()
  const code = typeForm.code.trim()
  if (!name || !code) {
    toast.error('字典类型名称与标识不能为空')
    return
  }
  if (typeList.value.some((item) => item.code === code)) {
    toast.error(`字典标识 ${code} 已存在`)
    return
  }
  let created: DictType
  try {
    created = await createResource<DictType>('/system/dict-types', {
      code,
      name,
      desc: typeForm.desc.trim() || '未填写说明',
    })
    await reloadData(['dictTypes'])
    await loadItems()
  } catch (error) {
    toast.error(`字典类型创建失败：${(error as Error).message}`)
    return
  }
  activeId.value = created.id === undefined || created.id === null ? '' : String(created.id)
  typeOpen.value = false
  toast.success(`字典类型「${name}」已创建，请添加字典项`)
}
</script>

<template>
  <div>
    <PageHeader eyebrow="DATA DICTIONARY" title="系统数据字典" description="统一维护枚举值与业务编码，修改后将影响筛选条件、报表与移动端展示">
      <template #actions>
        <button class="btn" type="button" @click="keyword = ''">重置搜索</button>
        <button class="btn btn--primary" type="button" @click="openType">新增字典类型</button>
      </template>
    </PageHeader>

    <div class="grid grid--sidebar">
      <section class="card">
        <div class="card__head">
          <div class="card__title">字典类型 <span class="card__sub">{{ typeList.length }} 类</span></div>
        </div>
        <div class="card__body type-list">
          <button
            v-for="type in typeList"
            :key="type.id"
            class="type-item"
            :class="{ 'type-item--active': type.id === activeId }"
            type="button"
            @click="selectType(type.id)"
          >
            <span class="type-item__top">
              <b>{{ type.name }}</b>
              <span class="tag" :class="type.id === activeId ? 'tag--brand' : ''">{{ itemsOf(type.id).length }} 项</span>
            </span>
            <code>{{ type.code }}</code>
            <small>{{ type.desc }}</small>
          </button>
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div class="card__title">
            {{ currentType?.name }}
            <span class="card__sub">{{ currentType?.code }} · {{ itemsOf(currentType?.id).length }} 个字典项</span>
          </div>
          <button class="btn btn--sm btn--primary" type="button" @click="openItem()">新增字典项</button>
        </div>
        <div class="card__body">
          <div class="notice notice--brand" style="margin-bottom: 14px">
            <span>{{ currentType?.desc }}</span>
          </div>

          <div class="toolbar">
            <div class="field" style="flex: 1; min-width: 200px">
              <span class="field__label">搜索字典项</span>
              <input v-model="keyword" class="input" placeholder="按编码 / 名称搜索" />
            </div>
            <div class="toolbar__spacer" />
            <span class="tag tag--brand" style="margin-top: 18px">共 {{ itemsOf(currentType?.id).length }} 项</span>
          </div>

          <div class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>编码</th>
                  <th>名称</th>
                  <th>排序</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="item in filteredItems" :key="item.id">
                  <td class="cell-strong num">{{ item.itemCode }}</td>
                  <td>{{ item.itemLabel }}</td>
                  <td class="num">{{ item.sortNo }}</td>
                  <td>
                    <div class="table-actions">
                      <button class="link-action" type="button" @click="openItem(item)">编辑</button>
                      <button class="link-action link-action--danger" type="button" @click="deleteTarget = item">删除</button>
                    </div>
                  </td>
                </tr>
                <tr v-if="filteredItems.length === 0">
                  <td colspan="4">
                    <div class="empty"><span class="empty__mark">空</span>{{ itemsOf(currentType?.id).length ? '没有匹配的字典项' : '该字典类型暂无字典项' }}</div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </section>
    </div>

    <AppModal v-model="itemOpen" :title="editingId ? '编辑字典项' : '新增字典项'">
      <div class="form-grid">
        <label class="field">
          <span class="field__label">字典编码</span>
          <input v-model="itemForm.itemCode" class="input" placeholder="英文大写，如 VEG" />
        </label>
        <label class="field">
          <span class="field__label">显示名称</span>
          <input v-model="itemForm.itemLabel" class="input" placeholder="如：蔬菜类" />
        </label>
        <label class="field">
          <span class="field__label">排序值</span>
          <input v-model.number="itemForm.sortNo" class="input" type="number" min="1" max="999" />
        </label>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="itemOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="saveItem">保存</button>
      </template>
    </AppModal>

    <AppModal v-model="typeOpen" title="新增字典类型">
      <div class="form-grid">
        <label class="field">
          <span class="field__label">类型名称</span>
          <input v-model="typeForm.name" class="input" placeholder="如：灌溉方式" />
        </label>
        <label class="field">
          <span class="field__label">类型标识</span>
          <input v-model="typeForm.code" class="input" placeholder="如 irrigation_type" />
        </label>
        <label class="field span-2">
          <span class="field__label">类型说明</span>
          <textarea v-model="typeForm.desc" class="textarea" placeholder="说明用途与影响范围" />
        </label>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="typeOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="createType">创建类型</button>
      </template>
    </AppModal>

    <AppModal v-model="deleteOpen" title="删除字典项">
      <div class="notice notice--danger">
        <span>删除字典项「{{ deleteTarget?.itemLabel }}」可能影响正在使用该枚举的历史数据展示，请确认无业务引用。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>字典编码</span><b>{{ deleteTarget?.itemCode }}</b></div>
        <div class="kv__item"><span>所属类型</span><b>{{ currentType?.name }}</b></div>
        <div class="kv__item"><span>排序</span><b>{{ deleteTarget?.sortNo }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn btn--danger" type="button" @click="confirmDelete">确认删除</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.type-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.type-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
  text-align: left;
  transition: 0.18s;
}

.type-item:hover {
  border-color: var(--brand);
}

.type-item--active {
  border-color: var(--brand);
  background: var(--brand-softer);
  box-shadow: inset 3px 0 0 var(--brand);
}

.type-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.type-item__top b {
  font-size: 13px;
  color: var(--ink);
}

.type-item code {
  font-size: 10.5px;
  color: var(--faint);
  font-family: var(--font-num), monospace;
}

.type-item small {
  font-size: 11px;
  color: var(--muted);
  line-height: 1.5;
}

.link-action--danger {
  color: var(--danger);
}
</style>
