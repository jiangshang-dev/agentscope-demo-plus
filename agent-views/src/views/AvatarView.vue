<template>
  <div class="page">
    <div class="page-header">
      <div>
        <div class="page-title">数字人</div>
        <div class="page-sub">PAG 文件上传到 RustFS（S3），支持在线动画预览；也可将 PNG/JPG 序列帧 ZIP 转为 PAG</div>
      </div>
      <div class="page-actions">
        <el-button :loading="testingStorage" @click="testStorage">存储测试</el-button>
        <el-button @click="openPack">序列帧打包</el-button>
        <el-button type="primary" @click="openUpload">＋ 上传 PAG</el-button>
      </div>
    </div>

    <div class="page-body avatar-body">
      <el-alert
        v-if="storageStatus"
        :type="storageStatus.connected ? 'success' : 'error'"
        :title="storageStatus.message"
        :description="`${storageStatus.endpoint} / ${storageStatus.bucket}`"
        :closable="true"
        class="storage-alert"
        @close="storageStatus = null"
      />
      <div class="avatar-toolbar">
        <el-input v-model="keyword" clearable placeholder="搜索名称或文件名" style="width: 280px" />
        <span class="muted">共 {{ filteredAvatars.length }} 个 PAG 资源</span>
        <el-button text type="primary" @click="load">刷新</el-button>
      </div>

      <div v-loading="loading" class="avatar-list">
        <div v-if="filteredAvatars.length" class="avatar-grid">
          <div v-for="item in filteredAvatars" :key="item.id" class="avatar-card" @dblclick="openPreview(item)">
            <div class="avatar-stage" @click="openPreview(item)">
              <img v-if="item.coverUrl" :src="item.coverUrl" :alt="item.name" />
              <div v-else class="pag-placeholder"><strong>PAG</strong><span>点击预览动画</span></div>
              <span class="source-badge">{{ item.sourceType === 'SEQUENCE' ? '序列帧' : 'PAG 上传' }}</span>
            </div>
            <div class="avatar-info">
              <div class="avatar-name" :title="item.name">{{ item.name }}</div>
              <div class="avatar-file" :title="item.fileName">{{ item.fileName || '-' }}</div>
              <div class="avatar-meta">
                <span>{{ formatSize(item.fileSize) }}</span>
                <span v-if="item.width">{{ item.width }}×{{ item.height }}</span>
                <span v-if="item.fps">{{ item.fps }} FPS</span>
                <span v-if="item.duration">{{ Number(item.duration).toFixed(2) }}s</span>
              </div>
              <div class="avatar-bottom">
                <el-tag size="small" :type="item.enabled ? 'success' : 'info'">{{ item.enabled ? '启用' : '停用' }}</el-tag>
                <span class="muted">{{ formatTime(item.createdAt) }}</span>
              </div>
            </div>
            <div class="avatar-actions">
              <el-button size="small" type="primary" plain @click="openPreview(item)">预览</el-button>
              <el-button size="small" text @click="openEdit(item)">编辑</el-button>
              <el-button size="small" text @click="download(item)">下载</el-button>
              <el-button size="small" text type="danger" @click="remove(item)">删除</el-button>
            </div>
          </div>
        </div>
        <el-empty v-else description="暂无数字人，请先上传 PAG 或打包序列帧" />
      </div>
    </div>

    <el-dialog v-model="uploadVisible" title="上传 PAG 数字人" width="580px">
      <el-form label-width="90px">
        <el-form-item label="名称" required><el-input v-model="uploadForm.name" placeholder="留空使用文件名" /></el-form-item>
        <el-form-item label="PAG 文件" required>
          <el-upload
            v-model:file-list="uploadFiles"
            drag
            accept=".pag"
            :auto-upload="false"
            :limit="1"
            :on-change="onPagChange"
            :on-remove="() => (selectedPag = null)"
            style="width: 100%"
          >
            <div class="upload-tip">拖拽 .pag 文件到这里，或点击选择</div>
            <div class="form-tip">单个文件不超过 100MB，上传后可立即在线预览</div>
          </el-upload>
        </el-form-item>
        <el-form-item label="循环播放"><el-switch v-model="uploadForm.loop" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="uploadForm.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="submitUpload">上传到 RustFS</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="packVisible" title="序列帧 ZIP 转 PAG" width="620px" :close-on-click-modal="!packing">
      <el-alert title="ZIP 内的 PNG/JPG 帧按文件名末尾数字排序，要求格式和尺寸一致" type="info" :closable="false" style="margin-bottom: 16px" />
      <el-form label-width="100px">
        <el-form-item label="动作名称" required><el-input v-model="packForm.actionName" placeholder="如 待机、讲解、挥手" /></el-form-item>
        <el-form-item label="展览号" required><el-input-number v-model="packForm.exhibitId" :min="1" style="width: 220px" /></el-form-item>
        <el-form-item label="帧率"><el-input-number v-model="packForm.fps" :min="1" :max="60" style="width: 220px" /><span class="form-tip"> 1～60，默认 25</span></el-form-item>
        <el-form-item label="循环播放"><el-switch v-model="packForm.loop" /></el-form-item>
        <el-form-item label="序列帧 ZIP" required>
          <el-upload
            v-model:file-list="packFiles"
            accept=".zip"
            :auto-upload="false"
            :limit="1"
            :on-change="onZipChange"
            :on-remove="() => (selectedZip = null)"
            style="width: 100%"
          >
            <el-button>选择 ZIP 文件</el-button>
            <span class="form-tip" style="margin-left: 10px">不超过 200MB</span>
          </el-upload>
        </el-form-item>
      </el-form>
      <el-alert v-if="packResult && !packResult.converted" title="未生成 PAG，请检查 PAGConvertor 配置" type="warning" :closable="false">
        <a :href="packResult.fileUrl" target="_blank">下载序列帧结果 ZIP</a>
        <div v-for="warning in packResult.warnings" :key="warning" class="form-tip">{{ warning }}</div>
      </el-alert>
      <template #footer>
        <el-button :disabled="packing" @click="packVisible = false">关闭</el-button>
        <el-button type="primary" :loading="packing" @click="submitPack">{{ packing ? '正在转换并上传…' : '开始打包' }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" title="编辑数字人" width="520px">
      <el-form label-width="90px">
        <el-form-item label="名称" required><el-input v-model="editForm.name" /></el-form-item>
        <el-form-item label="循环播放"><el-switch v-model="editForm.loopPlay" /></el-form-item>
        <el-form-item label="启用"><el-switch v-model="editForm.enabled" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="editForm.remark" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="previewVisible"
      :title="currentAvatar ? `数字人预览 · ${currentAvatar.name}` : '数字人预览'"
      width="780px"
      destroy-on-close
      @closed="destroyPreview"
    >
      <div v-loading="previewLoading" class="preview-stage">
        <canvas v-show="!previewError" ref="pagCanvas" class="pag-canvas"></canvas>
        <div v-if="previewError" class="preview-error">
          <el-alert type="error" :title="previewError" :closable="false" />
          <el-button style="margin-top: 12px" @click="loadPreview">重新加载</el-button>
        </div>
      </div>
      <div class="preview-meta">
        <span v-if="previewInfo.width">{{ previewInfo.width }}×{{ previewInfo.height }}</span>
        <span v-if="previewInfo.duration">{{ previewInfo.duration.toFixed(2) }} 秒</span>
        <span v-if="previewInfo.frameRate">{{ previewInfo.frameRate }} FPS</span>
        <span>{{ currentAvatar ? formatSize(currentAvatar.fileSize) : '' }}</span>
      </div>
      <div class="preview-controls">
        <el-button type="primary" :disabled="previewLoading || !!previewError" @click="togglePlay">{{ playing ? '暂停' : '播放' }}</el-button>
        <el-button :disabled="previewLoading || !!previewError" @click="replay">重新播放</el-button>
        <span class="control-label">循环播放</span><el-switch v-model="previewLoop" @change="changeRepeat" />
        <el-button v-if="currentAvatar" text type="primary" @click="download(currentAvatar)">下载 PAG</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { PAGInit } from 'libpag'
import { avatarApi } from '@/api/avatar'
import { formatSize } from '@/utils/format'

const avatars = ref([])
const loading = ref(false)
const keyword = ref('')
const storageStatus = ref(null)
const testingStorage = ref(false)
const filteredAvatars = computed(() => {
  const value = keyword.value.trim().toLowerCase()
  if (!value) return avatars.value
  return avatars.value.filter((item) => `${item.name} ${item.fileName}`.toLowerCase().includes(value))
})

const uploadVisible = ref(false)
const uploading = ref(false)
const uploadFiles = ref([])
const selectedPag = ref(null)
const uploadForm = reactive({ name: '', loop: true, remark: '' })
const packVisible = ref(false)
const packing = ref(false)
const packFiles = ref([])
const selectedZip = ref(null)
const packResult = ref(null)
const packForm = reactive({ actionName: '', exhibitId: 1, fps: 25, loop: true })
const editVisible = ref(false)
const saving = ref(false)
const editForm = reactive({ id: null, name: '', loopPlay: true, enabled: true, remark: '' })

const previewVisible = ref(false)
const previewLoading = ref(false)
const previewError = ref('')
const currentAvatar = ref(null)
const pagCanvas = ref(null)
const previewLoop = ref(true)
const playing = ref(false)
const previewInfo = reactive({ width: 0, height: 0, duration: 0, frameRate: 0 })
let pagModulePromise = null
let pagView = null
let previewSequence = 0

async function load() {
  loading.value = true
  try {
    avatars.value = await avatarApi.list()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function testStorage() {
  testingStorage.value = true
  try {
    storageStatus.value = await avatarApi.testStorage()
    ElMessage[storageStatus.value.connected ? 'success' : 'error'](storageStatus.value.message)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    testingStorage.value = false
  }
}

function openUpload() {
  Object.assign(uploadForm, { name: '', loop: true, remark: '' })
  uploadFiles.value = []
  selectedPag.value = null
  uploadVisible.value = true
}

function onPagChange(file) {
  selectedPag.value = file.raw
  if (!uploadForm.name && file.name) uploadForm.name = file.name.replace(/\.pag$/i, '')
}

async function submitUpload() {
  if (!selectedPag.value) return ElMessage.warning('请选择 PAG 文件')
  if (!/\.pag$/i.test(selectedPag.value.name)) return ElMessage.warning('只支持 .pag 文件')
  uploading.value = true
  try {
    const saved = await avatarApi.upload(selectedPag.value, uploadForm)
    uploadVisible.value = false
    ElMessage.success('PAG 已上传到 RustFS')
    await load()
    openPreview(saved)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    uploading.value = false
  }
}

function openPack() {
  Object.assign(packForm, { actionName: '', exhibitId: 1, fps: 25, loop: true })
  packFiles.value = []
  selectedZip.value = null
  packResult.value = null
  packVisible.value = true
}

function onZipChange(file) {
  selectedZip.value = file.raw
}

async function submitPack() {
  if (!packForm.actionName.trim() || !packForm.exhibitId) return ElMessage.warning('请填写动作名称和展览号')
  if (!selectedZip.value) return ElMessage.warning('请选择序列帧 ZIP')
  packing.value = true
  packResult.value = null
  try {
    const result = await avatarApi.pack(selectedZip.value, packForm)
    packResult.value = result
    if (!result.converted || !result.actionId) {
      ElMessage.warning('序列帧已整理，但未生成 PAG')
      return
    }
    packVisible.value = false
    ElMessage.success('序列帧已转为 PAG 并上传到 RustFS')
    await load()
    const saved = avatars.value.find((item) => String(item.id) === String(result.actionId))
    if (saved) openPreview(saved)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    packing.value = false
  }
}

function openEdit(item) {
  Object.assign(editForm, {
    id: item.id, name: item.name, loopPlay: item.loopPlay !== false,
    enabled: item.enabled !== false, remark: item.remark || ''
  })
  editVisible.value = true
}

async function saveEdit() {
  saving.value = true
  try {
    await avatarApi.update(editForm.id, editForm)
    editVisible.value = false
    ElMessage.success('保存成功')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function remove(item) {
  try {
    await ElMessageBox.confirm(`删除「${item.name}」将同时删除 RustFS 中的 PAG、ZIP 和封面，是否继续？`, '删除数字人', { type: 'warning' })
    await avatarApi.remove(item.id)
    ElMessage.success('删除成功')
    await load()
  } catch (e) {
    if (e !== 'cancel' && e?.message) ElMessage.error(e.message)
  }
}

function download(item) {
  const link = document.createElement('a')
  link.href = item.downloadUrl
  link.download = item.fileName || `${item.name}.pag`
  document.body.appendChild(link)
  link.click()
  link.remove()
}

async function openPreview(item) {
  destroyPreview()
  currentAvatar.value = item
  previewLoop.value = item.loopPlay !== false
  previewVisible.value = true
  await nextTick()
  await loadPreview()
}

async function initPag() {
  if (!pagModulePromise) {
    pagModulePromise = PAGInit({ locateFile: () => '/libpag.wasm' })
  }
  return pagModulePromise
}

async function loadPreview() {
  if (!currentAvatar.value || !pagCanvas.value) return
  const sequence = ++previewSequence
  previewLoading.value = true
  previewError.value = ''
  playing.value = false
  try {
    const [PAG, response] = await Promise.all([initPag(), fetch(currentAvatar.value.contentUrl)])
    if (!response.ok) throw new Error(`PAG 文件读取失败（HTTP ${response.status}）`)
    const buffer = await response.arrayBuffer()
    const pagFile = await PAG.PAGFile.load(buffer)
    if (sequence !== previewSequence) return
    const canvas = pagCanvas.value
    canvas.width = pagFile.width()
    canvas.height = pagFile.height()
    pagView = await PAG.PAGView.init(pagFile, canvas, { firstFrame: true, useScale: true })
    if (!pagView) throw new Error('PAG 播放器初始化失败')
    pagView.setRepeatCount(previewLoop.value ? 0 : 1)
    pagView.addListener('onAnimationStart', () => { playing.value = true })
    pagView.addListener('onAnimationEnd', () => { playing.value = false })
    Object.assign(previewInfo, {
      width: pagFile.width(), height: pagFile.height(),
      duration: pagFile.duration() / 1000000, frameRate: Math.round(pagFile.frameRate())
    })
    await pagView.play()
  } catch (e) {
    previewError.value = e.message || 'PAG 预览失败，请确认文件格式正确'
  } finally {
    if (sequence === previewSequence) previewLoading.value = false
  }
}

async function togglePlay() {
  if (!pagView) return
  if (pagView.isPlaying) {
    pagView.pause()
    playing.value = false
  } else {
    await pagView.play()
    playing.value = true
  }
}

async function replay() {
  if (!pagView) return
  await pagView.stop()
  pagView.setProgress(0)
  await pagView.play()
}

function changeRepeat(loop) {
  if (pagView) pagView.setRepeatCount(loop ? 0 : 1)
}

function destroyPreview() {
  previewSequence++
  if (pagView) {
    try {
      pagView.stop()
      pagView.destroy()
    } catch (e) {
      // 已销毁的播放器无需重复处理
    }
    pagView = null
  }
  playing.value = false
  Object.assign(previewInfo, { width: 0, height: 0, duration: 0, frameRate: 0 })
}

function formatTime(value) {
  return value ? new Date(value).toLocaleDateString('zh-CN') : '-'
}

load()
onBeforeUnmount(destroyPreview)
</script>

<style scoped>
.avatar-body { display: flex; flex-direction: column; overflow: hidden; padding: 14px 20px; }
.storage-alert { margin-bottom: 12px; flex-shrink: 0; }
.avatar-toolbar { display: flex; align-items: center; gap: 12px; margin-bottom: 14px; flex-shrink: 0; }
.avatar-list { flex: 1; min-height: 0; overflow: auto; }
.avatar-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 14px; }
.avatar-card { background: #fff; border: 1px solid var(--border); border-radius: 12px; overflow: hidden; transition: .18s; }
.avatar-card:hover { border-color: #c9c5fb; box-shadow: 0 8px 24px rgba(45, 42, 100, .08); }
.avatar-stage { height: 180px; background: #141827; position: relative; display: flex; align-items: center; justify-content: center; cursor: pointer; overflow: hidden; }
.avatar-stage img { width: 100%; height: 100%; object-fit: contain; }
.pag-placeholder { color: #fff; display: flex; flex-direction: column; align-items: center; gap: 8px; }
.pag-placeholder strong { font-size: 34px; letter-spacing: 5px; color: #aaa5ff; }
.pag-placeholder span { color: #9aa1b5; font-size: 12px; }
.source-badge { position: absolute; top: 10px; right: 10px; padding: 3px 8px; border-radius: 6px; background: rgba(0,0,0,.48); color: #fff; font-size: 11px; }
.avatar-info { padding: 12px 14px 8px; }
.avatar-name { font-size: 15px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.avatar-file { color: var(--text-secondary); font-size: 12px; margin-top: 5px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.avatar-meta { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 10px; color: #606775; font-size: 12px; }
.avatar-bottom { display: flex; justify-content: space-between; align-items: center; margin-top: 10px; }
.avatar-actions { border-top: 1px solid var(--border); padding: 8px 10px; display: flex; align-items: center; }
.avatar-actions .el-button + .el-button { margin-left: 4px; }
.upload-tip { padding: 24px 10px 8px; color: var(--text); }
.preview-stage { height: 470px; display: flex; align-items: center; justify-content: center; overflow: hidden; border-radius: 10px; background-color: #151824; background-image: radial-gradient(#34394d 1px, transparent 1px); background-size: 18px 18px; }
.pag-canvas { display: block; max-width: 100%; max-height: 100%; width: auto; height: auto; }
.preview-error { width: 80%; text-align: center; }
.preview-meta { display: flex; justify-content: center; gap: 18px; color: var(--text-secondary); font-size: 12px; padding: 12px 0 4px; }
.preview-controls { display: flex; align-items: center; justify-content: center; gap: 10px; padding-top: 10px; }
.control-label { margin-left: 12px; color: var(--text-secondary); font-size: 13px; }
@media (max-width: 900px) { .preview-stage { height: 360px; } .avatar-grid { grid-template-columns: 1fr; } }
</style>
