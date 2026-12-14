<template>
  <div class="page">
    <div class="page-header">
      <div>
        <div class="page-title">模型配置</div>
        <div class="page-sub">
          统一管理对话 / 向量 / 语音合成模型；「激活」后对话页、工作流节点、知识库向量化会自动使用
        </div>
      </div>
      <div class="page-actions">
        <el-button @click="helpVisible = true">使用说明</el-button>
        <el-button type="primary" @click="openDialog()">＋ 新增模型</el-button>
      </div>
    </div>

    <div class="page-body" style="padding: 16px 20px; overflow: auto">
      <el-table :data="models" size="small" style="width: 100%" empty-text="暂无模型">
        <el-table-column label="模型名称" min-width="160">
          <template #default="{ row }">
            <b>{{ row.name }}</b>
            <el-tag v-if="row.isDefault" size="small" type="success" style="margin-left: 6px">已激活</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="provider" label="所属供应商" width="140" show-overflow-tooltip />
        <el-table-column prop="baseUrl" label="模型地址" min-width="260" show-overflow-tooltip />
        <el-table-column prop="typeLabel" label="模型类型" width="150" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '已上线' : '已下线' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="360" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="test(row)">测试</el-button>
            <el-button
              size="small"
              text
              type="success"
              :loading="activatingId === row.id"
              @click="activate(row)"
            >{{ row.isDefault ? '重新激活' : '激活' }}</el-button>
            <el-button size="small" text @click="detail(row)">详情</el-button>
            <el-button size="small" text @click="openDialog(row)">编辑</el-button>
            <el-button size="small" text @click="toggle(row)">{{ row.enabled ? '下线' : '上线' }}</el-button>
            <el-button size="small" text type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="form.id ? '编辑模型' : '新增模型'"
      :width="form.type === 'tts' ? '980px' : '620px'"
    >
      <el-tabs v-model="activeTab">
        <el-tab-pane label="基础信息" name="basic">
          <el-form label-width="100px">
        <el-form-item label="模型名称" required>
          <el-input v-model="form.name" placeholder="如 qwen3.8-max" />
        </el-form-item>
        <el-form-item label="供应商">
          <el-input v-model="form.provider" placeholder="如 阿里云百炼 / 本地vLLM" />
        </el-form-item>
        <el-form-item label="模型类型" required>
          <el-select v-model="form.type" style="width: 100%" @change="onTypeChange">
            <el-option v-for="item in MODEL_TYPES" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="模型地址" required>
          <el-input v-model="form.baseUrl" placeholder="https://xxx/compatible-mode/v1" />
          <div class="form-tip">OpenAI 兼容地址，需包含版本路径；本地 vLLM 形如 http://192.168.1.62:8000/v1</div>
        </el-form-item>
        <el-form-item label="模型标识">
          <el-input v-model="form.modelName" placeholder="请求体 model 字段；留空时使用模型名称" />
          <div class="form-tip">本地 MLX 语音模型的模型名称可填完整模型路径，模型标识可留空</div>
        </el-form-item>
        <el-form-item label="密钥">
          <el-input
            v-model="form.apiKey"
            type="password"
            show-password
            :placeholder="form.id ? '留空表示不修改' : '本地模型可填 EMPTY'"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" placeholder="用途说明" />
        </el-form-item>
        <el-form-item label="选项">
          <el-checkbox v-model="form.enabled">上线可用</el-checkbox>
          <el-checkbox v-model="form.isDefault" style="margin-left: 16px">激活为该类型默认模型</el-checkbox>
        </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="音色配置" name="voices" :disabled="form.type !== 'tts'">
          <div class="form-tip" style="margin-bottom: 12px">
            音色取值是调用语音合成时传入的 voice，不区分大小写；默认音色最多一个，未设置时使用第一条。
          </div>
          <div class="voice-toolbar">
            <el-button @click="addVoice">＋ 添加音色</el-button>
            <el-button @click="fillDefaultVoices">填入默认音色列表</el-button>
          </div>
          <el-table :data="form.voices" size="small" border max-height="430" empty-text="请添加音色或填入默认音色列表">
            <el-table-column label="音色取值" min-width="145">
              <template #default="{ row }">
                <el-input v-model="row.voiceCode" placeholder="如 vivian" />
              </template>
            </el-table-column>
            <el-table-column label="音色说明" min-width="135">
              <template #default="{ row }">
                <el-input v-model="row.voiceName" placeholder="如 中文女声" />
              </template>
            </el-table-column>
            <el-table-column label="语言/方言" width="120">
              <template #default="{ row }">
                <el-input v-model="row.language" placeholder="中文" />
              </template>
            </el-table-column>
            <el-table-column label="性别" width="105">
              <template #default="{ row }">
                <el-select v-model="row.gender">
                  <el-option label="女声" value="female" />
                  <el-option label="男声" value="male" />
                  <el-option label="未知" value="unknown" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="默认音色" width="85" align="center">
              <template #default="{ row, $index }">
                <el-switch
                  :model-value="row.isDefault"
                  @change="(value) => setDefaultVoice($index, value)"
                />
              </template>
            </el-table-column>
            <el-table-column label="操作" width="70" align="center">
              <template #default="{ $index }">
                <el-button text type="danger" size="small" @click="form.voices.splice($index, 1)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="模型详情" width="560px">
      <el-descriptions v-if="current" :column="1" border size="small">
        <el-descriptions-item label="模型名称">{{ current.name }}</el-descriptions-item>
        <el-descriptions-item label="供应商">{{ current.provider || '-' }}</el-descriptions-item>
        <el-descriptions-item label="模型类型">{{ current.typeLabel }}</el-descriptions-item>
        <el-descriptions-item label="模型地址">{{ current.baseUrl }}</el-descriptions-item>
        <el-descriptions-item label="模型标识">{{ current.modelName || '-' }}</el-descriptions-item>
        <el-descriptions-item v-if="current.type === 'tts'" label="音色配置">
          {{ (current.voices || []).map((v) => `${v.voiceName}(${v.voiceCode})${v.isDefault ? '［默认］' : ''}`).join('、') || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="密钥">{{ current.apiKeyMasked || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          {{ current.enabled ? '已上线' : '已下线' }}{{ current.isDefault ? '（默认）' : '' }}
        </el-descriptions-item>
        <el-descriptions-item label="备注">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <el-drawer v-model="helpVisible" title="模型配置使用说明" size="520px">
      <div class="help-body">
        <h4>一、字段说明</h4>
        <ul>
          <li><b>模型地址</b>：OpenAI 兼容地址，需带版本路径。</li>
          <li><b>模型标识</b>：请求体里的 model 字段。</li>
          <li><b>模型类型</b>：Chat 用于对话与大模型节点；Embedding 用于知识库向量化；TTS 用于语音合成。</li>
          <li><b>音色配置</b>：TTS 模型可维护多个音色并设置默认项；工作流语音节点选择模型后可跟随默认音色或单独选择。</li>
          <li><b>密钥</b>：编辑时留空表示不修改。</li>
        </ul>
        <h4>二、操作</h4>
        <ul>
          <li><b>测试</b>：Chat 发最小对话、Embedding 取维度、TTS 合成一小段音频。</li>
          <li><b>上线/下线</b>：下线后不可被选择；默认模型下线会自动切换同类型其它上线模型。</li>
          <li><b>激活 / 重新激活</b>：先真实调用一次模型，成功后才设为该类型当前使用的模型（自动上线）；失败会保留原激活状态。已激活模型也可重新激活，用于修改配置后的复核。</li>
        </ul>
        <h4>三、多模型切换生效范围</h4>
        <ul>
          <li>对话页顶部下拉框切换对话模型。</li>
          <li>工作流「大模型」「语音合成」节点分别选择模型。</li>
          <li>知识库可指定专属 Embedding 模型。</li>
        </ul>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { modelsApi } from '@/api/model'

const MODEL_TYPES = [
  { value: 'chat', label: 'Chat 模型' },
  { value: 'embedding', label: 'Embedding 向量模型' },
  { value: 'tts', label: '语音合成 TTS' },
  { value: 'vl', label: 'VL 视觉模型' }
]

const DEFAULT_VOICES = [
  { voiceCode: 'vivian', voiceName: '中文女声', language: '中文', gender: 'female', isDefault: true },
  { voiceCode: 'serena', voiceName: '中文女声', language: '中文', gender: 'female', isDefault: false },
  { voiceCode: 'uncle_fu', voiceName: '中文男声', language: '中文', gender: 'male', isDefault: false },
  { voiceCode: 'ryan', voiceName: '中文男声', language: '中文', gender: 'male', isDefault: false },
  { voiceCode: 'aiden', voiceName: '中文男声', language: '中文', gender: 'male', isDefault: false },
  { voiceCode: 'dylan', voiceName: '北京话男声', language: '北京话', gender: 'male', isDefault: false },
  { voiceCode: 'eric', voiceName: '四川话男声', language: '四川话', gender: 'male', isDefault: false },
  { voiceCode: 'ono_anna', voiceName: '日语女声', language: '日语', gender: 'female', isDefault: false },
  { voiceCode: 'sohee', voiceName: '韩语女声', language: '韩语', gender: 'female', isDefault: false }
]

const models = ref([])
const dialogVisible = ref(false)
const activeTab = ref('basic')
const detailVisible = ref(false)
const helpVisible = ref(false)
const saving = ref(false)
const activatingId = ref(null)
const current = ref(null)

const form = reactive({
  id: null,
  name: '',
  provider: '',
  type: 'chat',
  baseUrl: '',
  modelName: '',
  voices: [],
  apiKey: '',
  remark: '',
  enabled: true,
  isDefault: false
})

onMounted(load)

async function load() {
  try {
    models.value = await modelsApi.list()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function openDialog(row) {
  Object.assign(form, {
    id: row ? row.id : null,
    name: row ? row.name : '',
    provider: row ? row.provider || '' : '',
    type: row ? row.type : 'chat',
    baseUrl: row ? row.baseUrl || '' : '',
    modelName: row ? row.modelName || '' : '',
    voices: row && row.type === 'tts' ? (row.voices || []).map((voice) => ({ ...voice })) : [],
    apiKey: '',
    remark: row ? row.remark || '' : '',
    enabled: row ? row.enabled : true,
    isDefault: row ? row.isDefault : false
  })
  activeTab.value = 'basic'
  dialogVisible.value = true
}

function onTypeChange(type) {
  if (type !== 'tts') activeTab.value = 'basic'
}

function addVoice() {
  form.voices.push({ voiceCode: '', voiceName: '', language: '中文', gender: 'female', isDefault: false })
}

function fillDefaultVoices() {
  form.voices = DEFAULT_VOICES.map((voice) => ({ ...voice }))
}

function setDefaultVoice(index, selected) {
  form.voices.forEach((voice, voiceIndex) => {
    voice.isDefault = selected && voiceIndex === index
  })
}

async function save() {
  if (!form.name.trim() || !form.baseUrl.trim()) {
    ElMessage.warning('名称与地址必填')
    return
  }
  const payload = {
    name: form.name.trim(),
    provider: form.provider.trim(),
    type: form.type,
    baseUrl: form.baseUrl.trim(),
    modelName: form.modelName.trim(),
    apiKey: form.apiKey.trim(),
    remark: form.remark.trim(),
    enabled: form.enabled,
    isDefault: form.isDefault
  }
  saving.value = true
  try {
    if (form.id) await modelsApi.update(form.id, payload)
    else await modelsApi.create(payload)
    dialogVisible.value = false
    ElMessage.success('保存成功')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function test(row) {
  const loading = ElMessage({ message: `正在测试 ${row.name}…`, duration: 0 })
  try {
    const result = await modelsApi.test(row.id)
    loading.close()
    ElNotification({
      title: result.success ? '测试通过' : '测试失败',
      message: `${result.message}（${result.latencyMs}ms）`,
      type: result.success ? 'success' : 'error',
      duration: 5000
    })
  } catch (e) {
    loading.close()
    ElMessage.error(e.message)
  }
}

function detail(row) {
  current.value = row
  detailVisible.value = true
}

async function toggle(row) {
  try {
    await modelsApi.setEnabled(row.id, !row.enabled)
    ElMessage.success(row.enabled ? '已下线' : '已上线')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function activate(row) {
  activatingId.value = row.id
  try {
    await modelsApi.setDefault(row.id)
    ElMessage.success(`已激活「${row.name}」，同类型其它模型自动取消激活`)
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    activatingId.value = null
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(`确认删除模型「${row.name}」？`, '提示', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await modelsApi.remove(row.id)
    ElMessage.success('已删除')
    await load()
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
.voice-toolbar { display: flex; gap: 8px; margin-bottom: 12px; }
.voice-toolbar .el-button + .el-button { margin-left: 0; }
</style>
