<template>
  <div
    class="page chat-view"
    :class="{
      'chat-embedded': embedded,
      'chat-standalone': isApp && !embedded,
      'chat-original': !isApp
    }"
  >
    <div v-if="!embedded && !isApp" class="page-header">
      <div>
        <div class="page-title">对话</div>
        <div class="page-sub">AgentScope 助手直接对话（不经过工作流），支持工具调用、思考过程与多模型切换</div>
      </div>
      <div class="page-actions">
        <el-select v-model="modelId" size="small" style="width: 200px" placeholder="默认模型">
          <el-option label="默认模型" value="" />
          <el-option v-for="m in chatModels" :key="m.id" :label="m.name" :value="String(m.id)" />
        </el-select>
        <el-button size="small" :disabled="!streaming" @click="stop">停止生成</el-button>
        <el-button size="small" :disabled="!currentId || streaming" @click="removeSession">删除会话</el-button>
      </div>
    </div>

    <div v-if="isApp && !embedded" class="standalone-chat-topbar">
      <div class="standalone-app-identity">
        <div class="standalone-app-icon">AI</div>
        <div>
          <div class="standalone-app-name">{{ appName }}</div>
          <div class="standalone-app-description">{{ appConfig.description || '智能问答应用' }}</div>
        </div>
      </div>
      <el-button type="primary" plain :loading="sessionBusy" :disabled="streaming" @click="newSession">
        ＋ 新建会话
      </el-button>
    </div>

    <div class="chat-layout">
      <aside v-if="!embedded" class="session-pane">
        <el-button
          v-if="!isApp"
          type="primary"
          style="width: 100%; margin-bottom: 10px"
          :loading="sessionBusy"
          :disabled="streaming"
          @click="newSession"
        >＋ 新对话</el-button>
        <div v-if="isApp" class="session-list-heading">
          <span>会话列表</span><span>{{ sessions.length }}</span>
        </div>
        <div
          v-for="session in sessions"
          :key="session.sessionId"
          class="session-item"
          :class="{ active: session.sessionId === currentId, disabled: streaming }"
          :title="session.title || '新对话'"
          @click="selectSession(session.sessionId)"
        >
          {{ session.title || '新对话' }}
        </div>
        <div v-if="!sessions.length" class="muted session-empty">暂无历史会话</div>
      </aside>

      <div class="chat-main">
        <div class="chat-head">
          <div class="chat-title">{{ embedded ? '预览对话' : currentTitle }}</div>
          <div class="chat-head-actions">
            <span class="muted">{{ streaming ? '生成中…' : '就绪' }}</span>
            <template v-if="isApp">
              <el-button v-if="embedded" size="small" text :disabled="streaming" @click="newSession">新会话</el-button>
              <el-button size="small" text :disabled="!streaming" @click="stop">停止</el-button>
              <el-button
                v-if="!embedded"
                size="small"
                text
                :disabled="!currentId || streaming"
                @click="removeSession"
              >删除</el-button>
            </template>
          </div>
        </div>

        <div ref="msgBox" class="chat-messages">
          <div v-if="!messages.length" class="chat-empty-state">
            <div class="chat-welcome-icon">AI</div>
            <div class="chat-welcome-name">{{ isApp ? appName : 'AgentScope 助手' }}</div>
            <div v-if="opening" class="chat-opening">{{ opening }}</div>
            <div v-else class="chat-empty-tip">输入一个问题开始对话</div>
            <div v-if="presetQuestions.length" class="preset-questions">
              <div class="preset-questions-label">你可以这样问</div>
              <button
                v-for="question in presetQuestions"
                :key="question"
                type="button"
                class="preset-question-button"
                :disabled="streaming || sessionBusy"
                @click="sendPreset(question)"
              >
                <span>{{ question }}</span><span class="preset-arrow">→</span>
              </button>
            </div>
          </div>

          <div v-for="(msg, index) in messages" :key="index" class="msg-row" :class="msg.role">
            <div class="msg-bubble">
              <div v-if="msg.role === 'assistant'" v-html="renderMarkdown(msg.content)"></div>
              <div v-else style="white-space: pre-wrap">{{ msg.content }}</div>

              <div v-if="msg.steps && msg.steps.length" class="steps">
                <div v-for="(step, stepIndex) in msg.steps" :key="stepIndex" class="step" :class="step.status">
                  <span class="step-dot"></span>
                  <span>{{ step.title }}</span>
                </div>
              </div>

              <div
                v-if="msg.role === 'assistant' && msg.content"
                class="message-speech-actions"
              >
                <el-button
                  size="small"
                  text
                  type="primary"
                  :loading="msg.speaking"
                  :disabled="isStreamingMessage(msg)"
                  @click="speak(msg)"
                >{{ msg.audioUrl ? '重新生成语音' : '生成语音' }}</el-button>
                <span v-if="msg.speechProvider" class="muted">{{ msg.speechProvider }}</span>
              </div>
              <audio
                v-if="msg.audioUrl"
                :src="msg.audioUrl"
                controls
                preload="none"
                class="message-audio"
              ></audio>
            </div>
          </div>

          <div v-if="needConfirm" class="panel chat-confirm-panel">
            <span>检测到需要确认的工具调用，是否继续？</span>
            <el-button size="small" type="primary" @click="confirmTools(true)">允许</el-button>
            <el-button size="small" @click="confirmTools(false)">拒绝</el-button>
          </div>
        </div>

        <div class="chat-input">
          <textarea
            v-model="input"
            :rows="embedded ? 2 : 3"
            placeholder="输入问题，Enter 发送，Shift + Enter 换行"
            @keydown="onKeydown"
          ></textarea>
          <div class="chat-input-actions">
            <span class="muted">{{ embedded ? 'Enter 发送 · Shift + Enter 换行' : '步骤中的思考/工具调用会自动汇总展示' }}</span>
            <el-button
              type="primary"
              :loading="streaming || sessionBusy"
              :disabled="!input.trim() || streaming"
              @click="send"
            >发送</el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { appsApi } from '@/api/application'
import { chatApi } from '@/api/chat'
import { modelsApi } from '@/api/model'
import { renderMarkdown } from '@/utils/markdown'

const props = defineProps({
  appId: { type: [Number, String], default: null },
  preview: { type: Boolean, default: false },
  embedded: { type: Boolean, default: false },
  appConfig: { type: Object, default: () => ({}) }
})

const SSE_EVENTS = [
  'INTENT',
  'THINKING_BLOCK_START',
  'THINKING_BLOCK_DELTA',
  'THINKING_BLOCK_END',
  'TEXT_BLOCK_DELTA',
  'TOOL_CALL_START',
  'TOOL_CALL_DELTA',
  'TOOL_CALL_END',
  'TOOL_RESULT_START',
  'TOOL_RESULT_TEXT_DELTA',
  'TOOL_RESULT_END',
  'REQUIRE_USER_CONFIRM',
  'AGENT_END',
  'ERROR'
]

const sessions = ref([])
const currentId = ref('')
const messages = ref([])
const input = ref('')
const streaming = ref(false)
const sessionBusy = ref(false)
const needConfirm = ref(false)
const chatModels = ref([])
const modelId = ref(localStorage.getItem('agentscope_chat_model') || '')
const msgBox = ref(null)

let eventSource = null
let currentMessage = null
let disposed = false

const isApp = computed(() => props.appId !== null && props.appId !== undefined && props.appId !== '')
const appName = computed(() => props.appConfig?.name || 'AI 应用')
const opening = computed(() => props.appConfig?.opening || '')
const presetQuestions = computed(() => (props.appConfig?.presetQuestions || []).filter((item) => item && item.trim()))
const currentTitle = computed(
  () => sessions.value.find((item) => item.sessionId === currentId.value)?.title || '新对话'
)

watch(modelId, (value) => localStorage.setItem('agentscope_chat_model', value))
watch(
  () => [props.appId, props.preview],
  () => {
    closeEventSource()
    sessions.value = []
    currentId.value = ''
    messages.value = []
    currentMessage = null
    streaming.value = false
    needConfirm.value = false
    initialize()
  }
)

onMounted(initialize)
onBeforeUnmount(() => {
  disposed = true
  closeEventSource()
})

async function initialize() {
  await Promise.all([isApp.value ? Promise.resolve() : loadModels(), loadSessions()])
}

async function loadModels() {
  try {
    chatModels.value = await modelsApi.list('chat', true)
  } catch (e) {
    /* 模型加载失败不阻塞对话 */
  }
}

async function loadSessions() {
  try {
    sessions.value = isApp.value
      ? await appsApi.sessions(props.appId, props.preview)
      : await chatApi.sessions()
    if (!sessions.value.length) {
      await newSession()
      return
    }
    const exists = sessions.value.some((item) => item.sessionId === currentId.value)
    if (!exists) await selectSession(sessions.value[0].sessionId)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function newSession() {
  if (sessionBusy.value || streaming.value || disposed) return ''
  sessionBusy.value = true
  try {
    const result = isApp.value
      ? await appsApi.createSession(props.appId, props.preview)
      : await chatApi.createSession()
    closeEventSource()
    currentMessage = null
    needConfirm.value = false
    currentId.value = result.sessionId
    messages.value = []
    input.value = ''
    await refreshSessions()
    scrollToBottom()
    return result.sessionId
  } catch (e) {
    ElMessage.error(e.message)
    return ''
  } finally {
    sessionBusy.value = false
  }
}

async function refreshSessions() {
  try {
    sessions.value = isApp.value
      ? await appsApi.sessions(props.appId, props.preview)
      : await chatApi.sessions()
  } catch (e) {
    /* 会话列表刷新失败不影响当前对话 */
  }
}

async function selectSession(sessionId) {
  if (streaming.value || sessionBusy.value || !sessionId) return
  closeEventSource()
  currentMessage = null
  needConfirm.value = false
  currentId.value = sessionId
  messages.value = []
  try {
    const history = isApp.value
      ? await appsApi.history(props.appId, sessionId, props.preview)
      : await chatApi.history(sessionId)
    messages.value = (history.messages || []).map((message) => ({
      role: message.role,
      content: message.content || '',
      steps: []
    }))
    scrollToBottom()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function removeSession() {
  if (!currentId.value || streaming.value) return
  try {
    await ElMessageBox.confirm('删除后该会话的上下文与历史都会清空，确认删除？', '提示', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    if (isApp.value) await appsApi.removeSession(props.appId, currentId.value, props.preview)
    else await chatApi.removeSession(currentId.value)
    currentId.value = ''
    messages.value = []
    currentMessage = null
    await loadSessions()
    ElMessage.success('已删除会话')
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function send() {
  const text = input.value.trim()
  if (!text || streaming.value || sessionBusy.value) return
  if (!currentId.value) {
    const sessionId = await newSession()
    if (!sessionId) return
  }
  doSend(text)
}

function sendPreset(question) {
  if (streaming.value || sessionBusy.value) return
  input.value = question
  send()
}

function doSend(text) {
  input.value = ''
  messages.value.push({ role: 'user', content: text })
  currentMessage = reactive({ role: 'assistant', content: '', steps: [] })
  messages.value.push(currentMessage)
  streaming.value = true
  needConfirm.value = false
  scrollToBottom()

  const url = isApp.value
    ? appsApi.streamUrl(props.appId, currentId.value, text, props.preview)
    : chatApi.streamUrl(currentId.value, text, modelId.value)
  openEventStream(url)
}

function openEventStream(url) {
  closeEventSource()
  const source = new EventSource(url)
  eventSource = source
  const handle = (raw) => {
    try {
      handlePayload(JSON.parse(raw))
    } catch (e) {
      /* 非 JSON 事件忽略 */
    }
  }
  SSE_EVENTS.forEach((name) => source.addEventListener(name, (event) => handle(event.data)))
  source.onmessage = (event) => handle(event.data)
  source.onerror = () => {
    if (eventSource === source) finishStream()
    else source.close()
  }
}

function handlePayload(payload) {
  if (!payload || !currentMessage) return
  const type = payload.type
  if (!type && payload.delta) {
    currentMessage.content += payload.delta
    scrollToBottom()
    return
  }
  switch (type) {
    case 'TEXT_BLOCK_DELTA':
      currentMessage.content += payload.delta || ''
      break
    case 'THINKING_BLOCK_START':
      upsertStep(payload.blockId || 'think', '正在思考')
      break
    case 'THINKING_BLOCK_DELTA': {
      const step = upsertStep(payload.blockId || 'think', '正在思考')
      step.content = (step.content || '') + (payload.delta || '')
      step.title = summarize(step.content)
      break
    }
    case 'THINKING_BLOCK_END': {
      const step = findStep(payload.blockId || 'think')
      if (step) step.status = 'done'
      break
    }
    case 'TOOL_CALL_START':
      upsertStep(payload.toolCallId || 'tool', `调用工具 ${payload.toolName || ''}`)
      break
    case 'TOOL_CALL_END': {
      const step = findStep(payload.toolCallId)
      if (step) step.title = `已准备调用 ${payload.toolName || '工具'}`
      break
    }
    case 'TOOL_RESULT_START':
      upsertStep(payload.toolCallId || 'tool', `执行 ${payload.toolName || '工具'}`)
      break
    case 'TOOL_RESULT_END': {
      const step = findStep(payload.toolCallId)
      if (step) {
        step.status = payload.state === 'error' ? 'error' : 'done'
        step.title = `完成 ${payload.toolName || '工具调用'}`
      }
      break
    }
    case 'REQUIRE_USER_CONFIRM':
      needConfirm.value = true
      finishStream(false)
      break
    case 'ERROR':
      currentMessage.content = currentMessage.content || `错误：${payload.message || '请求失败'}`
      finishStream()
      break
    case 'AGENT_END':
      finishStream()
      break
    default:
      if (payload.delta) currentMessage.content += payload.delta
      if (payload.done) finishStream()
  }
  scrollToBottom()
}

function upsertStep(id, title) {
  if (!currentMessage) return {}
  let step = currentMessage.steps.find((item) => item.id === id)
  if (!step) {
    step = reactive({ id, title, status: 'running', content: '' })
    currentMessage.steps.push(step)
  }
  step.status = 'running'
  if (title && (!step.content || step.content.length === 0)) step.title = title
  return step
}

function findStep(id) {
  if (!currentMessage) return undefined
  return currentMessage.steps.find((item) => item.id === id)
}

function summarize(text) {
  if (!text) return '正在思考'
  const line = text.split('\n').find((item) => item.trim()) || ''
  const value = line.trim()
  return value.length > 42 ? value.slice(0, 42) + '…' : value || '正在思考'
}

function closeEventSource() {
  if (eventSource) {
    eventSource.close()
    eventSource = null
  }
}

function finishStream(close = true) {
  streaming.value = false
  if (close) closeEventSource()
  if (!disposed) refreshSessions()
}

function stop() {
  if (!currentId.value) return
  const request = isApp.value
    ? appsApi.stop(props.appId, currentId.value, props.preview)
    : chatApi.stop(currentId.value)
  request.catch(() => {})
  finishStream()
}

function confirmTools(confirmed) {
  needConfirm.value = false
  if (!currentId.value || !currentMessage) return
  streaming.value = true
  const url = isApp.value
    ? appsApi.confirmUrl(props.appId, currentId.value, confirmed, props.preview)
    : chatApi.confirmUrl(currentId.value, confirmed)
  openEventStream(url)
}

function isStreamingMessage(message) {
  return streaming.value && message === currentMessage
}

/** 用当前激活的 TTS 模型把这条回答转成语音 */
async function speak(message) {
  if (!message.content || message.speaking) return
  message.speaking = true
  try {
    const result = await chatApi.speech(message.content)
    message.audioUrl = result.audioUrl
    message.speechProvider = result.provider
    ElMessage.success(`语音已生成：${result.provider}`)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    message.speaking = false
  }
}

function onKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey) {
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
