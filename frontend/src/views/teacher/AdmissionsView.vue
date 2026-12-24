<script setup lang="ts">
import { ref } from 'vue'
import { listTeacherAdmissions, type TeacherAdmission } from '@/api/teacherApplications'
import PageSection from '@/components/PageSection.vue'
import StatusTag from '@/components/StatusTag.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { useRefresh } from '@/utils/refresh'
import { sourceName } from '@/utils/selection'
import { ADMISSION_STATUSES } from '@/utils/status'

const { id } = defineProps<{ id: number }>()

const admissions = ref<TeacherAdmission[]>()

useRefresh(async () => {
  admissions.value = await listTeacherAdmissions(id)
})
</script>

<template>
  <UserBatchHeader :id="id" />
  <PageSection title="录取结果">
    <el-table v-if="admissions" :data="admissions" empty-text="暂无录取的学生">
      <el-table-column prop="topicTitle" label="题目" min-width="200" />
      <el-table-column prop="studentNo" label="学号" min-width="100" />
      <el-table-column prop="studentName" label="姓名" min-width="80" />
      <el-table-column prop="majorName" label="专业" min-width="120" />
      <el-table-column prop="className" label="班级" min-width="90" />
      <el-table-column label="来源" min-width="125" :formatter="sourceName" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <StatusTag :status="ADMISSION_STATUSES[(row as TeacherAdmission).status]" />
        </template>
      </el-table-column>
    </el-table>
  </PageSection>
</template>
