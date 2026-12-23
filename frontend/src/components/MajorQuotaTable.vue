<script setup lang="ts">
import { ref } from 'vue'
import { updateMajorQuotas, type MajorQuota, type TopicQuotas } from '@/api/quotas'
import { useRowEdits } from '@/utils/rowEdits'

/** The major quotas of an approved topic, which can be overridden with a reason (BR-08) */
const { quotas, reload } = defineProps<{
  quotas: TopicQuotas
  /** Why the quotas cannot be changed at present */
  frozen?: string
  reload: () => Promise<void>
}>()

const { submitting, errors, changed, valueOf, errorOf, edit, discard, save } =
  useRowEdits<MajorQuota>(
    () => quotas.majors,
    ({ majorId }) => majorId,
    ({ overrideQuota }) => overrideQuota,
    ['overrides', 'overrideQuota'],
  )
const reason = ref('')

function saveAll() {
  const overrides = changed.value.map((row) => ({
    majorId: row.majorId,
    overrideQuota: valueOf(row),
  }))
  return save(async () => {
    await updateMajorQuotas(quotas.topicId, { overrides, reason: reason.value }, reload)
    await reload()
    reason.value = ''
  })
}
</script>

<template>
  <p class="hint">
    配额是上限，各专业配额之和可以大于题目容量。覆盖值不能低于该专业已占用的数量，不能高于题目容量，留空表示用计算配额；轮次进行中只能调增。
  </p>
  <el-form label-position="top" @submit.prevent="saveAll">
    <el-table :data="quotas.majors" row-key="majorId">
      <el-table-column prop="majorName" label="专业" />
      <el-table-column prop="calculatedQuota" label="计算配额" width="100" />
      <el-table-column label="覆盖值" width="260">
        <template #default="{ row }">
          <el-input-number
            :model-value="valueOf(row as MajorQuota)"
            :aria-label="`${row.majorName}的覆盖值`"
            :min="0"
            :precision="0"
            :disabled="!!frozen"
            placeholder="不覆盖"
            @update:model-value="edit(row as MajorQuota, $event)"
          />
          <div class="error">{{ errorOf(row as MajorQuota) }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="effectiveQuota" label="有效配额" width="100" />
      <el-table-column prop="occupied" label="已占用" width="100" />
      <el-table-column prop="overrideReason" label="覆盖的原因" />
    </el-table>
    <p v-if="frozen" class="hint">{{ frozen }}</p>
    <template v-else>
      <el-form-item class="reason" label="修改的原因" :error="errors.reason">
        <el-input v-model="reason" type="textarea" maxlength="500" show-word-limit required />
      </el-form-item>
      <el-button native-type="submit" :disabled="!changed.length" :loading="submitting">
        保存配额
      </el-button>
      <el-button :disabled="!changed.length || submitting" @click="discard">放弃修改</el-button>
    </template>
  </el-form>
</template>

<style scoped>
.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.reason {
  max-width: 600px;
  margin-top: 16px;
}

.error {
  font-size: 12px;
  color: var(--el-color-danger);
}
</style>
