<script setup lang="ts">
import MajorList from '@/components/MajorList.vue'
import PeopleImport from '@/components/PeopleImport.vue'
</script>

<template>
  <h1>人员导入</h1>
  <MajorList />
  <PeopleImport kind="students" title="学生" :columns="['学号', '姓名', '专业', '班级']">
    <p>学号已存在时更新姓名和班级；专业不能通过导入更改，须在参与名单页面更正。</p>
  </PeopleImport>
  <PeopleImport kind="teachers" title="教师" :columns="['工号', '姓名', '职称', '研究方向']">
    <p>职称和研究方向可以不填；工号已存在时，空的单元格不清除原有内容。</p>
  </PeopleImport>
</template>

<style scoped>
p {
  font-size: 14px;
}
</style>
