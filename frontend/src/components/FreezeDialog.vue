<script setup lang="ts">
import { ref } from 'vue'
import { freezeAllocation } from '@/api/allocations'
import { useSubmit } from '@/utils/submit'
import { isShort, type Supply } from '@/utils/supply'

/** Freezes the allocation round; if there are too few places, that needs a reason (BR-08) */
const { roundId, supply, reload } = defineProps<{
  roundId: number
  supply: Supply
  /** Also closes the dialog */
  reload: () => Promise<void>
}>()
const emit = defineEmits<{ close: [] }>()

const { submitting, errors, submit } = useSubmit()
const reason = ref('')

function freeze() {
  return submit(async () => {
    await freezeAllocation(roundId, isShort(supply) ? reason.value : null, reload)
    await reload()
  })
}
</script>

<template>
  <el-dialog
    :model-value="true"
    title="冻结并生成方案"
    width="520px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <el-form id="freeze-form" label-position="top" @submit.prevent="freeze">
      <p>
        冻结后系统保存数据快照，用种子算出方案。种子在第一次冻结时生成，之后不变。提交或作废方案之前，名额、题目、录取和参与名单都不能修改。
      </p>
      <el-form-item
        v-if="isShort(supply)"
        label="名额不足，仍要冻结的原因"
        :error="errors.confirmationReason"
      >
        <el-input v-model="reason" type="textarea" maxlength="500" show-word-limit required />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="submitting" @click="emit('close')">取消</el-button>
      <el-button type="primary" native-type="submit" form="freeze-form" :loading="submitting"
        >确认冻结</el-button
      >
    </template>
  </el-dialog>
</template>
