<script setup lang="ts">
import { ref, watch } from 'vue'
import { formatTime, parseTime } from '@/utils/time'

/**
 * An ISO 8601 instant, entered and shown in the business time zone; empty while the input is
 * incomplete. The browser's own input only handles text without a time zone. The date picker of
 * Element Plus converts to the zone of the browser, for example for its button "now".
 */
const instant = defineModel<string>({ required: true })

const toText = (value: string) => value && formatTime(value, 'YYYY-MM-DDTHH:mm')
const toInstant = (value: string) => value && parseTime(value)

const text = ref(toText(instant.value))

// Neither rewrites the text while it is typed nor cuts the seconds off an instant that is not edited
watch(instant, (value) => {
  if (value !== toInstant(text.value)) text.value = toText(value)
})

function enter(value: string) {
  text.value = value
  instant.value = toInstant(value)
}
</script>

<template>
  <el-input
    :model-value="text"
    type="datetime-local"
    min="2000-01-01T00:00"
    max="2099-12-31T23:59"
    required
    @update:model-value="enter"
  />
</template>
