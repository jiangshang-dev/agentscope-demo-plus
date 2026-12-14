<template>
  <div class="page app-editor-page">
    <div class="page-header app-editor-header">
      <div class="app-editor-title-wrap">
        <el-button class="app-back-button" text @click="goBack">‹ 返回</el-button>
        <div class="app-editor-title-divider"></div>
        <div>
          <div class="app-editor-name-row">
            <span class="page-title">{{ form.name || '应用编排' }}</span>
            <el-tag size="small" :type="form.published ? 'success' : 'info'" effect="light">
              {{ form.published ? '已发布' : '草稿' }}
            </el-tag>
          </div>
          <div class="page-sub">编排应用能力与知识，右侧可实时验证对话效果</div>
        </div>
      </div>
      <div class="page-actions">
        <el-button :loading="saving" @click="save()">保存</el-button>
        <el-button v-if="!form.published" type="primary" :loading="publishing" @click="publish">发布</el-button>
        <el-button v-else type="primary" @click="openDemo">演示</el-button>
      </div>
    </div>

    <div v-if="loadError" class="app-load-error">
      <el-result icon="error" title="应用加载失败" :sub-title="loadError">
        <template #extra><el-button type="primary" @click="router.push('/')">返回应用管理</el-button></template>
      </el-result>
    </div>

    <div v-else v-loading="loading" class="app-editor-workspace">
      <aside class="app-config-pane">
        <el-form label-position="top" class="app-config-form" @submit.prevent>
          <section class="config-section">
            <div class="config-section-title">基础信息</div>
            <div class="config-section-sub">名称与描述会展示在应用卡片和演示页面中</div>
            <el-form-item label="应用名称" required>
              <el-input v-model="form.name" maxlength="60" placeholder="请输入应用名称" />
            </el-form-item>
            <el-form-item label="应用描述">
              <el-input
                v-model="form.description"
                type="textarea"
                :rows="3"
                maxlength="300"
                placeholder="介绍应用的用途与适用场景"
              />
            </el-form-item>
          </section>

          <section class="config-section">
            <div class="config-section-title">对话设定</div>
            <div class="config-section-sub">通过提示词明确角色、任务边界与回答风格</div>
            <el-form-item label="提示词">
              <el-input
                v-model="form.sysPrompt"
                type="textarea"
                :rows="7"
                placeholder="例如：你是一名专业的产品顾问，请根据知识库资料准确回答……"
              />
            </el-form-item>
            <el-form-item label="开场白">
              <el-input
                v-model="form.opening"
                type="textarea"
                :rows="4"
                placeholder="新会话开始时向用户展示的欢迎语"
              />
            </el-form-item>
            <el-form-item label="预设问题">
              <div class="preset-question-list">
                <div v-for="(_, index) in form.presetQuestions" :key="index" class="preset-question-row">
                  <el-input v-model="form.presetQuestions[index]" placeholder="输入一个常见问题" />
                  <el-button text type="danger" @click="form.presetQuestions.splice(index, 1)">删除</el-button>
                </div>
                <el-button class="preset-add-button" plain @click="form.presetQuestions.push('')">＋ 添加预设问题</el-button>
                <div class="form-tip">预设问题会展示在空会话中，用户点击即可直接发送。</div>
              </div>
            </el-form-item>
          </section>

          <section class="config-section">
            <div class="config-section-title">模型与知识</div>
            <div class="config-section-sub">选择应用专属模型，并补充可引用的领域资料</div>
            <el-form-item label="AI 模型">
              <el-select v-model="form.modelId" style="width: 100%" placeholder="默认模型">
                <el-option label="默认模型" value="" />
                <el-option v-for="model in models" :key="model.id" :label="model.name" :value="model.id" />
              </el-select>
              <div class="form-tip">留空使用系统当前激活的默认 Chat 模型，应用内不可临时切换。</div>
            </el-form-item>
            <el-form-item label="知识库">
              <el-select
                v-model="form.kbIds"
                multiple
                collapse-tags
                collapse-tags-tooltip
                style="width: 100%"
                placeholder="选择需要关联的知识库"
              >
                <el-option v-for="kb in knowledgeBases" :key="kb.id" :label="kb.name" :value="kb.id" />
              </el-select>
              <div class="form-tip">可选择多个知识库，回答时结合命中的资料生成内容。</div>
            </el-form-item>
            <el-form-item label="关联流程">
              <el-select v-model="form.workflowId" clearable style="width: 100%" placeholder="不关联流程">
                <el-option label="不关联流程" value="" />
                <el-option v-for="workflow in workflows" :key="workflow.id" :label="workflow.name" :value="workflow.id" />
              </el-select>
              <div class="form-tip">关联流程后每轮先执行流程，再由应用模型结合知识库资料生成回复</div>
            </el-form-item>
          </section>
        </el-form>
      </aside>

      <main class="app-preview-panel">
        <div class="app-preview-header">
          <div>
            <div class="app-preview-title">实时预览</div>
            <div class="muted">使用应用隔离的会话测试实际回答效果</div>
          </div>
          <span class="preview-model">{{ previewConfig?.modelName || '默认模型' }}</span>
        </div>
        <div v-if="dirty" class="preview-unsaved-bar">
          <span>配置已修改，保存后预览才会使用最新设置。</span>
          <el-button size="small" type="primary" text :loading="saving" @click="saveAndRefresh">保存并刷新预览</el-button>
        </div>
        <div v-if="previewConfig" class="app-preview-chat">
          <ChatView
            :key="previewKey"
            :app-id="appId"
            :preview="true"
            :embedded="true"
            :app-config="previewConfig"
          />
        </div>
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { appsApi } from '@/api/application'
import { kbApi } from '@/api/knowledge'
import { modelsApi } from '@/api/model'
import { workflowApi } from '@/api/workflow'
import ChatView from './ChatView.vue'

const route = useRoute()
const router = useRouter()
const appId = route.params.id
const loading = ref(true)
const saving = ref(false)
const publishing = ref(false)
const loadError = ref('')
const models = ref([])
const knowledgeBases = ref([])
const workflows = ref([])
const previewConfig = ref(null)
const previewKey = ref(0)
const savedSnapshot = ref('')
const form = reactive({
  name: '',
  description: '',
  modelId: '',
  sysPrompt: '',
  opening: '',
  presetQuestions: [],
  kbIds: [],
  workflowId: '',
  published: false
})

const dirty = computed(() => Boolean(savedSnapshot.value) && savedSnapshot.value !== JSON.stringify(savePayload()))

onMounted(loadEditor)

async function loadEditor() {
  loading.value = true
  loadError.value = ''
  const results = await Promise.allSettled([
    appsApi.detail(appId),
    modelsApi.list('chat', true),
    kbApi.list(),
    workflowApi.list()
  ])
  if (results[0].status === 'rejected') {
    loadError.value = results[0].reason?.message || '请求失败'
    loading.value = false
    return
  }
  models.value = results[1].status === 'fulfilled' ? results[1].value || [] : []
  knowledgeBases.value = results[2].status === 'fulfilled' ? results[2].value || [] : []
  workflows.value = results[3].status === 'fulfilled' ? results[3].value || [] : []
  applyConfig(results[0].value)
  loading.value = false
}

function applyConfig(app) {
  form.name = app.name || ''
  form.description = app.description || ''
  form.modelId = app.modelId ?? ''
  form.sysPrompt = app.sysPrompt || ''
  form.opening = app.opening || ''
  form.presetQuestions = [...(app.presetQuestions || [])]
  form.kbIds = [...(app.kbIds || [])]
  form.workflowId = app.workflowId ?? ''
  form.published = Boolean(app.published)
  previewConfig.value = {
    ...app,
    presetQuestions: [...(app.presetQuestions || [])],
    kbIds: [...(app.kbIds || [])]
  }
  savedSnapshot.value = JSON.stringify(savePayload())
}

function savePayload() {
  return {
    name: form.name.trim(),
    description: form.description.trim(),
    modelId: form.modelId === '' || form.modelId === null ? null : Number(form.modelId),
    sysPrompt: form.sysPrompt,
    opening: form.opening,
    presetQuestions: form.presetQuestions.map((item) => item.trim()).filter(Boolean),
    kbIds: form.kbIds.map(Number),
    workflowId: form.workflowId === '' || form.workflowId === null ? null : Number(form.workflowId)
  }
}

async function save(message = '配置已保存，预览已刷新') {
  if (!form.name.trim()) {
    ElMessage.warning('请输入应用名称')
    return false
  }
  saving.value = true
  try {
    const app = await appsApi.update(appId, savePayload())
    applyConfig(app)
    previewKey.value += 1
    ElMessage.success(message)
    return true
  } catch (e) {
    ElMessage.error(e.message)
    return false
  } finally {
    saving.value = false
  }
}

function saveAndRefresh() {
  save()
}

async function publish() {
  if (dirty.value) {
    const saved = await save('配置已保存，正在发布')
    if (!saved) return
  }
  publishing.value = true
  try {
    const app = await appsApi.publish(appId, true)
    applyConfig(app)
    previewKey.value += 1
    ElMessage.success('应用发布成功')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    publishing.value = false
  }
}

function openDemo() {
  if (!form.published) return
  if (dirty.value) ElMessage.info('演示将展示最近一次保存的配置')
  const href = router.resolve({ name: 'app-demo', params: { id: appId } }).href
  window.open(href, '_blank')
}

async function goBack() {
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('当前修改尚未保存，确认离开编排页？', '未保存的修改', {
        type: 'warning',
        confirmButtonText: '离开',
        cancelButtonText: '继续编辑'
      })
    } catch (e) {
      return
    }
  }
  router.push('/')
}
</script>
