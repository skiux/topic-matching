<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { listTopics, type ReviewStatus, type TopicSummary } from '@/api/topics'
import BatchHeader from '@/components/BatchHeader.vue'
import { PAGE_SIZE, usePages } from '@/utils/pages'
import { REVIEW_STATUSES, reviewStatusText } from '@/utils/topic'

const { id } = defineProps<{ id: number }>()

const batch = ref<BatchDetails>()
const status = ref<ReviewStatus>()
const keyword = ref('')
const { page, list, loading, load, search } = usePages(listTopics, () => ({
  batchId: id,
  status: status.value,
  keyword: keyword.value.trim() || undefined,
}))

onMounted(async () => {
  ;[batch.value] = await Promise.all([fetchBatch(id), load()])
})
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <el-form inline @submit.prevent="search">
      <el-form-item label="状态">
        <el-select v-model="status" class="status" clearable placeholder="全部（不含已撤下）">
          <el-option
            v-for="value in REVIEW_STATUSES"
            :key="value"
            :value="value"
            :label="reviewStatusText(value)"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="名称、工号或姓名包含">
        <el-input v-model="keyword" autocomplete="off" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
      </el-form-item>
    </el-form>

    <template v-if="list">
      <el-table :data="list.items" empty-text="没有符合条件的题目">
        <el-table-column label="名称" min-width="240">
          <template #default="{ row }">
            <RouterLink :to="{ name: 'topic', params: { id: row.id } }">{{ row.title }}</RouterLink>
          </template>
        </el-table-column>
        <el-table-column
          label="教师"
          :formatter="(topic: TopicSummary) => `${topic.teacherName}（${topic.teacherNo}）`"
        />
        <el-table-column
          label="状态"
          :formatter="(topic: TopicSummary) => reviewStatusText(topic.reviewStatus)"
        />
        <el-table-column prop="capacity" label="容量" width="100" />
        <el-table-column prop="occupied" label="已占用" width="100" />
      </el-table>
      <el-pagination
        v-model:current-page="page"
        class="pages"
        layout="total, prev, pager, next"
        :page-size="PAGE_SIZE"
        :total="list.total"
        :disabled="loading"
        @current-change="load"
      />
    </template>
  </template>
</template>

<style scoped>
.status {
  width: 220px;
}

.pages {
  margin-top: 16px;
}
</style>
