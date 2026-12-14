<template>
  <div class="page">
    <div class="page-header">
      <div>
        <div class="page-title">知识库</div>
        <div class="page-sub">
          上传文档后可选「Tika 纯文本」或「MinerU」解析，自动分块入库；工作流的「知识库检索」节点可直接引用
        </div>
      </div>
      <div class="page-actions">
        <el-button @click="helpVisible = true">使用说明</el-button>
        <el-button type="primary" @click="openKbDialog()">＋ 新建知识库</el-button>
      </div>
    </div>

    <div class="page-body">
      <aside class="side-list">
        <div
          v-for="kb in kbs"
          :key="kb.id"
          class="side-card"
          :class="{ active: currentKb && currentKb.id === kb.id }"
          @click="selectKb(kb.id)"
        >
          <div class="side-card-title">
            <span>{{ kb.name }}</span>
            <el-tag size="small" type="info" effect="plain">{{ kb.docCount }} 篇</el-tag>
          </div>
          <div class="side-card-sub">{{ kb.description || '暂无说明' }}</div>
          <div class="side-card-sub">分块 {{ kb.chunkCount }} · 向量：{{ kb.embeddingModelName }}</div>
        </div>
        <div v-if="!kbs.length" class="empty">暂无知识库<br />点击右上角「新建知识库」开始</div>
      </aside>

      <div class="main-pane">
        <div class="main-toolbar" style="justify-content: space-between">
          <div>
            <div style="font-size: 15px; font-weight: 700">{{ currentKb ? currentKb.name : '未选择知识库' }}</div>
            <div class="muted" style="margin-top: 4px">
              {{
                currentKb
                  ? `分块 ${currentKb.chunkSize} 字 / 重叠 ${currentKb.chunkOverlap} 字 · 共 ${currentKb.chunkCount} 个分块`
                  : '请在左侧选择或新建一个知识库'
              }}
            </div>
          </div>
          <div v-if="currentKb" style="display: flex; gap: 8px">
            <el-button size="small" @click="openKbDialog(currentKb)">编辑</el-button>
            <el-button size="small" type="danger" plain @click="removeKb">删除知识库</el-button>
          </div>
        </div>

        <div class="main-toolbar">
          <el-select v-model="parseMode" size="small" style="width: 300px" :disabled="!currentKb">
            <el-option label="自动（PDF/图片 → MinerU，其它 → Tika）" value="auto" />
            <el-option label="Tika 纯文本解析" value="tika" />
            <el-option label="MinerU 解析（扫描件 / 复杂表格）" value="mineru" />
          </el-select>
          <input ref="fileInput" type="file" multiple hidden @change="onFilesSelected" />
          <el-button type="primary" size="small" :disabled="!currentKb" @click="fileInput && fileInput.click()">
            上传并解析
          </el-button>
          <el-button size="small" :disabled="!currentKb" @click="loadDocs">刷新</el-button>
          <span class="muted">{{ uploadTip }}</span>
        </div>

        <div class="table-wrap">
          <el-table :data="docs" size="small" height="100%" empty-text="暂无文档">
            <el-table-column prop="name" label="文档名称" min-width="220" show-overflow-tooltip />
            <el-table-column label="解析方式" width="110">
              <template #default="{ row }">{{ parserLabel(row) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="120">
              <template #default="{ row }">
                <el-tag size="small" :type="statusType(row.status)">{{ row.statusLabel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="chunkCount" label="分块" width="80" />
            <el-table-column prop="charCount" label="字符数" width="100" />
            <el-table-column label="操作" width="200" fixed="right">
              <template #default="{ row }">
                <el-button size="small" text type="primary" :disabled="row.status !== 'SUCCESS'" @click="showDoc(row)">
                  详情
                </el-button>
                <el-button size="small" text @click="reparse(row)">重新解析</el-button>
                <el-button size="small" text type="danger" @click="removeDoc(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="search-panel">
          <div style="display: flex; gap: 8px">
            <el-input
              v-model="searchQuery"
              size="small"
              placeholder="输入问题测试检索效果，例如：表格里第三列是什么"
              :disabled="!currentKb"
              @keyup.enter="doSearch"
            />
            <el-button size="small" :disabled="!currentKb" @click="doSearch">检索测试</el-button>
          </div>
          <div v-if="searchResult" style="margin-top: 10px">
            <div class="muted">
              {{ searchModeLabel }} · 命中 {{ searchResult.hits.length }} 条 · 共
              {{ searchResult.totalChunks }} 个分块 · {{ searchResult.elapsedMs }}ms
            </div>
            <div v-for="(hit, index) in searchResult.hits" :key="index" class="hit">
              <div class="hit-meta">{{ hit.docName }} · 第 {{ hit.seq }} 块 · 得分 {{ hit.score }}</div>
              {{ hit.content }}
            </div>
            <div v-if="!searchResult.hits.length" class="muted" style="margin-top: 8px">没有命中片段</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 知识库表单 -->
    <el-dialog v-model="kbDialogVisible" :title="kbForm.id ? '编辑知识库' : '新建知识库'" width="560px">
      <el-form label-width="110px">
        <el-form-item label="知识库名称" required>
          <el-input v-model="kbForm.name" placeholder="如 产品手册" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="kbForm.description" type="textarea" :rows="2" placeholder="这个知识库放什么内容" />
        </el-form-item>
        <el-form-item label="向量模型">
          <el-select v-model="kbForm.embeddingModelId" clearable placeholder="不指定（用默认 Embedding 模型）" style="width: 100%">
            <el-option v-for="m in embeddingModels" :key="m.id" :label="m.name" :value="m.id" />
          </el-select>
          <div class="form-tip">未配置 Embedding 模型时，检索自动使用关键词匹配，功能仍可用。</div>
        </el-form-item>
        <el-form-item label="分块长度">
          <el-input-number v-model="kbForm.chunkSize" :min="100" :max="4000" :step="100" />
        </el-form-item>
        <el-form-item label="分块重叠">
          <el-input-number v-model="kbForm.chunkOverlap" :min="0" :max="1000" :step="20" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="kbDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveKb">保存</el-button>
      </template>
    </el-dialog>

    <!-- 文档详情 -->
    <el-dialog v-model="docDialogVisible" :title="`文档详情 - ${docDetail?.doc?.name || ''}`" width="900px">
      <div v-if="docDetail">
        <div class="muted" style="margin-bottom: 10px">
          {{ parserLabel(docDetail.doc) }} · {{ docDetail.doc.charCount }} 字 ·
          {{ docDetail.doc.chunkCount }} 个分块 · 耗时 {{ docDetail.doc.elapsedMs }}ms
        </div>
        <el-tabs>
          <el-tab-pane label="解析正文">
            <div class="markdown-body" v-html="renderMarkdown(docDetail.contentMd)"></div>
          </el-tab-pane>
          <el-tab-pane :label="`分块（${docDetail.chunks.length}）`">
            <div v-for="chunk in docDetail.chunks" :key="chunk.id" class="hit">
              <div class="hit-meta">
                第 {{ chunk.seq }} 块 · {{ chunk.length }} 字 · {{ chunk.embedded ? '已向量化' : '未向量化' }}
              </div>
              {{ chunk.content }}
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-dialog>

    <!-- 使用说明 -->
    <el-drawer v-model="helpVisible" title="知识库使用说明" size="520px">
      <div class="help-body">
        <h4>一、两种解析方式</h4>
        <p><b>Tika 纯文本</b>：快、无外部依赖，适合 Word / TXT / Markdown / 有文字层的 PDF。不保留版式，扫描件可能为空。</p>
        <p><b>MinerU</b>：适合扫描件、双栏论文、复杂表格，表格会转成 Markdown 文本（tier=basic）。仅支持 PDF 与图片。</p>
        <p><b>自动</b>：PDF / 图片优先 MinerU，失败自动回落 Tika；其它格式直接用 Tika。</p>
        <h4>二、状态与处理</h4>
        <ul>
          <li>待解析 → 解析中 → 解析成功 / 解析失败（失败会显示原因）。</li>
          <li>解析成功后会按分块长度切分；配置了 Embedding 模型时同时写入向量。</li>
          <li>「表格没解析出来」时用 MinerU 重新解析。</li>
        </ul>
        <h4>三、检索测试</h4>
        <p>输入问题查看召回片段、来源、得分。有向量模型时走余弦相似度，否则自动退化为关键词检索。</p>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { kbApi } from '@/api/knowledge'
import { modelsApi } from '@/api/model'
import { renderMarkdown } from '@/utils/markdown'

const kbs = ref([])
const currentKb = ref(null)
const docs = ref([])
const parseMode = ref('auto')
const uploadTip = ref('')
const searchQuery = ref('')
const searchResult = ref(null)
const embeddingModels = ref([])
const fileInput = ref(null)
const kbDialogVisible = ref(false)
const docDialogVisible = ref(false)
const docDetail = ref(null)
const helpVisible = ref(false)
const saving = ref(false)
const kbForm = reactive({ id: null, name: '', description: '', embeddingModelId: null, chunkSize: 600, chunkOverlap: 100 })

let pollTimer = null

const searchModeLabel = computed(() => {
  const mode = searchResult.value?.mode
  return { vector: '向量检索', keyword: '关键词检索', empty: '知识库暂无分块' }[mode] || mode || ''
})

onMounted(async () => {
  await Promise.all([loadKbs(), loadEmbeddingModels()])
})

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer)
})

async function loadEmbeddingModels() {
  try {
    embeddingModels.value = await modelsApi.list('embedding', true)
  } catch (e) {
    /* 忽略 */
  }
}

async function loadKbs() {
  try {
    kbs.value = await kbApi.list()
    if (currentKb.value) {
      const fresh = kbs.value.find((item) => item.id === currentKb.value.id)
      currentKb.value = fresh || null
    }
    if (!currentKb.value && kbs.value.length) await selectKb(kbs.value[0].id)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function selectKb(id) {
  currentKb.value = kbs.value.find((item) => item.id === id) || null
  searchResult.value = null
  await loadDocs()
}

async function loadDocs() {
  if (!currentKb.value) return
  try {
    docs.value = await kbApi.documents(currentKb.value.id)
    const pending = docs.value.some((doc) => doc.status === 'PENDING' || doc.status === 'PARSING')
    if (pending) startPolling()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function startPolling() {
  if (pollTimer) return
  pollTimer = setInterval(async () => {
    if (!currentKb.value) return
    try {
      docs.value = await kbApi.documents(currentKb.value.id)
      if (!docs.value.some((doc) => doc.status === 'PENDING' || doc.status === 'PARSING')) {
        clearInterval(pollTimer)
        pollTimer = null
        await loadKbs()
      }
    } catch (e) {
      clearInterval(pollTimer)
      pollTimer = null
    }
  }, 2000)
}

function openKbDialog(kb) {
  Object.assign(kbForm, {
    id: kb ? kb.id : null,
    name: kb ? kb.name : '',
    description: kb ? kb.description : '',
    embeddingModelId: kb ? kb.embeddingModelId : null,
    chunkSize: kb ? kb.chunkSize : 600,
    chunkOverlap: kb ? kb.chunkOverlap : 100
  })
  kbDialogVisible.value = true
}

async function saveKb() {
  if (!kbForm.name.trim()) {
    ElMessage.warning('知识库名称必填')
    return
  }
  saving.value = true
  const payload = {
    name: kbForm.name.trim(),
    description: kbForm.description,
    embeddingModelId: kbForm.embeddingModelId,
    chunkSize: kbForm.chunkSize,
    chunkOverlap: kbForm.chunkOverlap
  }
  try {
    if (kbForm.id) await kbApi.update(kbForm.id, payload)
    else await kbApi.create(payload)
    kbDialogVisible.value = false
    ElMessage.success('保存成功')
    await loadKbs()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function removeKb() {
  if (!currentKb.value) return
  try {
    await ElMessageBox.confirm(`确认删除知识库「${currentKb.value.name}」及其全部文档？`, '提示', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await kbApi.remove(currentKb.value.id)
    currentKb.value = null
    docs.value = []
    ElMessage.success('已删除')
    await loadKbs()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function onFilesSelected(event) {
  const files = Array.from(event.target.files || [])
  event.target.value = ''
  if (!currentKb.value || !files.length) return
  for (let i = 0; i < files.length; i++) {
    uploadTip.value = `上传中 ${i + 1}/${files.length}：${files[i].name}`
    try {
      await kbApi.upload(currentKb.value.id, files[i], parseMode.value)
    } catch (e) {
      ElMessage.error(`上传失败 ${files[i].name}：${e.message}`)
    }
  }
  uploadTip.value = '上传完成，解析在后台进行…'
  await loadDocs()
  setTimeout(() => {
    uploadTip.value = ''
  }, 4000)
}

async function reparse(row) {
  try {
    const { value } = await ElMessageBox.prompt('输入解析方式：auto / tika / mineru', '重新解析', {
      inputValue: row.parseMode || 'auto'
    })
    await kbApi.reparse(row.id, value)
    ElMessage.success('已提交重新解析')
    await loadDocs()
  } catch (e) {
    if (e && e.message && e.message !== 'cancel') ElMessage.error(e.message)
  }
}

async function removeDoc(row) {
  try {
    await ElMessageBox.confirm(`确认删除文档「${row.name}」及其分块？`, '提示', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await kbApi.removeDocument(row.id)
    ElMessage.success('已删除')
    await loadDocs()
    await loadKbs()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function showDoc(row) {
  try {
    docDetail.value = await kbApi.document(row.id)
    docDialogVisible.value = true
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function doSearch() {
  if (!currentKb.value) return
  if (!searchQuery.value.trim()) {
    ElMessage.warning('请输入检索内容')
    return
  }
  try {
    searchResult.value = await kbApi.search(currentKb.value.id, {
      query: searchQuery.value.trim(),
      topK: 5,
      threshold: 0
    })
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function parserLabel(row) {
  if (!row) return '-'
  if (row.parserUsed) return row.parserUsed === 'mineru' ? 'MinerU' : 'Tika'
  return { auto: '自动', tika: 'Tika', mineru: 'MinerU' }[row.parseMode] || row.parseMode || '-'
}

function statusType(status) {
  return { SUCCESS: 'success', PARSING: 'primary', PENDING: 'info', FAILED: 'danger' }[status] || 'info'
}
</script>

<style scoped>
.markdown-body {
  max-height: 340px;
  overflow: auto;
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 12px;
  line-height: 1.8;
  background: #fff;
}
.help-body { line-height: 1.9; font-size: 13px; }
.help-body h4 { margin: 18px 0 6px; }
.help-body h4:first-child { margin-top: 0; }
</style>
