<template>
  <div v-if="!isLogin">
    <nav class="nav">
      <span class="brand">家庭小管家 · 云端</span>
      <router-link to="/">概览</router-link>
      <router-link to="/members">成员</router-link>
      <router-link to="/notes">备忘</router-link>
      <router-link to="/bills">账单</router-link>
      <router-link to="/reminders">提醒</router-link>
      <router-link to="/contracts">合同</router-link>
      <router-link to="/certs">证件</router-link>
      <router-link to="/welfare">福利卡</router-link>
      <router-link to="/property">房产</router-link>
      <router-link to="/settings">设置</router-link>
      <router-link to="/sync">同步</router-link>
      <span class="spacer"></span>
      <button class="logout" @click="logout">退出</button>
    </nav>
    <router-view />
  </div>
  <router-view v-else />
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { clearToken } from './api'

const route = useRoute()
const router = useRouter()
const isLogin = computed(() => route.path === '/login')

function logout() {
  clearToken()
  router.push('/login')
}
</script>
