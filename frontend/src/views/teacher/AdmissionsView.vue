<script setup lang="ts">
import { ref } from 'vue'
import { listTeacherAdmissions, type TeacherAdmission } from '@/api/teacherApplications'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { useRefresh } from '@/utils/refresh'
import { ADMISSION_STATUS_NAMES, sourceName } from '@/utils/selection'

const { id } = defineProps<{ id: number }>()

const admissions = ref<TeacherAdmission[]>()

useRefresh(async () => {
  admissions.value = await listTeacherAdmissions(id)
})
</script>

<template>
  <UserBatchHeader :id="id" />
  <h1>录取结果</h1>
  <el-table v-if="admissions" :data="admissions" empty-text="暂无录取的学生">
    <el-table-column prop="topicTitle" label="题目" min-width="160" />
    <el-table-column prop="studentNo" label="学号" />
    <el-table-column prop="studentName" label="姓名" />
    <el-table-column prop="majorName" label="专业" />
    <el-table-column prop="className" label="班级" />
    <el-table-column label="来源" :formatter="sourceName" />
    <el-table-column
      label="状态"
      :formatter="({ status }: TeacherAdmission) => ADMISSION_STATUS_NAMES[status]"
    />
  </el-table>
</template>
