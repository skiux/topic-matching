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

/** Then the page says once that nothing can be changed */
const closed = computed(() => batch.status === 'CLOSED')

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
    <span v-if="!closed" class="hint reason">{{ roundCountFrozen(batch) }}</span>
  </el-form-item>

  <div class="rounds">
    <fieldset v-for="round in rounds" :key="round.field">
      <legend>{{ round.title }}</legend>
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
          class="limit"
          :min="1"
          :max="round.maxApplications"
          :precision="0"
          :disabled="!!round.frozen || undefined"
          :placeholder="round.field === 'allocationRound' ? '参与学生人数' : undefined"
        />
      </el-form-item>
      <p v-if="round.field === 'allocationRound' && !closed" class="hint">留空表示取参与学生人数</p>
      <p v-if="round.frozen && !closed" class="hint">{{ round.frozen }}</p>
    </fieldset>
  </div>
</template>

<style scoped>
.rounds {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(228px, 1fr));
  gap: 16px;
}

fieldset {
  min-width: 0;
  margin: 0;
  padding: 8px 14px 12px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
}

legend {
  padding: 0 6px;
  font-weight: 600;
}

fieldset .el-form-item {
  margin-bottom: 12px;
}

.reason {
  margin-left: 20px;
}

/* For the placeholder */
.limit {
  width: 190px;
}
</style>
