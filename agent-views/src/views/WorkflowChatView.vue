<template>
  <div class="page">
    <div class="page-header">
      <div>
        <div class="page-title">{{ workflow ? workflow.name : '工作流测试对话' }}</div>
        <div class="page-sub">
          流程编号 {{ workflowId }} · {{ workflow ? workflow.description || '按当前画布执行' : '加载中…' }}
        </div>
      </div>
      <div class="page-actions">
        <el-button @click="goBack">返回工作流</el-button>
      </div>
    </div>

    <div class="wfchat">
      <aside class="session-pane">
        <el-button type="primary" style="width: 100%; margin-bottom: 10px" @click="newSession">＋ 新会话</el-button>
        <div
          v-for="session in sessions"
          :key="session.id"
          class="session-item"
          :class="{ active: session.id === currentSessionId }"
          @click="selectSession(session.id)"
        >
          {{ session.title }}
        </div>
        <div v-if="!sessions.length" class="muted" style="padding: 8px">暂无会话</div>
      </aside>

      <div class="wfchat-main">
        <div ref="msgBox" class="wfchat-messages">
          <div v-if="!messages.length" class="empty">发送一条消息，即可按当前画布执行整条流程</div>
          <div v-for="(message, index) in messages" :key="index" class="msg-row" :class="message.role">
            <div class="msg-bubble">
              <div v-if="message.role === 'assistant'" v-html="renderMarkdown(message.content)"></div>
              <div v-else style="white-space: pre-wrap">{{ message.content }}</div>
              <span v-if="message.streaming" class="typing-cursor">▋</span>
              <div v-if="message.error" style="color: var(--danger); margin-top: 6px">
                执行失败：{{ message.error }}
              </div>

              <audio v-if="message.audioUrl" :src="message.audioUrl" controls style="width: 100%; margin-top: 8px" />

              <div v-if="message.steps && message.steps.length" class="steps">
                <el-collapse>
                  <el-collapse-item :title="`执行过程（${message.steps.length} 个节点）`">
                    <div v-for="(step, stepIndex) in message.steps" :key="stepIndex" class="hit">
                      <div class="hit-meta">
                        {{ step.title || step.nodeType }} ·
                        <el-tag
                          size="small"
                          :type="
                            step.status === 'SUCCESS'
                              ? 'success'
                              : step.status === 'RUNNING'
                                ? 'warning'
                                : step.status === 'SKIPPED'
                                  ? 'info'
                                  : 'danger'
                          "
                        >
                          {{ step.status }}
                        </el-tag>
                        · {{ step.elapsedMs }}ms
                      </div>
                      <div v-if="step.error" style="color: var(--danger)">错误：{{ step.error }}</div>
                      <div v-else class="muted" style="white-space: pre-wrap">输出：{{ step.output || '（空）' }}</div>
                    </div>
                  </el-collapse-item>
                </el-collapse>
              </div>
            </div>
          </div>
        </div>

        <div class="chat-input">
          <textarea
            v-model="input"
            rows="3"
            placeholder="输入问题，按当前画布检索知识库并回答（⌘/Ctrl + Enter 发送）"
            @keydown="onKeydown"
          ></textarea>
          <div class="chat-input-actions">
            <span class="muted">每次发送前会自动保存当前画布</span>
            <el-button type="primary" :loading="sending" @click="send">发送</el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { workflowApi } from '@/api/workflow'
import { renderMarkdown } from '@/utils/markdown'

const STORAGE_KEY = 'agentscope_wfchat_v2'

const route = useRoute()
const router = useRouter()
const workflowId = Number(route.params.id)

const workflow = ref(null)
const sessions = ref([])
const currentSessionId = ref('')
const input = ref('')
const sending = ref(false)
const msgBox = ref(null)

const messages = computed(() => currentSession.value?.messages || [])
const currentSession = computed(() => sessions.value.find((item) => item.id === currentSessionId.value) || null)

onMounted(async () => {
  loadSessions()
  try {
    workflow.value = await workflowApi.detail(workflowId)
  } catch (e) {
    ElMessage.error(e.message)
  }
  if (!sessions.value.length) newSession()
})

function loadSessions() {
  let all = []
  try {
    all = JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]')
  } catch (e) {
    all = []
  }
  sessions.value = all.filter((item) => item.workflowId === workflowId)
  if (!currentSessionId.value && sessions.value.length) {
    currentSessionId.value = sessions.value[sessions.value.length - 1].id
  }
}

function persistSessions() {
  let all = []
  try {
    all = JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]')
  } catch (e) {
    all = []
  }
  all = all.filter((item) => item.workflowId !== workflowId).concat(sessions.value)
  localStorage.setItem(STORAGE_KEY, JSON.stringify(all.slice(-30)))
}

function newSession() {
  const session = {
    id: `s-${Date.now().toString(36)}`,
    workflowId,
    title: '新会话',
    messages: []
  }
  sessions.value.push(session)
  currentSessionId.value = session.id
  persistSessions()
}

function selectSession(id) {
  currentSessionId.value = id
}

function goBack() {
  router.push('/workflow')
}

async function send() {
  const text = input.value.trim()
  if (!text || sending.value) return
  const session = currentSession.value
  if (!session) {
    newSession()
    return
  }
  sending.value = true
  input.value = ''
  session.messages.push({ role: 'user', content: text })
  if (session.title === '新会话') {
    session.title = text.length > 16 ? text.slice(0, 16) + '…' : text
  }
  persistSessions()
  scrollToBottom()

  const history = session.messages
    .filter((item) => item.role === 'user' || item.role === 'assistant')
    .slice(-11, -1)
    .map((item) => ({ role: item.role, content: item.content }))

  const reply = reactive({
    role: 'assistant',
    content: '',
    audioUrl: null,
    steps: [],
    streaming: true,
    error: ''
  })
  session.messages.push(reply)
  scrollToBottom()

  const source = new EventSource(workflowApi.chatStreamUrl(workflowId, text, history))
  let settled = false

  const finish = () => {
    if (settled) return
    settled = true
    source.close()
    reply.streaming = false
    sending.value = false
    if (!reply.content && !reply.error) reply.content = '（无输出）'
    persistSessions()
    scrollToBottom()
  }

  source.addEventListener('NODE_START', (event) => {
    const data = JSON.parse(event.data)
    reply.steps.push({
      nodeId: data.nodeId,
      nodeType: data.nodeType,
      title: data.title,
      status: 'RUNNING',
      elapsedMs: 0
    })
    scrollToBottom()
  })

  source.addEventListener('TEXT_DELTA', (event) => {
    const data = JSON.parse(event.data)
    reply.content += data.delta || ''
    scrollToBottom()
  })

  source.addEventListener('ANSWER', (event) => {
    const result = JSON.parse(event.data)
    if (result.answer) reply.content = result.answer
    reply.audioUrl = result.audioUrl || null
    reply.steps = result.steps || reply.steps
    if (result.status === 'FAILED') {
      reply.error = result.answer || '执行失败'
      reply.content = ''
    }
    finish()
  })

  source.addEventListener('ERROR', (event) => {
    let message = '执行失败'
    try {
      message = JSON.parse(event.data).message || message
    } catch (e) {
      // 忽略解析异常
    }
    reply.error = message
    finish()
  })

  source.onerror = () => {
    // 服务端已结束时 EventSource 会报错，正常关闭即可
    if (source.readyState === EventSource.CLOSED) finish()
  }
}

function onKeydown(event) {
  if (event.key === 'Enter' && (event.metaKey || event.ctrlKey)) {
    event.preventDefault()
    send()
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (msgBox.value) msgBox.value.scrollTop = msgBox.value.scrollHeight
  })
}
</script>
