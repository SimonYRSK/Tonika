<script setup lang="ts">
import { RouterView } from 'vue-router'
</script>


<template>
  <h1>You did it!</h1>
  <header class="topbar">
    <strong class="brand">Tonika</strong>
    <span class="sub">拆曲 · 阶段一骨架</span>
  </header>

  <main class="page">
    <RouterView />
  </main>

</template>

<style scoped>

:root {
  --ink: #1f2328;
  --muted: #6b7280;
  --line: #e5e7eb;
  --paper: #fbfaf7;
  --accent: #8b2f2f;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Helvetica Neue', Arial,
    sans-serif;
}

body {
  margin: 0;
  background: var(--paper);
  color: var(--ink);
}


.topbar {
  display: flex;
  align-items: baseline;
  gap: 12px;
  padding: 16px 24px;
  border-bottom: 1px solid var(--line);
}

.brand { font-size: 20px; }
.sub { color: var(--muted); font-size: 13px; }
.page { max-width: 860px; margin: 0 auto; padding: 32px 24px 64px; }

</style>
