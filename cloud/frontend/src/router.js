import { createRouter, createWebHashHistory } from 'vue-router'
import { getToken } from './api'

// hash 模式：刷新任意路由都由 FastAPI 托管 index.html，不会 404
const routes = [
  { path: '/login', component: () => import('./views/Login.vue') },
  { path: '/', component: () => import('./views/Home.vue') },
  { path: '/members', component: () => import('./views/Members.vue') },
  { path: '/notes', component: () => import('./views/Notes.vue') },
  { path: '/bills', component: () => import('./views/Bills.vue') },
  { path: '/reminders', component: () => import('./views/Reminders.vue') },
  { path: '/contracts', component: () => import('./views/Contracts.vue') },
  { path: '/certs', component: () => import('./views/Certs.vue') },
  { path: '/welfare', component: () => import('./views/Welfare.vue') },
  { path: '/property', component: () => import('./views/Property.vue') },
  { path: '/settings', component: () => import('./views/Settings.vue') },
  { path: '/sync', component: () => import('./views/Sync.vue') }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to) => {
  if (to.path !== '/login' && !getToken()) {
    return '/login'
  }
  return true
})

export default router
