<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchTeacherProfile, updateTeacherProfile, type TeacherProfile } from '@/api/profiles'
import PageSection from '@/components/PageSection.vue'
import { useSubmit } from '@/utils/submit'

const { submitting, errors, submit } = useSubmit()
/** As stored on the server */
const saved = ref<TeacherProfile>()
const entered = reactive({ title: '', researchArea: '', contact: '' })

function show(data: TeacherProfile) {
  saved.value = data
  entered.title = data.title ?? ''
  entered.researchArea = data.researchArea ?? ''
  entered.contact = data.contact ?? ''
}

onMounted(async () => show(await fetchTeacherProfile()))

function save() {
  return submit(async () => {
    const request = {
      title: entered.title.trim() || null,
      researchArea: entered.researchArea.trim() || null,
      contact: entered.contact.trim() || null,
    }
    show(await updateTeacherProfile(request))
    ElMessage.success('已保存')
  })
}
</script>

<template>
  <h1>个人资料</h1>
  <PageSection
    v-if="saved"
    :title="`${saved.name}（${saved.teacherNo}）`"
    hint="学生在题目详情中可以看到以下内容。"
  >
    <el-form label-position="top" class="form" @submit.prevent="save">
      <el-form-item label="职称" :error="errors.title">
        <el-input v-model="entered.title" maxlength="50" />
      </el-form-item>
      <el-form-item label="研究方向" :error="errors.researchArea">
        <el-input v-model="entered.researchArea" type="textarea" maxlength="500" show-word-limit />
      </el-form-item>
      <el-form-item label="联系方式" :error="errors.contact">
        <el-input v-model="entered.contact" maxlength="200" />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="submitting">保存</el-button>
    </el-form>
  </PageSection>
</template>

<style scoped>
.form {
  max-width: 640px;
}
</style>
