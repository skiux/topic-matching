<script setup lang="ts">
/** A part of a page on a card of its own; the slot `actions` is on the right of the heading */
defineProps<{ title?: string; hint?: string }>()
</script>

<template>
  <section>
    <div v-if="title || $slots.actions" class="head">
      <h2 v-if="title">{{ title }}</h2>
      <div class="actions"><slot name="actions" /></div>
    </div>
    <p v-if="hint" class="hint">{{ hint }}</p>
    <slot />
  </section>
</template>

<style scoped>
section {
  display: flex;
  flex-direction: column;
  gap: 16px;
  margin-top: 16px;
  padding: 20px 24px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
}

.head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.actions {
  margin-left: auto;
}

/* Belongs to the heading */
.head + .hint {
  margin-top: -10px;
}
</style>
