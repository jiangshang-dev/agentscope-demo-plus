/** Hash 路由由 Spring Boot 直接托管，无需服务端 history 回退规则。 */
const routes = [
  {
    path: '/',
    alias: '/apps',
    name: 'app-manage',
    component: () => import('@/views/AppManageView.vue')
  },
  { path: '/apps/:id/edit', name: 'app-editor', component: () => import('@/views/AppEditorView.vue') },
  {
    path: '/apps/:id/demo',
    name: 'app-demo',
    component: () => import('@/views/AppDemoView.vue'),
    meta: { standalone: true }
  },
  { path: '/kb', name: 'kb', component: () => import('@/views/KnowledgeView.vue') },
  { path: '/workflow', name: 'workflow', component: () => import('@/views/WorkflowView.vue') },
  {
    path: '/workflow/:id/chat',
    name: 'workflow-chat',
    component: () => import('@/views/WorkflowChatView.vue')
  },
  { path: '/models', name: 'models', component: () => import('@/views/ModelsView.vue') },
  { path: '/mcp', name: 'mcp', component: () => import('@/views/McpView.vue') },
  { path: '/avatars', name: 'avatars', component: () => import('@/views/AvatarView.vue') }
]

export default routes
