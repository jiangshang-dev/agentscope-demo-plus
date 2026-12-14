<template>
  <div class="page app-manage-page">
    <div class="page-header app-manage-header">
      <div>
        <div class="page-title">应用管理</div>
        <div class="page-sub">创建并编排专属 AI 应用，关联知识库与工作流，发布后即可独立演示</div>
      </div>
    </div>

    <div class="app-manage-body">
      <div class="app-toolbar">
        <el-input
          v-model="keyword"
          class="app-search"
          placeholder="搜索应用名称或描述"
          clearable
          @keyup.enter="loadApps"
          @clear="loadApps"
        >
          <template #prefix><span class="search-symbol">⌕</span></template>
        </el-input>
        <el-select v-model="published" class="app-status-filter" placeholder="全部状态" @change="loadApps">
          <el-option label="全部状态" value="" />
          <el-option label="已发布" value="true" />
          <el-option label="草稿" value="false" />
        </el-select>
        <el-button type="primary" plain @click="loadApps">搜索</el-button>
      </div>

      <div v-loading="loading" class="app-grid-wrap" element-loading-text="正在加载应用">
        <div class="app-grid">
          <button class="app-create-card" type="button" @click="createVisible = true">
            <span class="app-create-plus">＋</span>
            <span class="app-create-title">创建应用</span>
            <span class="app-create-sub">从提示词、模型与知识开始编排</span>
          </button>

          <article v-for="app in apps" :key="app.id" class="app-card">
            <div class="app-card-main">
              <div class="app-card-top">
                <div class="app-card-identity">
                  <div class="app-card-icon" :class="`tone-${Number(app.id) % 4}`">AI</div>
                  <div class="app-card-heading">
                    <div class="app-card-name" :title="app.name">{{ app.name }}</div>
                    <el-tag size="small" effect="plain" type="primary">智能体</el-tag>
                  </div>
                </div>
                <span class="publish-state" :class="{ published: app.published }">
                  <i></i>{{ app.published ? '已发布' : '草稿' }}
                </span>
              </div>

              <p class="app-card-description">{{ app.description || '暂无描述，点击编排完善应用能力。' }}</p>

              <div class="app-card-relations">
                <div class="relation-item">
                  <span class="relation-icon">KB</span>
                  <span>知识库</span>
                  <b>{{ app.kbIds?.length || 0 }}</b>
                </div>
                <div class="relation-item">
                  <span class="relation-icon workflow">WF</span>
                  <span>关联流程</span>
                  <b>{{ app.workflowId ? 1 : 0 }}</b>
                </div>
              </div>
            </div>

            <div class="app-card-footer">
              <div class="app-card-actions">
                <el-button text type="primary" size="small" @click="editApp(app)">编排</el-button>
                <el-button
                  text
                  type="primary"
                  size="small"
                  :disabled="!app.published"
                  :title="app.published ? '在新窗口打开演示' : '发布后可演示'"
                  @click="openDemo(app)"
                >演示</el-button>
                <el-button text type="danger" size="small" @click="removeApp(app)">删除</el-button>
              </div>
              <el-dropdown trigger="click" @command="(command) => handleCommand(command, app)">
                <button class="app-more-button" type="button" aria-label="更多操作">···</button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item :command="app.published ? 'unpublish' : 'publish'">
                      {{ app.published ? '取消发布' : '发布应用' }}
                    </el-dropdown-item>
                    <el-dropdown-item command="copy">复制应用</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </article>
        </div>

        <div v-if="!loading && !apps.length" class="apps-empty">
          <el-empty :description="keyword || published ? '没有符合筛选条件的应用' : '还没有应用，点击左侧卡片创建第一个应用'" />
        </div>
      </div>
    </div>

    <el-dialog v-model="createVisible" title="创建应用" width="520px" :close-on-click-modal="false">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-position="top">
        <el-form-item label="应用名称" prop="name">
          <el-input v-model="createForm.name" maxlength="60" show-word-limit placeholder="请输入应用名称" />
        </el-form-item>
        <el-form-item label="应用描述" prop="description">
          <el-input
            v-model="createForm.description"
            type="textarea"
            :rows="4"
            maxlength="300"
            show-word-limit
            placeholder="简要介绍应用的用途与服务场景"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createApp">创建并编排</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { appsApi } from '@/api/application'

const router = useRouter()
const apps = ref([])
const loading = ref(false)
const keyword = ref('')
const published = ref('')
const createVisible = ref(false)
const creating = ref(false)
const createFormRef = ref(null)
const createForm = reactive({ name: '', description: '' })
const createRules = {
  name: [{ required: true, message: '请输入应用名称', trigger: 'blur' }]
}

onMounted(loadApps)

async function loadApps() {
  loading.value = true
  try {
    apps.value = await appsApi.list(keyword.value.trim(), published.value)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function createApp() {
  try {
    await createFormRef.value.validate()
  } catch (e) {
    return
  }
  creating.value = true
  try {
    const app = await appsApi.create({
      name: createForm.name.trim(),
      description: createForm.description.trim(),
      modelId: null,
      sysPrompt: '',
      opening: '',
      presetQuestions: [],
      kbIds: [],
      workflowId: null
    })
    createVisible.value = false
    createForm.name = ''
    createForm.description = ''
    ElMessage.success('应用创建成功')
    router.push({ name: 'app-editor', params: { id: app.id } })
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    creating.value = false
  }
}

function editApp(app) {
  router.push({ name: 'app-editor', params: { id: app.id } })
}

function openDemo(app) {
  if (!app.published) {
    ElMessage.info('请先发布应用')
    return
  }
  const href = router.resolve({ name: 'app-demo', params: { id: app.id } }).href
  window.open(href, '_blank')
}

async function handleCommand(command, app) {
  if (command === 'copy') {
    try {
      await appsApi.copy(app.id)
      ElMessage.success('应用已复制')
      loadApps()
    } catch (e) {
      ElMessage.error(e.message)
    }
    return
  }
  const target = command === 'publish'
  try {
    await appsApi.publish(app.id, target)
    app.published = target
    ElMessage.success(target ? '发布成功，现在可以打开演示' : '已取消发布')
    loadApps()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function removeApp(app) {
  try {
    await ElMessageBox.confirm(`删除后无法恢复，确认删除应用“${app.name}”？`, '删除应用', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch (e) {
    return
  }
  try {
    await appsApi.remove(app.id)
    apps.value = apps.value.filter((item) => item.id !== app.id)
    ElMessage.success('应用已删除')
  } catch (e) {
    ElMessage.error(e.message)
  }
}
</script>
