<template>
  <div class="page">
    <div class="page-header">
      <div>
        <div class="page-title">MCP 配置</div>
        <div class="page-sub">
          在页面上维护 MCP 服务，测试连通性并查看工具；工作流可添加「MCP 调用」节点直接调用这里的工具
        </div>
      </div>
      <div class="page-actions">
        <el-button @click="helpVisible = true">使用说明</el-button>
        <el-button type="primary" @click="openDialog()">＋ 新增 MCP</el-button>
      </div>
    </div>

    <div class="page-body" style="padding: 16px 20px; overflow: auto">
      <el-table :data="servers" size="small" style="width: 100%" empty-text="暂无 MCP 配置">
        <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="url" label="地址" min-width="260" show-overflow-tooltip />
        <el-table-column label="传输方式" width="130">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.transport }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="意图" width="150">
          <template #default="{ row }">
            <span class="muted">{{ row.intents && row.intents.length ? row.intents.join(' / ') : '全部' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="testServer(row)">测试</el-button>
            <el-button size="small" text @click="showTools(row)">工具</el-button>
            <el-button size="small" text @click="openDialog(row)">编辑</el-button>
            <el-button size="small" text @click="toggle(row)">{{ row.enabled ? '停用' : '启用' }}</el-button>
            <el-button size="small" text type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 表单 -->
    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑 MCP' : '新增 MCP'" width="680px">
      <el-form label-width="100px">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" placeholder="如 天气服务" />
        </el-form-item>
        <el-form-item label="工具组 ID">
          <el-input v-model="form.serverKey" placeholder="对话意图路由使用，留空默认用名称" />
        </el-form-item>
        <el-form-item label="MCP 地址" required>
          <el-input v-model="form.url" placeholder="如 http://192.168.1.70:11100/mcp" />
        </el-form-item>
        <el-form-item label="传输方式">
          <el-select v-model="form.transport" style="width: 220px">
            <el-option label="streamable_http" value="streamable_http" />
            <el-option label="sse" value="sse" />
          </el-select>
          <span class="form-tip" style="margin-left: 10px">地址含 /mcp 通常用 streamable_http，含 /sse 用 sse</span>
        </el-form-item>
        <el-form-item label="超时（秒）">
          <el-input-number v-model="form.timeoutSeconds" :min="5" :max="600" :step="5" />
        </el-form-item>
        <el-form-item label="意图">
          <el-input v-model="intentsText" placeholder="逗号分隔，如 chat,weather；留空表示对话默认可用" />
        </el-form-item>
        <el-form-item label="请求头">
          <div style="width: 100%">
            <div v-for="(header, index) in headerRows" :key="index" class="tool-row">
              <el-input v-model="header.key" placeholder="Header 名，如 Authorization" style="width: 220px" />
              <el-input v-model="header.value" placeholder="值；编辑时 ****** 表示保持不变" show-password />
              <el-button text type="danger" @click="headerRows.splice(index, 1)">删除</el-button>
            </div>
            <el-button size="small" text type="primary" @click="headerRows.push({ key: '', value: '' })">
              ＋ 添加请求头
            </el-button>
          </div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" placeholder="用途说明" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 测试结果 -->
    <el-dialog v-model="testVisible" title="MCP 连通性测试" width="640px">
      <div v-if="testResult">
        <el-alert
          :type="testResult.success ? 'success' : 'error'"
          :title="testResult.message"
          :description="`耗时 ${testResult.latencyMs}ms，工具 ${testResult.toolCount} 个`"
          :closable="false"
        />
        <el-table :data="testResult.tools" size="small" style="margin-top: 12px" empty-text="没有工具">
          <el-table-column prop="name" label="工具" width="200" />
          <el-table-column prop="description" label="说明" show-overflow-tooltip />
        </el-table>
      </div>
      <div v-loading="testing" style="min-height: 80px"></div>
    </el-dialog>

    <!-- 工具列表 -->
    <el-dialog v-model="toolsVisible" title="工具列表" width="640px">
      <el-table :data="tools" size="small" empty-text="没有工具">
        <el-table-column prop="name" label="工具" width="200" />
        <el-table-column prop="description" label="说明" show-overflow-tooltip />
      </el-table>
    </el-dialog>

    <el-drawer v-model="helpVisible" title="MCP 配置使用说明" size="520px">
      <div class="help-body">
        <h4>一、MCP 是什么</h4>
        <p>MCP（Model Context Protocol）服务把外部能力（天气、数据库、业务接口）暴露成工具。这里配置的 MCP 有两处用途：</p>
        <ul>
          <li>对话：按「意图」激活对应工具组，模型可自动调用工具。</li>
          <li>工作流：在画布上添加「MCP 调用」节点，选择服务与工具，手动编排调用。</li>
        </ul>
        <h4>二、字段说明</h4>
        <ul>
          <li><b>地址</b>：MCP 服务端点，如 http://host:port/mcp。</li>
          <li><b>传输方式</b>：streamable_http（新版，路径通常 /mcp）或 sse（路径通常 /sse）。</li>
          <li><b>意图</b>：逗号分隔，如 chat,weather；对话命中意图时激活该工具组，留空表示默认可用。</li>
          <li><b>请求头</b>：需要鉴权时填 Authorization: Bearer xxx；编辑时显示 ******，保持即可不修改。</li>
        </ul>
        <h4>三、测试与排查</h4>
        <p>「测试」会真实连接并拉取工具列表。常见失败：地址含 /sse 却选了 streamable_http、网络不通、Token 失效、MCP 服务下线。</p>
        <h4>四、在工作流里使用</h4>
        <p>工作流 → 添加节点 → 「MCP 调用」→ 选择服务与工具 → 参数里写 JSON，可使用 <code class="var">{{ VARS.query }}</code>、<code class="var">{{ VARS.input }}</code> 等变量。</p>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { mcpApi } from '@/api/mcp'

const VARS = { query: '{{query}}', input: '{{input}}' }
const servers = ref([])
const dialogVisible = ref(false)
const testVisible = ref(false)
const toolsVisible = ref(false)
const helpVisible = ref(false)
const saving = ref(false)
const testing = ref(false)
const testResult = ref(null)
const tools = ref([])
const intentsText = ref('')
const headerRows = ref([])

const form = reactive({
  id: null,
  name: '',
  serverKey: '',
  url: '',
  transport: 'streamable_http',
  timeoutSeconds: 60,
  enabled: true,
  remark: ''
})

onMounted(load)

async function load() {
  try {
    servers.value = await mcpApi.list()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function openDialog(row) {
  Object.assign(form, {
    id: row ? row.id : null,
    name: row ? row.name : '',
    serverKey: row ? row.serverKey : '',
    url: row ? row.url : '',
    transport: row ? row.transport : 'streamable_http',
    timeoutSeconds: row ? row.timeoutSeconds : 60,
    enabled: row ? row.enabled : true,
    remark: row ? row.remark : ''
  })
  intentsText.value = row && row.intents ? row.intents.join(',') : ''
  headerRows.value = row && row.headers ? Object.entries(row.headers).map(([key, value]) => ({ key, value })) : []
  dialogVisible.value = true
}

async function save() {
  if (!form.name.trim() || !form.url.trim()) {
    ElMessage.warning('名称与地址必填')
    return
  }
  const headers = {}
  headerRows.value.forEach((item) => {
    if (item.key && item.key.trim()) headers[item.key.trim()] = item.value
  })
  const payload = {
    name: form.name.trim(),
    serverKey: form.serverKey.trim(),
    url: form.url.trim(),
    transport: form.transport,
    timeoutSeconds: form.timeoutSeconds,
    enabled: form.enabled,
    remark: form.remark,
    intents: intentsText.value
      .split(',')
      .map((item) => item.trim())
      .filter(Boolean),
    headers
  }
  saving.value = true
  try {
    if (form.id) await mcpApi.update(form.id, payload)
    else await mcpApi.create(payload)
    dialogVisible.value = false
    ElMessage.success('保存成功')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function testServer(row) {
  testResult.value = null
  testing.value = true
  testVisible.value = true
  try {
    testResult.value = await mcpApi.test(row.id)
  } catch (e) {
    testResult.value = { success: false, message: e.message, latencyMs: 0, toolCount: 0, tools: [] }
  } finally {
    testing.value = false
  }
}

async function showTools(row) {
  try {
    tools.value = await mcpApi.tools(row.id)
    toolsVisible.value = true
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function toggle(row) {
  try {
    await mcpApi.setEnabled(row.id, !row.enabled)
    ElMessage.success(row.enabled ? '已停用' : '已启用')
    await load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(`确认删除 MCP「${row.name}」？`, '提示', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await mcpApi.remove(row.id)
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
</style>
