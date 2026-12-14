const USER_STORAGE_KEY = 'agentscope_user_id'

/** 接入登录后，可从用户会话中读取当前用户 ID。 */
export const USER_ID = localStorage.getItem(USER_STORAGE_KEY) || 'demo-user'
