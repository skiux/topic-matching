<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { listTopics, type ReviewStatus, type TopicSummary } from '@/api/topics'
import BatchHeader from '@/components/BatchHeader.vue'
import PageSection from '@/components/PageSection.vue'
import StatusTag from '@/components/StatusTag.vue'
import { PAGE_SIZE, useAddressPages } from '@/utils/pages'
import { TOPIC_STATUSES } from '@/utils/status'

/** The conditions are in the address, so that they survive the review of one topic after the other */
const { id, status, keyword, page } = defineProps<{
  id: number
  status?: ReviewStatus
  keyword: string
  page: number
}>()

const batch = ref<BatchDetails>()
const {
  loaded: list,
  load,
  show,
} = useAddressPages(
  () => ({ status, keyword, page }),
  (page, size) => listTopics({ batchId: id, status, keyword: keyword || undefined }, page, size),
  ({ total }) => total,
)

onMounted(async () => {
  ;[batch.value] = await Promise.all([fetchBatch(id), load()])
})

/** What is being entered */
const entered = ref({ status, keyword })
watch([() => status, () => keyword], () => (entered.value = { status, keyword }))
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <PageSection title="题目列表">
      <el-form
        inline
        @submit.prevent="show({ status: entered.status, keyword: entered.keyword.trim() })"
      >
        <el-form-item label="状态">
          <el-select
            v-model="entered.status"
            class="status"
            clearable
            placeholder="全部（不含已撤下）"
          >
            <el-option
              v-for="({ text }, value) in TOPIC_STATUSES"
              :key="value"
              :value="value"
              :label="text"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="名称、工号或姓名包含">
          <el-input v-model="entered.keyword" class="keyword" autocomplete="off" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
        </el-form-item>
      </el-form>

      <template v-if="list">
        <el-table :data="list.items" row-key="id" empty-text="没有符合条件的题目">
          <el-table-column label="名称" min-width="222">
            <template #default="{ row }">
              <RouterLink :to="{ name: 'topic', params: { id: row.id }, query: $route.query }">{{
                row.title
              }}</RouterLink>
            </template>
          </el-table-column>
          <el-table-column
            label="教师"
            min-width="140"
            :formatter="(topic: TopicSummary) => `${topic.teacherName}（${topic.teacherNo}）`"
          />
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <StatusTag
                :status="TOPIC_STATUSES[(row as TopicSummary).reviewStatus]"
                :code="row.reviewStatus"
              />
            </template>
          </el-table-column>
          <el-table-column prop="capacity" label="容量" width="80" />
          <el-table-column prop="occupied" label="已占用" width="80" />
        </el-table>
        <el-pagination
          layout="total, prev, pager, next"
          :current-page="page"
          :page-size="PAGE_SIZE"
          :total="list.total"
          @update:current-page="show({ page: $event })"
        />
      </template>
    </PageSection>
  </template>
</template>

<style scoped>
.status {
  width: 180px;
}

.keyword {
  width: 140px;
}
</style>
