<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { BatchDetails } from '@/api/batches'
import { updateApplicationLimit, type RoundLimit } from '@/api/quotas'
import { roundFrozen } from '@/utils/batch'
import { useSubmit } from '@/utils/submit'

/** How many applications a topic may have in one round (BR-10) */
const { batch, topicId, limit, reload } = defineProps<{
  batch: BatchDetails
  topicId: number
  limit: RoundLimit
  reload: () => Promise<void>
}>()

const { submitting, errors, submit } = useSubmit()
const value = ref(limit.applicationLimit)
watch(
  () => limit.applicationLimit,
  (saved) => (value.value = saved),
)
// An error is about the former value
watch(value, () => (errors.value = {}))

const allocation = computed(() => limit.type === 'ALLOCATION')
const frozen = computed(() =>
  roundFrozen(
    batch,
    batch.rounds.find(({ id }) => id === limit.roundId),
  ),
)

function save() {
  return submit(async () => {
    await updateApplicationLimit(limit.roundId, topicId, value.value!, reload)
    await reload()
  })
}
</script>

<template>
  <el-form inline @submit.prevent="save">
    <el-form-item
      :label="`第 ${limit.roundNo} 轮（${allocation ? '调剂' : '双选'}）`"
      :error="errors['limits[0].applicationLimit']"
    >
      <!-- SRS BR-10: at most 6 in the first round -->
      <el-input-number
        v-model="value"
        class="limit"
        :min="1"
        :max="limit.roundNo === 1 ? 6 : undefined"
        :precision="0"
        :value-on-clear="limit.applicationLimit"
        :disabled="!!frozen"
        :placeholder="allocation ? '参与学生人数' : undefined"
      />
    </el-form-item>
    <el-form-item>
      <span v-if="frozen" class="hint">{{ frozen }}；有效志愿 {{ limit.activeCount }} 个</span>
      <el-button
        v-else
        native-type="submit"
        :disabled="!value || value === limit.applicationLimit"
        :loading="submitting"
      >
        保存上限
      </el-button>
    </el-form-item>
  </el-form>
</template>

<style scoped>
/* For the placeholder */
.limit {
  width: 190px;
}
</style>
