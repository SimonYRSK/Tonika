<script setup lang="ts">
import { ref } from 'vue'

import { api, type PingResult } from '@/api/client'

type ConnState = 'idle' | 'loading' | 'ok' | 'error'

const connState = ref<ConnState>('idle')
const ping = ref<PingResult | null>(null)
const errorMessage = ref('')

const fileName = ref('')
const fileSizeMb = ref(0)

// 关键：点按钮才发请求，不在 onMounted 里打网络。
// 这样组件测试可以纯本地跑，不用 mock fetch。
async function checkBackend() {
  connState.value = 'loading'
  errorMessage.value = ''
  try {
    ping.value = await api.ping()
    connState.value = 'ok'
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : '未知错误'
    connState.value = 'error'
  }
}

function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) {
    fileName.value = ''
    fileSizeMb.value = 0
    return
  }
  fileName.value = file.name
  fileSizeMb.value = Number((file.size / 1024 / 1024).toFixed(2))
}
</script>