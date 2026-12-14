<template>
  <div class="page">
    <div class="page-header">
      <div>
        <div class="page-title">工作流</div>
        <div class="page-sub">
          开始 → 知识库检索 → 大模型 → 语音合成 → 直接回复；点击节点右侧 ＋ 插入节点，选中后按 Delete 删除
        </div>
      </div>
      <div class="page-actions">
        <el-button @click="helpVisible = true">使用说明</el-button>
        <el-button @click="newDialogVisible = true">＋ 新建工作流</el-button>
      </div>
    </div>

    <div class="page-body wf-layout">
      <aside class="side-list">
        <div
          v-for="wf in workflows"
          :key="wf.id"
          class="side-card"
          :class="{ active: currentWf && currentWf.id === wf.id }"
          @click="selectWorkflow(wf.id)"
        >
          <div class="side-card-title">
            <span>{{ wf.name }}</span>
            <el-tag size="small" :type="wf.enabled ? 'success' : 'info'">{{ wf.enabled ? '启用' : '停用' }}</el-tag>
          </div>
          <div class="side-card-sub">{{ wf.description || '暂无说明' }}</div>
          <div class="side-card-sub">{{ wf.nodeCount }} 个节点</div>
        </div>
        <div v-if="!workflows.length" class="empty">暂无工作流</div>
      </aside>

      <div class="wf-canvas-wrap">
        <div class="wf-canvas-bar">
          <span class="wf-canvas-hint">滚轮缩放 · 拖动空白平移 · 节点右侧 ＋ 插入 · Delete 删除</span>
          <div class="wf-canvas-actions">
            <el-button size="small" @click="appendDialogVisible = true">＋ 添加到末尾</el-button>
            <el-button size="small" type="primary" :loading="saving" @click="save()">保存</el-button>
            <el-button size="small" @click="openRun">▶ 运行</el-button>
            <el-button size="small" @click="openChat">💬 测试对话</el-button>
            <el-button size="small" type="danger" plain @click="removeWorkflow">删除工作流</el-button>
          </div>
        </div>

        <div
          ref="canvas"
          class="wf-canvas"
          :class="{ 'is-panning': panning }"
          @wheel.prevent="handleWheel"
          @mousedown="startCanvasPan"
          @click="onCanvasClick"
        >
          <div
            class="wf-canvas-inner"
            :style="{
              transform: `translate(${pan.x}px, ${pan.y}px) scale(${zoom})`,
              transformOrigin: '0 0'
            }"
          >
            <svg class="wf-svg" viewBox="0 0 2000 1200">
              <defs>
                <marker id="wfArrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto">
                  <path d="M0,0 L8,4 L0,8 z" fill="#c9cbd3" />
                </marker>
              </defs>
              <path
                v-for="edge in edges"
                :key="edge.key"
                :d="edge.d"
                stroke="#c9cbd3"
                stroke-width="1.5"
                fill="none"
                marker-end="url(#wfArrow)"
              />
            </svg>
            <div
              v-for="node in graph.nodes"
              :key="node.id"
              class="wf-node"
              :class="{ selected: selectedId === node.id }"
              :style="{ left: node.x + 'px', top: node.y + 'px' }"
              @mousedown.prevent.stop="startDrag($event, node)"
            >
              <div class="wf-node-head">
                <span class="wf-node-icon" :style="{ background: metaOf(node.type).color }">
                  {{ metaOf(node.type).icon }}
                </span>
                <span>{{ node.title || metaOf(node.type).name }}</span>
              </div>
              <div class="wf-node-sub">{{ nodeSubtitle(node) }}</div>
              <button
                v-if="node.type !== 'reply'"
                class="wf-node-add"
                title="在此节点后添加节点"
                @mousedown.stop
                @click.stop="openPicker(node)"
              >
                ＋
              </button>
            </div>

            <div
              v-if="pickerNode"
              class="wf-picker"
              :style="{
                left: pickerNode.x + 196 + 'px',
                top: pickerNode.y + 6 + 'px',
                transform: `scale(${1 / zoom})`,
                transformOrigin: '0 0'
              }"
              @mousedown.stop
              @click.stop
            >
              <el-input v-model="pickerSearch" size="small" placeholder="搜索节点" clearable />
              <template v-for="group in PICKER_GROUPS" :key="group.name">
                <template v-if="pickerTypes(group).length">
                  <div class="wf-picker-group">{{ group.name }}</div>
                  <div
                    v-for="type in pickerTypes(group)"
                    :key="type"
                    class="wf-picker-item"
                    @click="addAfter(type)"
                  >
                    <span class="wf-picker-icon" :style="{ background: metaOf(type).color }">
                      {{ metaOf(type).icon }}
                    </span>
                    <span>{{ metaOf(type).name }}</span>
                  </div>
                </template>
              </template>
            </div>
          </div>
        </div>

        <div class="wf-viewport-controls" @mousedown.stop @click.stop>
          <button title="放大（也可向上滚动鼠标）" @click="zoomIn">＋</button>
          <button title="缩小（也可向下滚动鼠标）" @click="zoomOut">−</button>
          <button class="wf-fit-button" title="适应画布" @click="fitView">⛶</button>
          <span>{{ Math.round(zoom * 100) }}%</span>
        </div>
      </div>

      <aside class="wf-config">
        <div class="wf-config-title">
          <span>{{ selectedNode ? selectedNode.title : '节点配置' }}</span>
          <el-button v-if="selectedNode" size="small" text type="danger" @click="deleteNode">删除节点</el-button>
        </div>
        <div class="wf-config-sub">
          {{ selectedNode ? metaOf(selectedNode.type).desc : '配置面板固定在右侧，不随画布缩放或拖动' }}
        </div>

        <el-form v-if="selectedNode" label-position="top" size="small">
          <el-form-item label="节点名称">
            <el-input v-model="selectedNode.title" @change="refreshNode(selectedNode)" />
          </el-form-item>

          <template v-if="selectedNode.type === 'knowledge'">
            <el-form-item label="知识库（必选）">
              <el-select v-model="selectedNode.config.kbId" placeholder="请选择知识库" style="width: 100%">
                <el-option v-for="kb in kbs" :key="kb.id" :label="kb.name" :value="String(kb.id)" />
              </el-select>
            </el-form-item>
            <el-form-item label="查询语句">
              <el-input v-model="selectedNode.config.query" :placeholder="QUERY_VAR" />
              <div class="form-tip">支持 <code class="var">{{ VARS.query }}</code> 用户输入、<code class="var">{{ VARS.input }}</code> 上游输出</div>
            </el-form-item>
            <el-form-item label="检索条数">
              <el-input v-model="selectedNode.config.topK" />
            </el-form-item>
            <el-form-item label="相似度阈值">
              <el-input v-model="selectedNode.config.threshold" />
            </el-form-item>
          </template>

          <template v-if="selectedNode.type === 'llm'">
            <el-form-item label="模型">
              <el-select v-model="selectedNode.config.modelId" placeholder="默认对话模型" clearable style="width: 100%">
                <el-option v-for="m in chatModels" :key="m.id" :label="m.name" :value="String(m.id)" />
              </el-select>
            </el-form-item>
            <el-form-item label="系统提示词">
              <el-input v-model="selectedNode.config.systemPrompt" type="textarea" :rows="4" />
            </el-form-item>
            <el-form-item label="用户提示词">
              <el-input v-model="selectedNode.config.userPrompt" type="textarea" :rows="6" />
              <div class="form-tip">
                可用变量：<code class="var">{{ VARS.query }}</code> <code class="var">{{ VARS.knowledge }}</code>
                <code class="var">{{ VARS.input }}</code> <code class="var">{{ VARS.toolResult }}</code>
              </div>
            </el-form-item>
            <el-form-item label="温度">
              <el-input v-model="selectedNode.config.temperature" />
            </el-form-item>
            <el-form-item label="最大 token（0 不限制）">
              <el-input v-model="selectedNode.config.maxTokens" />
            </el-form-item>
          </template>

          <template v-if="selectedNode.type === 'mcp'">
            <el-form-item label="MCP 服务（必选）">
              <el-select
                v-model="selectedNode.config.serverId"
                placeholder="请选择 MCP 服务"
                style="width: 100%"
                @change="onMcpServerChange(selectedNode)"
              >
                <el-option v-for="item in mcpOptions" :key="item.id" :label="item.label" :value="String(item.id)" />
              </el-select>
            </el-form-item>
            <el-form-item label="工具（必选）">
              <el-select
                v-model="selectedNode.config.toolName"
                placeholder="请选择工具"
                filterable
                style="width: 100%"
                :loading="toolsLoading"
              >
                <el-option
                  v-for="tool in currentTools"
                  :key="tool.name"
                  :label="tool.name"
                  :value="tool.name"
                />
              </el-select>
              <div v-if="toolsError" class="form-tip" style="color: var(--danger)">{{ toolsError }}</div>
            </el-form-item>
            <el-form-item label="调用参数（JSON）">
              <el-input
                v-model="selectedNode.config.arguments"
                type="textarea"
                :rows="4"
                :placeholder="MCP_ARGS_EXAMPLE"
              />
              <div class="form-tip">
                支持变量：<code class="var">{{ VARS.query }}</code> <code class="var">{{ VARS.input }}</code>
                ，渲染后必须是 JSON 对象
              </div>
            </el-form-item>
            <el-form-item label="错误处理">
              <el-switch v-model="selectedNode.config.ignoreError" active-value="true" inactive-value="false" />
              <span class="form-tip" style="margin-left: 8px">开启后调用失败继续后续节点</span>
            </el-form-item>
          </template>

          <template v-if="selectedNode.type === 'tts'">
            <el-form-item label="合成文本">
              <el-input v-model="selectedNode.config.text" type="textarea" :rows="4" />
            </el-form-item>
            <el-form-item label="语音模型">
              <el-select
                v-model="selectedNode.config.modelId"
                placeholder="默认 TTS（未配置用 macOS say 兜底）"
                clearable
                style="width: 100%"
                @change="onTtsModelChange"
              >
                <el-option v-for="m in ttsModels" :key="m.id" :label="m.name" :value="String(m.id)" />
              </el-select>
            </el-form-item>
            <el-form-item label="音色">
              <el-select
                v-model="selectedNode.config.voice"
                filterable
                allow-create
                default-first-option
                clearable
                placeholder="跟随模型默认音色"
                style="width: 100%"
              >
                <el-option label="跟随模型默认音色" value="" />
                <el-option
                  v-for="voice in ttsVoices"
                  :key="voice.voiceCode"
                  :label="`${voice.voiceName}（${voice.voiceCode}）${voice.isDefault ? ' · 默认' : ''}`"
                  :value="voice.voiceCode"
                />
              </el-select>
              <div class="form-tip">当前默认：{{ defaultTtsVoiceLabel }}；也可输入其它音色取值</div>
            </el-form-item>
            <el-form-item label="语速">
              <el-input v-model="selectedNode.config.speed" />
            </el-form-item>
            <el-form-item label="错误处理">
              <el-switch v-model="selectedNode.config.ignoreError" active-value="true" inactive-value="false" />
              <span class="form-tip" style="margin-left: 8px">开启后合成失败继续后续节点</span>
            </el-form-item>
          </template>

          <template v-if="selectedNode.type === 'reply'">
            <el-form-item label="回复内容">
              <el-input v-model="selectedNode.config.text" type="textarea" :rows="4" />
            </el-form-item>
          </template>

          <el-form-item label="下一个节点">
            <el-select v-model="selectedNode.next" clearable placeholder="流程结束" style="width: 100%">
              <el-option
                v-for="node in otherNodes"
                :key="node.id"
                :label="node.title || metaOf(node.type).name"
                :value="node.id"
              />
            </el-select>
          </el-form-item>
        </el-form>
        <div v-else class="wf-config-empty">
          <p>点击节点后在这里修改配置。</p>
          <p>滚轮：以鼠标位置为中心缩放</p>
          <p>拖动空白：平移整个画布</p>
          <p>拖动节点：只移动当前节点</p>
          <p>选中节点后按 Delete：删除节点</p>
        </div>
      </aside>
    </div>

    <!-- 添加到末尾 -->
    <el-dialog v-model="appendDialogVisible" title="添加到链路末尾" width="560px">
      <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 10px">
        <el-button
          v-for="type in addableTypes"
          :key="type"
          style="height: 64px; justify-content: flex-start; padding: 10px 12px"
          @click="addNode(type)"
        >
          <div style="text-align: left">
            <div style="font-weight: 600">{{ metaOf(type).name }}</div>
            <div class="muted">{{ metaOf(type).desc }}</div>
          </div>
        </el-button>
      </div>
    </el-dialog>

    <!-- 新建工作流 -->
    <el-dialog v-model="newDialogVisible" title="新建工作流" width="480px">
      <el-form label-width="80px">
        <el-form-item label="名称" required>
          <el-input v-model="newForm.name" placeholder="如 产品问答" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="newForm.description" placeholder="用途说明" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="newDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createWorkflow">创建</el-button>
      </template>
    </el-dialog>

    <!-- 调试运行 -->
    <el-dialog v-model="runVisible" title="调试运行" width="820px">
      <el-input v-model="runInput" type="textarea" :rows="2" placeholder="输入测试内容" />
      <div style="margin-top: 12px" v-loading="running">
        <template v-if="runResult">
          <el-alert :type="runResult.status === 'SUCCESS' ? 'success' : 'error'" :closable="false"
            :title="`状态：${runResult.status} · 总耗时 ${runResult.elapsedMs}ms`" />
          <div style="margin-top: 12px; font-weight: 600">最终回答</div>
          <div class="answer-box" style="margin-top: 6px">{{ runResult.answer || '（无输出）' }}</div>
          <audio v-if="runResult.audioUrl" :src="runResult.audioUrl" controls style="width: 100%; margin-top: 10px" />
          <div style="margin-top: 14px; font-weight: 600">节点执行过程</div>
          <div v-for="(step, index) in runResult.steps" :key="index" class="hit">
            <div class="hit-meta">
              {{ step.title || step.nodeType }} ·
              <el-tag size="small" :type="step.status === 'SUCCESS' ? 'success' : step.status === 'SKIPPED' ? 'info' : 'danger'">
                {{ step.status }}
              </el-tag>
              · {{ step.elapsedMs }}ms
            </div>
            <div v-if="step.error" style="color: var(--danger)">错误：{{ step.error }}</div>
            <div v-else>输出：{{ step.output || '（空）' }}</div>
          </div>
        </template>
      </div>
      <template #footer>
        <el-button @click="runVisible = false">关闭</el-button>
        <el-button type="primary" :loading="running" @click="doRun">运行</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="helpVisible" title="工作流使用说明" size="540px">
      <div class="help-body">
        <h4>一、画布操作</h4>
        <ul>
          <li>拖动卡片调整位置，点击节点在右侧固定配置面板修改参数。</li>
          <li>点击节点右侧的 <b>＋</b> 打开节点菜单，选中的节点会插入到该节点之后（原有下游自动接续）。</li>
          <li>选中节点后按 <b>Delete</b>（或 Backspace）删除，前后节点自动重新连线。</li>
          <li><b>鼠标滚轮</b>以指针位置为中心缩放；<b>按住空白处拖动</b>平移画布。</li>
          <li>左下角按钮可放大、缩小、适应画布并显示当前缩放比例。</li>
          <li>「＋ 添加到末尾」把新节点接到链路最后；「保存」写入数据库。</li>
          <li>右侧配置面板常驻，不随画布缩放、拖动或滚动而移动。</li>
        </ul>
        <h4>二、节点说明</h4>
        <p><b>开始</b>：唯一入口，输出用户输入。</p>
        <p><b>知识库检索</b>：选择知识库、查询语句、条数与阈值，输出写入 <code class="var">{{ VARS.knowledge }}</code>。</p>
        <p><b>大模型</b>：选择 Chat 模型，提示词里可用 <code class="var">{{ VARS.query }}</code> / <code class="var">{{ VARS.knowledge }}</code>，输出写入 <code class="var">{{ VARS.answer }}</code>。</p>
        <p><b>MCP 调用</b>：选择 MCP 服务与工具，参数写 JSON（可含变量），输出写入 <code class="var">{{ VARS.toolResult }}</code>。</p>
        <p><b>语音合成</b>：默认合成上游输出，输出音频地址 <code class="var">{{ VARS.audioUrl }}</code>。</p>
        <p><b>直接回复</b>：默认输出 <code class="var">{{ VARS.input }}</code> 作为最终答案。</p>
        <h4>三、示例：MCP + 大模型</h4>
        <p>开始 → MCP 调用（天气工具，参数 {"city":"{{ VARS.query }}"}）→ 大模型（问题 {{ VARS.query }}，工具结果 {{ VARS.toolResult }}）→ 直接回复。</p>
        <h4>四、测试对话</h4>
        <p>点击「测试对话」进入多轮页面，每次发送都会先保存画布再执行，并自动携带最近 10 条历史消息。</p>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { kbApi } from '@/api/knowledge'
import { mcpApi } from '@/api/mcp'
import { modelsApi } from '@/api/model'
import { workflowApi } from '@/api/workflow'

const NODE_META = {
  start: { name: '开始', icon: '▶', color: '#4d9cff', desc: '唯一入口，输出用户输入' },
  knowledge: { name: '知识库检索', icon: '≡', color: '#22b573', desc: '检索知识库并注入参考资料' },
  llm: { name: '大模型', icon: '◈', color: '#7b61ff', desc: '调用大模型生成回答' },
  mcp: { name: 'MCP 调用', icon: '🔌', color: '#12b5cb', desc: '调用 MCP 工具并输出结果' },
  tts: { name: '语音合成', icon: '♪', color: '#ff9f43', desc: '把文本合成为语音' },
  reply: { name: '直接回复', icon: '➤', color: '#ff6b6b', desc: '输出最终答案给用户' }
}

const router = useRouter()

const workflows = ref([])
const currentWf = ref(null)
const graph = reactive({ nodes: [] })
const selectedId = ref(null)
const canvas = ref(null)
const zoom = ref(1)
const pan = reactive({ x: 0, y: 0 })
const panning = ref(false)
const dragging = ref(false)
const saving = ref(false)
const appendDialogVisible = ref(false)
const pickerNode = ref(null)
const pickerSearch = ref('')
const newDialogVisible = ref(false)
const creating = ref(false)
const helpVisible = ref(false)
const runVisible = ref(false)
const running = ref(false)
const runInput = ref('你好，帮我介绍一下这个知识库')
const runResult = ref(null)
const newForm = reactive({ name: '', description: '' })

const kbs = ref([])
const mcpOptions = ref([])
const chatModels = ref([])
const ttsModels = ref([])
const toolsLoading = ref(false)
const toolsError = ref('')
const toolsCache = reactive({})

const addableTypes = ['knowledge', 'llm', 'mcp', 'tts', 'reply']

/** 节点右侧＋号弹出的分组菜单 */
const PICKER_GROUPS = [
  { name: '基础节点', types: ['knowledge', 'llm'] },
  { name: '工具节点', types: ['mcp', 'tts'] },
  { name: '输出节点', types: ['reply'] }
]

/** 模板变量示例（避免在模板属性里直接写双大括号） */
const QUERY_VAR = '{{query}}'
const MCP_ARGS_EXAMPLE = '{"city":"{{query}}"}'
const VARS = {
  query: '{{query}}',
  input: '{{input}}',
  knowledge: '{{knowledge}}',
  answer: '{{answer}}',
  toolResult: '{{toolResult}}',
  audioUrl: '{{audioUrl}}'
}

const selectedNode = computed(() => graph.nodes.find((node) => node.id === selectedId.value) || null)
const otherNodes = computed(() => graph.nodes.filter((node) => node.id !== selectedId.value))
const currentTools = computed(() => {
  const node = selectedNode.value
  if (!node || !node.config || !node.config.serverId) return []
  return toolsCache[node.config.serverId] || []
})

const currentTtsModel = computed(() => {
  const node = selectedNode.value
  if (!node || node.type !== 'tts') return null
  const modelId = node.config.modelId
  if (modelId) return ttsModels.value.find((model) => String(model.id) === String(modelId)) || null
  return ttsModels.value.find((model) => model.isDefault) || ttsModels.value[0] || null
})
const ttsVoices = computed(() => currentTtsModel.value?.voices || [])
const defaultTtsVoice = computed(() => ttsVoices.value.find((voice) => voice.isDefault) || ttsVoices.value[0] || null)
const defaultTtsVoiceLabel = computed(() => {
  const voice = defaultTtsVoice.value
  return voice ? `${voice.voiceName}（${voice.voiceCode}）` : 'vivian（未配置时的兜底）'
})

const edges = computed(() =>
  graph.nodes
    .filter((node) => node.next)
    .map((node) => {
      const target = graph.nodes.find((item) => item.id === node.next)
      if (!target) return null
      const x1 = (node.x || 0) + 178
      const y1 = (node.y || 0) + 34
      const x2 = target.x || 0
      const y2 = (target.y || 0) + 34
      const middle = Math.max(24, (x2 - x1) / 2)
      return {
        key: node.id,
        d: `M${x1},${y1} C${x1 + middle},${y1} ${x2 - middle},${y2} ${x2},${y2}`
      }
    })
    .filter(Boolean)
)

onMounted(async () => {
  window.addEventListener('keydown', handleKeydown)
  window.addEventListener('resize', fitView)
  await Promise.all([loadWorkflows(), loadKbs(), loadModels(), loadMcpOptions()])
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleKeydown)
  window.removeEventListener('resize', fitView)
})

function metaOf(type) {
  return NODE_META[type] || NODE_META.reply
}

async function loadWorkflows() {
  try {
    workflows.value = await workflowApi.list()
    if (!currentWf.value && workflows.value.length) {
      await selectWorkflow(workflows.value[0].id)
    }
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function loadKbs() {
  try {
    kbs.value = await kbApi.list()
  } catch (e) {
    /* 忽略 */
  }
}

async function loadModels() {
  try {
    const [chat, tts] = await Promise.all([modelsApi.list('chat', true), modelsApi.list('tts', true)])
    chatModels.value = chat
    ttsModels.value = tts
  } catch (e) {
    /* 忽略 */
  }
}

function onTtsModelChange() {
  // 切换模型后跟随新模型的默认音色，避免沿用另一个模型的音色
  selectedNode.value.config.voice = ''
}

async function loadMcpOptions() {
  try {
    mcpOptions.value = await mcpApi.options()
  } catch (e) {
    /* 忽略 */
  }
}

async function selectWorkflow(id) {
  try {
    currentWf.value = await workflowApi.detail(id)
    let parsed = { nodes: [] }
    try {
      parsed = JSON.parse(currentWf.value.graphJson || '{"nodes":[]}')
    } catch (e) {
      parsed = { nodes: [] }
    }
    graph.nodes = Array.isArray(parsed.nodes) ? parsed.nodes : []
    graph.nodes.forEach((node) => {
      node.x = Number(node.x) || 80
      node.y = Number(node.y) || 200
      node.config = node.config || {}
    })
    selectedId.value = null
    closePicker()
    await nextTick()
    fitView()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function nodeSubtitle(node) {
  const config = node.config || {}
  if (node.type === 'knowledge') {
    const kb = kbs.value.find((item) => String(item.id) === String(config.kbId))
    return kb ? `知识库：${kb.name}` : '未选择知识库'
  }
  if (node.type === 'llm') {
    const model = chatModels.value.find((item) => String(item.id) === String(config.modelId))
    return model ? `模型：${model.name}` : '默认对话模型'
  }
  if (node.type === 'mcp') {
    const server = mcpOptions.value.find((item) => String(item.id) === String(config.serverId))
    return server ? `${server.label} · ${config.toolName || '未选工具'}` : '未选择 MCP 服务'
  }
  if (node.type === 'tts') {
    return `音色：${config.voice || defaultTtsVoice.value?.voiceCode || '模型默认'} · 语速：${config.speed || '1.0'}`
  }
  return metaOf(node.type).desc
}

function selectNode(node) {
  selectedId.value = node.id
  if (node.type === 'mcp' && node.config.serverId) ensureTools(node.config.serverId)
}

const MIN_ZOOM = 0.25
const MAX_ZOOM = 1.6

/** 适应画布：计算缩放并把所有节点居中 */
function fitView() {
  const scale = computeFitScale()
  if (!scale) return
  zoom.value = scale
  nextTick(centerContent)
}

function computeFitScale() {
  const el = canvas.value
  if (!el || !graph.nodes.length || !el.clientWidth) return 0
  const bounds = contentBounds()
  const availableW = Math.max(el.clientWidth - 80, 180)
  const availableH = Math.max(el.clientHeight - 80, 140)
  const scale = Math.min(1, availableW / bounds.width, availableH / bounds.height)
  return clampZoom(scale)
}

function contentBounds() {
  const xs = graph.nodes.map((node) => Number(node.x) || 0)
  const ys = graph.nodes.map((node) => Number(node.y) || 0)
  const minX = Math.min(...xs)
  const minY = Math.min(...ys)
  return {
    minX,
    minY,
    width: Math.max(Math.max(...xs) - minX + 200, 260),
    height: Math.max(Math.max(...ys) - minY + 110, 160)
  }
}

function centerContent() {
  const el = canvas.value
  if (!el || !graph.nodes.length) return
  const bounds = contentBounds()
  pan.x = Math.round((el.clientWidth - bounds.width * zoom.value) / 2 - bounds.minX * zoom.value)
  pan.y = Math.round((el.clientHeight - bounds.height * zoom.value) / 2 - bounds.minY * zoom.value)
}

function clampZoom(value) {
  return Math.round(Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, value)) * 100) / 100
}

/** 以鼠标位置为锚点缩放；按钮缩放时以画布中心为锚点 */
function zoomAt(factor, clientX, clientY) {
  const el = canvas.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const pointX = clientX == null ? rect.width / 2 : clientX - rect.left
  const pointY = clientY == null ? rect.height / 2 : clientY - rect.top
  const oldZoom = zoom.value
  const nextZoom = clampZoom(oldZoom * factor)
  if (nextZoom === oldZoom) return
  const worldX = (pointX - pan.x) / oldZoom
  const worldY = (pointY - pan.y) / oldZoom
  zoom.value = nextZoom
  pan.x = Math.round(pointX - worldX * nextZoom)
  pan.y = Math.round(pointY - worldY * nextZoom)
}

function handleWheel(event) {
  if (!event.deltaY || event.target.closest('.wf-picker')) return
  const unit = event.deltaMode === 1 ? 16 : 1
  zoomAt(Math.exp(-event.deltaY * unit * 0.0015), event.clientX, event.clientY)
}

function zoomIn() {
  zoomAt(1.2)
}

function zoomOut() {
  zoomAt(1 / 1.2)
}

/** 按住画布空白处平移，节点与配置面板不受影响 */
function startCanvasPan(event) {
  if (event.button !== 0 || event.target.closest('.wf-node, .wf-picker, button, input, textarea, .el-select')) return
  event.preventDefault()
  closePicker()
  panning.value = true
  const startX = event.clientX
  const startY = event.clientY
  const originX = pan.x
  const originY = pan.y
  const move = (moveEvent) => {
    pan.x = originX + moveEvent.clientX - startX
    pan.y = originY + moveEvent.clientY - startY
  }
  const up = () => {
    panning.value = false
    document.removeEventListener('mousemove', move)
    document.removeEventListener('mouseup', up)
  }
  document.addEventListener('mousemove', move)
  document.addEventListener('mouseup', up)
}

function startDrag(event, node) {
  if (event.button !== 0) return
  selectedId.value = node.id
  dragging.value = true
  if (node.type === 'mcp' && node.config.serverId) ensureTools(node.config.serverId)
  const startX = event.clientX
  const startY = event.clientY
  const originX = node.x
  const originY = node.y
  const move = (moveEvent) => {
    node.x = Math.round(originX + (moveEvent.clientX - startX) / zoom.value)
    node.y = Math.round(originY + (moveEvent.clientY - startY) / zoom.value)
  }
  const up = () => {
    dragging.value = false
    document.removeEventListener('mousemove', move)
    document.removeEventListener('mouseup', up)
  }
  document.addEventListener('mousemove', move)
  document.addEventListener('mouseup', up)
}

function addNode(type) {
  appendDialogVisible.value = false
  const meta = metaOf(type)
  const id = `${type}-${Date.now().toString(36)}`
  const last = graph.nodes[graph.nodes.length - 1]
  const node = {
    id,
    type,
    title: meta.name,
    x: last ? (last.x || 80) + 220 : 80,
    y: last ? last.y || 200 : 200,
    config: defaultConfig(type)
  }
  if (last) last.next = id
  graph.nodes.push(node)
  selectedId.value = id
}

/** 各类型节点的默认配置 */
function defaultConfig(type) {
  const config = {}
  if (type === 'knowledge') Object.assign(config, { kbId: '', query: '{{query}}', topK: '4', threshold: '0.2' })
  if (type === 'llm') Object.assign(config, { modelId: '', temperature: '0.7', maxTokens: '0' })
  if (type === 'mcp') Object.assign(config, { serverId: '', toolName: '', arguments: '{}', ignoreError: 'false' })
  if (type === 'tts') Object.assign(config, { text: '{{input}}', voice: '', speed: '1.0', modelId: '', ignoreError: 'true' })
  if (type === 'reply') Object.assign(config, { text: '{{input}}' })
  return config
}

/** 打开节点右侧的添加菜单 */
function openPicker(node) {
  selectedId.value = node.id
  pickerNode.value = node
  pickerSearch.value = ''
}

function closePicker() {
  pickerNode.value = null
  pickerSearch.value = ''
}

function onCanvasClick() {
  closePicker()
}

/** 菜单项按搜索词过滤 */
function pickerTypes(group) {
  const keyword = pickerSearch.value.trim().toLowerCase()
  return group.types.filter((type) => {
    if (!keyword) return true
    const meta = metaOf(type)
    return meta.name.toLowerCase().includes(keyword) || type.includes(keyword)
  })
}

/** 在指定节点之后插入节点（保留原有下游链路） */
function addAfter(type) {
  const anchor = pickerNode.value
  if (!anchor) return
  closePicker()
  const id = `${type}-${Date.now().toString(36)}`
  let x = (anchor.x || 0) + 220
  let y = anchor.y || 200
  // 避免与已有节点重叠
  while (graph.nodes.some((node) => Math.abs((node.x || 0) - x) < 190 && Math.abs((node.y || 0) - y) < 90)) {
    y += 110
  }
  const node = { id, type, title: metaOf(type).name, x, y, config: defaultConfig(type) }
  if (anchor.next) node.next = anchor.next
  anchor.next = id
  graph.nodes.push(node)
  selectedId.value = id
}

/** 选中节点后按 Delete / Backspace 删除 */
function handleKeydown(event) {
  if (event.key !== 'Delete' && event.key !== 'Backspace') return
  const target = event.target
  const tag = target && target.tagName ? target.tagName.toLowerCase() : ''
  if (tag === 'input' || tag === 'textarea' || tag === 'select' || (target && target.isContentEditable)) {
    return
  }
  if (!selectedId.value) return
  event.preventDefault()
  deleteNode()
}

function deleteNode() {
  const node = selectedNode.value
  if (!node) return
  graph.nodes = graph.nodes.filter((item) => item.id !== node.id)
  graph.nodes.forEach((item) => {
    if (item.next === node.id) item.next = node.next || undefined
  })
  selectedId.value = null
  closePicker()
}

function refreshNode() {
  /* 名称变更后画布自动响应 */
}

async function ensureTools(serverId) {
  if (!serverId || toolsCache[serverId]) return
  toolsLoading.value = true
  toolsError.value = ''
  try {
    toolsCache[serverId] = await mcpApi.tools(Number(serverId))
  } catch (e) {
    toolsError.value = e.message
    toolsCache[serverId] = []
  } finally {
    toolsLoading.value = false
  }
}

function onMcpServerChange(node) {
  node.config.toolName = ''
  toolsError.value = ''
  if (node.config.serverId) ensureTools(node.config.serverId)
}

async function save(silent) {
  if (!currentWf.value) return false
  saving.value = true
  try {
    const updated = await workflowApi.update(currentWf.value.id, {
      name: currentWf.value.name,
      description: currentWf.value.description,
      graphJson: JSON.stringify({ nodes: graph.nodes }),
      enabled: currentWf.value.enabled
    })
    currentWf.value = updated
    if (!silent) ElMessage.success('工作流已保存')
    workflows.value = await workflowApi.list()
    return true
  } catch (e) {
    ElMessage.error(e.message)
    return false
  } finally {
    saving.value = false
  }
}

function openRun() {
  runResult.value = null
  runVisible.value = true
}

async function doRun() {
  if (!currentWf.value) return
  if (!runInput.value.trim()) {
    ElMessage.warning('请输入测试内容')
    return
  }
  if (!(await save(true))) return
  running.value = true
  try {
    runResult.value = await workflowApi.run(currentWf.value.id, runInput.value.trim())
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    running.value = false
  }
}

async function openChat() {
  if (!currentWf.value) return
  if (!(await save(true))) return
  router.push(`/workflow/${currentWf.value.id}/chat`)
}

async function createWorkflow() {
  if (!newForm.name.trim()) {
    ElMessage.warning('名称必填')
    return
  }
  const starter = {
    nodes: [
      { id: 'start', type: 'start', title: '开始', x: 80, y: 200, next: 'reply', config: {} },
      { id: 'reply', type: 'reply', title: '直接回复', x: 320, y: 200, config: { text: '{{input}}' } }
    ]
  }
  creating.value = true
  try {
    const created = await workflowApi.create({
      name: newForm.name.trim(),
      description: newForm.description.trim(),
      graphJson: JSON.stringify(starter),
      enabled: true
    })
    newDialogVisible.value = false
    newForm.name = ''
    newForm.description = ''
    ElMessage.success('创建成功')
    await loadWorkflows()
    await selectWorkflow(created.id)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    creating.value = false
  }
}

async function removeWorkflow() {
  if (!currentWf.value) return
  try {
    await ElMessageBox.confirm(`确认删除工作流「${currentWf.value.name}」？`, '提示', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await workflowApi.remove(currentWf.value.id)
    currentWf.value = null
    graph.nodes = []
    selectedId.value = null
    ElMessage.success('已删除')
    await loadWorkflows()
  } catch (e) {
    ElMessage.error(e.message)
  }
}
</script>

<style scoped>
.help-body { line-height: 1.9; font-size: 13px; }
.help-body h4 { margin: 18px 0 6px; }
.help-body h4:first-child { margin-top: 0; }
.help-body ul { padding-left: 18px; }
</style>
