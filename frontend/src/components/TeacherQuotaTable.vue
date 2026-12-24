<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { BatchDetails } from '@/api/batches'
import { listTeacherQuotas, updateTeacherQuotas, type TeacherQuota } from '@/api/quotas'
import { batchFrozen } from '@/utils/batch'
import { PAGE_SIZE, usePages } from '@/utils/pages'
import { useRowEdits } from '@/utils/rowEdits'

/** All teachers with their quotas in the batch; without a quota a teacher does not take part */
const { batch } = defineProps<{ batch: BatchDetails }>()
const emit = defineEmits<{
  /** The quotas have been saved, or the server refused them because the batch has changed */
  change: []
}>()

const keyword = ref('')
const { page, list, loading, load, search } = usePages(
  (filter: string | undefined, page, size) => listTeacherQuotas(batch.id, filter, page, size),
  () => keyword.value.trim() || undefined,
)

const { submitting, changed, valueOf, errorOf, edit, discard, save } = useRowEdits<TeacherQuota>(
  () => list.value?.items ?? [],
  ({ teacherId }) => teacherId,
  ({ capacity }) => capacity,
  ['quotas', 'capacity'],
)
const unsaved = computed(() => changed.value.length > 0)
const frozen = computed(() => batchFrozen(batch))

onMounted(load)

async function reload() {
  emit('change')
  await load()
}

function saveAll() {
  // The server rejects an empty capacity and names the row
  const quotas = changed.value.map((row) => ({
    teacherId: row.teacherId,
    capacity: valueOf(row)!,
  }))
  return save(async () => {
    await updateTeacherQuotas(batch.id, quotas, reload)
    await reload()
  })
}
</script>

<template>
  <el-alert v-if="frozen" type="info" show-icon :closable="false" :title="frozen" />
  <el-form inline @submit.prevent="search">
    <el-form-item label="工号或姓名包含">
      <el-input v-model="keyword" :disabled="unsaved" autocomplete="off" />
    </el-form-item>
    <el-form-item>
      <el-button native-type="submit" :disabled="unsaved" :loading="loading">查询</el-button>
    </el-form-item>
  </el-form>

  <el-form v-if="list" class="quotas" @submit.prevent="saveAll">
    <el-table :data="list.items" row-key="teacherId" empty-text="没有符合条件的教师">
      <el-table-column prop="teacherNo" label="工号" min-width="90" />
      <el-table-column prop="name" label="姓名" min-width="100" />
      <el-table-column label="名额" width="180">
        <template #default="{ row }">
          <el-input-number
            :model-value="valueOf(row as TeacherQuota)"
            :aria-label="`${row.name}的名额`"
            :min="0"
            :precision="0"
            :disabled="!!frozen"
            placeholder="未设置"
            @update:model-value="edit(row as TeacherQuota, $event)"
          />
          <div class="error">{{ errorOf(row as TeacherQuota) }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="occupied" label="已占用" min-width="80" />
      <el-table-column prop="topicCapacity" label="有效题目的容量之和" min-width="166" />
    </el-table>
    <el-pagination
      v-model:current-page="page"
      layout="total, prev, pager, next"
      :page-size="PAGE_SIZE"
      :total="list.total"
      :disabled="loading || unsaved"
      @current-change="load"
    />
    <div v-if="!frozen || unsaved">
      <el-button
        type="primary"
        native-type="submit"
        :disabled="!!frozen || !unsaved"
        :loading="submitting"
      >
        保存名额
      </el-button>
      <el-button :disabled="!unsaved || submitting" @click="discard">放弃修改</el-button>
      <span v-if="unsaved" class="hint">
        有未保存的修改，请先{{ frozen ? '' : '保存或' }}放弃，再查询或换页
      </span>
    </div>
  </el-form>
</template>

<style scoped>
.quotas {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.quotas .hint {
  margin-left: 12px;
}
</style>
