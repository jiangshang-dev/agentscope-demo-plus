<template>
  <div class="app-demo-page">
    <div v-if="loading" class="app-demo-loading">
      <div class="app-demo-loading-icon">AI</div>
      <div>正在加载应用…</div>
    </div>

    <div v-else-if="error" class="app-demo-error">
      <el-result icon="warning" title="应用暂不可用" :sub-title="error">
        <template #extra>
          <el-button type="primary" @click="loadDemo">重新加载</el-button>
          <el-button @click="router.push('/')">返回应用管理</el-button>
        </template>
      </el-result>
    </div>

    <ChatView
      v-else-if="app"
      :app-id="app.id"
      :preview="false"
      :embedded="false"
      :app-config="app"
    />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { appsApi } from '@/api/application'
import ChatView from './ChatView.vue'

const route = useRoute()
const router = useRouter()
const app = ref(null)
const loading = ref(true)
const error = ref('')

onMounted(loadDemo)

async function loadDemo() {
  loading.value = true
  error.value = ''
  try {
    const result = await appsApi.demo(route.params.id, false)
    if (!result.published) throw new Error('应用尚未发布，请发布后再访问演示页面')
    app.value = result
  } catch (e) {
    app.value = null
    error.value = e.message || '应用不存在、未发布或已下线'
  } finally {
    loading.value = false
  }
}
</script>
