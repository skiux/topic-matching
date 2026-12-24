<script setup lang="ts">
import { ref } from 'vue'
import { updateMajorQuotas, type MajorQuota, type TopicQuotas } from '@/api/quotas'
import { useRowEdits } from '@/utils/rowEdits'

/** The major quotas of an approved topic, which can be overridden with a reason (BR-08) */
const { quotas, reload } = defineProps<{
  quotas: TopicQuotas
  disabled: boolean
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

function discardAll() {
  discard()
  reason.value = ''
}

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
  <el-form label-position="top" @submit.prevent="saveAll">
    <el-table :data="quotas.majors" row-key="majorId">
      <el-table-column prop="majorName" label="专业" min-width="112" />
      <el-table-column prop="calculatedQuota" label="计算配额" width="84" />
      <el-table-column label="覆盖值" width="176">
        <template #default="{ row }">
          <el-input-number
            :model-value="valueOf(row as MajorQuota)"
            :aria-label="`${row.majorName}的覆盖值`"
            :min="0"
            :precision="0"
            :disabled="disabled"
            placeholder="不覆盖"
            @update:model-value="edit(row as MajorQuota, $event)"
          />
          <div class="error">{{ errorOf(row as MajorQuota) }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="effectiveQuota" label="有效配额" width="84" />
      <el-table-column prop="occupied" label="已占用" width="70" />
      <el-table-column prop="overrideReason" label="覆盖的原因" min-width="96" />
    </el-table>
    <div v-if="changed.length" class="save">
      <el-form-item label="修改的原因" :error="errors.reason">
        <el-input v-model="reason" type="textarea" maxlength="500" show-word-limit required />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="submitting">保存配额</el-button>
      <el-button :disabled="submitting" @click="discardAll">放弃修改</el-button>
    </div>
  </el-form>
</template>

<style scoped>
.save {
  max-width: 640px;
  margin-top: 16px;
}
</style>
