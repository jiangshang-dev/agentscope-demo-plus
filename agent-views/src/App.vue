<template>
  <div class="app-shell" :class="{ 'app-shell-standalone': route.meta.standalone }">
    <aside v-if="!route.meta.standalone" class="sidebar">
      <div class="brand">
        <div class="logo">AI</div>
        <span>AgentScope</span>
      </div>
      <router-link
        v-for="item in menus"
        :key="item.path"
        :to="item.path"
        class="nav-item"
        :class="{ active: isActive(item) }"
      >
        <span class="nav-icon">{{ item.icon }}</span>
        <span>{{ item.label }}</span>
      </router-link>
      <div class="sidebar-footer">AgentScope<br />
        知识库 / 工作流 / MCP
      </div>
    </aside>
    <section class="content">
      <router-view />
    </section>
  </div>
</template>

<script setup>
import { useRoute } from 'vue-router'

const route = useRoute()

const menus = [
  { path: '/', label: '应用管理', icon: '🧩', match: ['/apps'] },
  { path: '/kb', label: '知识库', icon: '📚', match: ['/kb'] },
  { path: '/workflow', label: '工作流', icon: '🔀', match: ['/workflow'] },
  { path: '/mcp', label: 'MCP 配置', icon: '🔌', match: ['/mcp'] },
  { path: '/models', label: '模型配置', icon: '🧠', match: ['/models'] },
  { path: '/avatars', label: '数字人', icon: '👤', match: ['/avatars'] }
]

function isActive(item) {
  if (item.path === '/') {
    return route.path === '/' || route.path === '/apps' || route.path.startsWith('/apps/')
  }
  return item.match.some((prefix) => route.path.startsWith(prefix))
}
</script>
