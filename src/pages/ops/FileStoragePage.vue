<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import PageHeader from '@/components/ui/PageHeader.vue'
import StatCard from '@/components/ui/StatCard.vue'
import StatusTag from '@/components/ui/StatusTag.vue'
import AppModal from '@/components/ui/AppModal.vue'
import DonutChart from '@/components/ui/DonutChart.vue'
import { useToast } from '@/composables/useToast'
import { uploadFile, downloadFileBlob, deleteResource } from '@/api/endpoints'
import { files, reloadData } from '@/api/store'
import type { FileRecord } from '@/data/types'
import { buildCsv, downloadText } from '@/utils/format'

const toast = useToast()

const rows = computed(() => files)
const typeFilter = ref('')
const keyword = ref('')
const fileInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return rows.value.filter((item) => {
    if (typeFilter.value && item.type !== typeFilter.value) return false
    if (!kw) return true
    return [item.name, item.uploader].some((field) => field.toLowerCase().includes(kw))
  })
})

const typeSegments = computed(() => [
  { label: '图片', value: rows.value.filter((item) => item.type === '图片').length, color: '#157a8c' },
  { label: '文档', value: rows.value.filter((item) => item.type === '文档').length, color: '#b4692f' },
  { label: '视频', value: rows.value.filter((item) => item.type === '视频').length, color: '#2f6fae' },
])

function countOf(type: FileRecord['type']): number {
  return rows.value.filter((item) => item.type === type).length
}

function triggerUpload() {
  if (uploading.value) return
  fileInput.value?.click()
}

/** 真实上传：multipart 提交二进制，后端落盘并返回元数据。 */
async function onFilePick(event: Event) {
  const target = event.target as HTMLInputElement
  const picked = target.files?.[0]
  if (!picked) return
  uploading.value = true
  try {
    const record = await uploadFile(picked)
    await reloadData(['files'])
    toast.success(`文件「${record.name}」已上传（${record.sizeMB} MB）`)
  } catch (error) {
    toast.error(`文件上传失败：${(error as Error).message}`)
  } finally {
    uploading.value = false
    target.value = ''
  }
}

const previewTarget = ref<FileRecord | null>(null)
const previewUrl = ref('')
const previewLoading = ref(false)
const previewError = ref('')

function releasePreview() {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value)
  previewUrl.value = ''
  previewError.value = ''
}

const previewOpen = computed({
  get: () => previewTarget.value !== null,
  set: (value: boolean) => {
    if (!value) previewTarget.value = null
  },
})

/** 图片用 Blob URL 预览；关闭弹窗 / 切换文件时释放，避免内存泄漏。 */
watch(previewTarget, async (record) => {
  releasePreview()
  if (!record || record.type !== '图片') return
  previewLoading.value = true
  try {
    const blob = await downloadFileBlob(record.id)
    const url = URL.createObjectURL(blob)
    if (previewTarget.value?.id === record.id) {
      previewUrl.value = url
    } else {
      URL.revokeObjectURL(url)
    }
  } catch (error) {
    previewError.value = (error as Error).message
  } finally {
    previewLoading.value = false
  }
})

onBeforeUnmount(releasePreview)

function previewHint(record: FileRecord | null): string {
  if (!record) return ''
  if (record.type === '图片') return '图片为原始文件预览，可下载保存。'
  if (record.type === '视频') return '视频请下载后使用播放器查看。'
  return '文档请下载后使用本地阅读器打开。'
}

async function downloadFile(record: FileRecord) {
  try {
    const blob = await downloadFileBlob(record.id)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = record.name
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    toast.success(`已开始下载「${record.name}」`)
  } catch (error) {
    toast.error(`下载失败：${(error as Error).message}`)
  }
}

function downloadPreview() {
  const record = previewTarget.value
  if (record) downloadFile(record)
}

const deleteTarget = ref<FileRecord | null>(null)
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
    await deleteResource('/system/files', target.id)
    await reloadData(['files'])
  } catch (error) {
    toast.error(`删除失败：${(error as Error).message}`)
    return
  }
  deleteTarget.value = null
  toast.success(`文件「${target.name}」已删除`)
}

function exportFiles() {
  const list = filtered.value.map((item) => [item.name, item.type, `${item.sizeMB} MB`, item.uploader, item.uploadedAt])
  downloadText('文件存储清单_20261106.csv', buildCsv(['文件名', '类型', '大小', '上传人', '上传时间'], list))
  toast.success(`已导出 ${list.length} 条文件记录`)
}
</script>

<template>
  <div>
    <PageHeader eyebrow="FILE STORAGE" title="文件存储管理" description="管理检测报告、现场照片与作业视频，监控存储配额与文件生命周期">
      <template #actions>
        <button class="btn" type="button" @click="exportFiles">导出清单</button>
        <button class="btn btn--primary" type="button" :disabled="uploading" @click="triggerUpload">
          {{ uploading ? '上传中…' : '上传文件' }}
        </button>
      </template>
    </PageHeader>

    <input ref="fileInput" type="file" style="display: none" @change="onFilePick" />

    <div class="stat-grid">
      <StatCard label="文件总数" :value="rows.length" unit="个" />
      <StatCard label="图片" :value="countOf('图片')" unit="个" />
      <StatCard label="文档" :value="countOf('文档')" unit="个" />
      <StatCard label="视频" :value="countOf('视频')" unit="个" accent />
    </div>

    <div class="grid grid--main" style="margin-bottom: 16px">
      <section class="card">
        <div class="card__head">
          <div class="card__title">文件类型分布 <span class="card__sub">按文件数量</span></div>
        </div>
        <div class="card__body">
          <DonutChart :segments="typeSegments" :size="150" :center-value="`${rows.length}`" center-label="文件总数" />
        </div>
      </section>
    </div>

    <section class="card">
      <div class="card__head">
        <div class="card__title">文件列表 <span class="card__sub">{{ filtered.length }} 个文件</span></div>
      </div>
      <div class="card__body">
        <div class="toolbar">
          <div class="field">
            <span class="field__label">文件类型</span>
            <select v-model="typeFilter" class="select" style="width: 116px">
              <option value="">全部类型</option>
              <option value="图片">图片</option>
              <option value="文档">文档</option>
              <option value="视频">视频</option>
            </select>
          </div>
          <div class="field" style="flex: 1; min-width: 200px">
            <span class="field__label">关键词</span>
            <input v-model="keyword" class="input" placeholder="搜索文件名 / 上传人" />
          </div>
          <button class="btn btn--sm" type="button" style="margin-top: 18px" @click="typeFilter = ''; keyword = ''">重置</button>
          <div class="toolbar__spacer" />
          <button class="btn btn--sm" type="button" style="margin-top: 18px" :disabled="uploading" @click="triggerUpload">
            {{ uploading ? '上传中…' : '选择文件上传' }}
          </button>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>文件名</th>
                <th>类型</th>
                <th>大小</th>
                <th>上传人</th>
                <th>上传时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="record in filtered" :key="record.id">
                <td class="cell-strong">{{ record.name }}</td>
                <td>
                  <StatusTag :text="record.type" :tone="record.type === '图片' ? 'brand' : record.type === '文档' ? 'info' : 'warn'" />
                </td>
                <td class="num">{{ record.sizeMB }} MB</td>
                <td>{{ record.uploader }}</td>
                <td class="num">{{ record.uploadedAt }}</td>
                <td>
                  <div class="table-actions">
                    <button class="link-action" type="button" @click="previewTarget = record">预览</button>
                    <button class="link-action" type="button" @click="downloadFile(record)">下载</button>
                    <button class="link-action link-action--danger" type="button" @click="deleteTarget = record">删除</button>
                  </div>
                </td>
              </tr>
              <tr v-if="filtered.length === 0">
                <td colspan="6">
                  <div class="empty"><span class="empty__mark">空</span>没有匹配的文件，可尝试上传新文件</div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <AppModal v-model="previewOpen" title="文件预览" size="lg">
      <div v-if="previewTarget" class="preview-box">
        <img
          v-if="previewTarget.type === '图片' && previewUrl"
          :src="previewUrl"
          :alt="previewTarget.name"
          class="preview-image"
        />
        <template v-else>
          <span class="preview-box__mark">{{ previewTarget.type === '图片' ? '图' : previewTarget.type === '视频' ? '视' : '文' }}</span>
          <b>{{ previewTarget.name }}</b>
          <small v-if="previewLoading">图片加载中…</small>
          <small v-else-if="previewError">预览失败：{{ previewError }}</small>
          <small v-else>{{ previewTarget.sizeMB }} MB · {{ previewTarget.type }} · {{ previewTarget.uploader }}</small>
        </template>
      </div>
      <div v-if="previewTarget" class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>文件编号</span><b>{{ previewTarget.id }}</b></div>
        <div class="kv__item"><span>存储路径</span><b class="num">{{ previewTarget.url }}</b></div>
        <div class="kv__item"><span>上传时间</span><b>{{ previewTarget.uploadedAt }}</b></div>
        <div class="kv__item"><span>上传人</span><b>{{ previewTarget.uploader }}</b></div>
      </div>
      <div class="notice notice--brand" style="margin-top: 14px">
        <span>{{ previewHint(previewTarget) }}</span>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="previewTarget = null">关闭</button>
        <button class="btn btn--primary" type="button" @click="downloadPreview">下载文件</button>
      </template>
    </AppModal>

    <AppModal v-model="deleteOpen" title="删除文件">
      <div class="notice notice--danger">
        <span>删除后文件与其记录将被物理删除，不可恢复。</span>
      </div>
      <div class="kv" style="margin-top: 14px">
        <div class="kv__item"><span>文件名</span><b>{{ deleteTarget?.name }}</b></div>
        <div class="kv__item"><span>类型</span><b>{{ deleteTarget?.type }}</b></div>
        <div class="kv__item"><span>大小</span><b>{{ deleteTarget?.sizeMB }} MB</b></div>
        <div class="kv__item"><span>上传人</span><b>{{ deleteTarget?.uploader }}</b></div>
      </div>
      <template #footer>
        <button class="btn" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn btn--danger" type="button" @click="confirmDelete">确认删除</button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.preview-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 220px;
  padding: 24px;
  border: 1px dashed var(--line-strong);
  border-radius: 12px;
  background: var(--surface-2);
  text-align: center;
}

.preview-image {
  max-width: 100%;
  max-height: 60vh;
  object-fit: contain;
  border-radius: 8px;
}

.preview-box__mark {
  display: grid;
  place-items: center;
  width: 58px;
  height: 58px;
  margin-bottom: 6px;
  border-radius: 16px;
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 22px;
  font-weight: 700;
}

.preview-box b {
  font-size: 14px;
  color: var(--ink);
  word-break: break-all;
}

.preview-box small {
  font-size: 11.5px;
  color: var(--muted);
}

.link-action--danger {
  color: var(--danger);
}
</style>
