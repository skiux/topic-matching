<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchBatch, type BatchDetails, type Round } from '@/api/batches'
import { publishRound } from '@/api/publications'
import BatchHeader from '@/components/BatchHeader.vue'
import PublicationReader from '@/components/PublicationReader.vue'
import { confirm, useSubmit } from '@/utils/submit'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()
const batch = ref<BatchDetails>()
const reader = useTemplateRef('reader')

async function load() {
  // The reader appears with the batch and then loads its data itself
  ;[batch.value] = await Promise.all([fetchBatch(id), reader.value?.load()])
}

onMounted(load)

const rounds = computed(() => batch.value?.rounds.filter(({ type }) => type === 'DUAL_SELECTION'))

/** Why the results of a round cannot be published at present */
function refusal({ status }: Round): string | undefined {
  if (batch.value?.status === 'CLOSED') return '批次已结束，不能再发布'
  return status === 'CLOSED' ? undefined : '结算后可以发布'
}

async function publish(round: Round) {
  const text = `公示对本批次的全部学生和教师可见，发布后不能撤回，之后的修改只能发布新版本。确定发布第 ${round.roundNo} 轮公示吗？`
  if (!(await confirm(text))) return
  await submit(async () => {
    const before = reader.value?.publications
    const { publication } = await publishRound(round.id, load)
    if (before?.some((other) => other.id === publication.id)) {
      ElMessage.info(`第 ${round.roundNo} 轮的结果没有变化，没有产生新版本`)
    }
    await reader.value?.load(publication.id)
  })
}
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <p v-for="round in rounds" :key="round.id">
      <el-button type="primary" :disabled="submitting || !!refusal(round)" @click="publish(round)">
        发布第 {{ round.roundNo }} 轮公示
      </el-button>
      <span class="reason">{{ refusal(round) }}</span>
    </p>
    <PublicationReader ref="reader" :batch-id="id" />
  </template>
</template>

<style scoped>
.reason {
  margin-left: 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
