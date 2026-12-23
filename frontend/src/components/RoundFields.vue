<script setup lang="ts">
import { computed } from 'vue'
import type { BatchDetails, UpdateRoundsRequest } from '@/api/batches'
import { resizeRounds, roundCountFrozen, roundFrozen } from '@/utils/batch'

/** The rounds of a batch without their time windows (FR-01), to be used inside a form */
const { batch } = defineProps<{ batch: BatchDetails; errors: Record<string, string> }>()
const settings = defineModel<UpdateRoundsRequest>({ required: true })

const roundCount = computed({
  get: () => settings.value.dualSelectionRounds.length,
  set: (count) => {
    settings.value.dualSelectionRounds = resizeRounds(
      settings.value.dualSelectionRounds,
      count,
      batch,
    )
  },
})

const rounds = computed(() => [
  ...settings.value.dualSelectionRounds.map((round, i) => ({
    settings: round,
    field: `dualSelectionRounds[${i}]`,
    title: `第 ${i + 1} 轮（双选）`,
    limitLabel: '每人志愿上限 K（处理分段数）',
    // SRS BR-10: at most 6 in the first round
    maxApplications: i === 0 ? 6 : undefined,
    frozen: roundFrozen(
      batch,
      batch.rounds.find(({ type, roundNo }) => type === 'DUAL_SELECTION' && roundNo === i + 1),
    ),
  })),
  {
    settings: settings.value.allocationRound,
    field: 'allocationRound',
    title: `第 ${roundCount.value + 1} 轮（调剂）`,
    limitLabel: '调剂志愿个数上限',
    maxApplications: undefined,
    frozen: roundFrozen(batch, batch.rounds.at(-1)),
  },
])
</script>

<template>
  <el-form-item label="双选轮数" :error="errors.dualSelectionRounds">
    <el-radio-group v-model="roundCount" :disabled="!!roundCountFrozen(batch) || undefined">
      <el-radio v-for="n in 3" :key="n" :value="n">{{ n }}</el-radio>
    </el-radio-group>
    <span class="reason">{{ roundCountFrozen(batch) }}</span>
  </el-form-item>

  <fieldset v-for="round in rounds" :key="round.field">
    <legend>{{ round.title }}</legend>
    <p v-if="round.frozen" class="reason">{{ round.frozen }}</p>
    <el-form-item :label="round.limitLabel" :error="errors[`${round.field}.preferenceLimit`]">
      <el-radio-group
        v-model="round.settings.preferenceLimit"
        :disabled="!!round.frozen || undefined"
      >
        <el-radio v-for="n in 3" :key="n" :value="n">{{ n }}</el-radio>
      </el-radio-group>
    </el-form-item>
    <el-form-item
      label="每题默认选报上限"
      :error="errors[`${round.field}.defaultApplicationLimit`]"
    >
      <el-input-number
        v-model="round.settings.defaultApplicationLimit"
        :min="1"
        :max="round.maxApplications"
        :precision="0"
        :disabled="!!round.frozen || undefined"
      />
      <span v-if="round.field === 'allocationRound'" class="hint">留空表示取参与学生人数</span>
    </el-form-item>
  </fieldset>
</template>

<style scoped>
fieldset {
  margin: 0 0 16px;
  padding: 12px 16px 0;
  border: 1px solid var(--el-border-color-light);
}

p {
  margin: 0 0 12px;
}

.hint,
.reason {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.hint,
span.reason {
  margin-left: 12px;
}
</style>
