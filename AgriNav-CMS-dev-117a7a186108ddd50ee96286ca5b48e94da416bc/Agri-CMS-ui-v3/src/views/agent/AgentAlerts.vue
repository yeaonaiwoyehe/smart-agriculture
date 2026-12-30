<template>
  <div class="page">
    <PageHeader title="异常上报管理" desc="上报异常工单、查看处理进度并填写处理结果" />
    <el-alert
      class="mt-3"
      type="info"
      :closable="false"
      show-icon
      title="可通过本页或对话中的「我要上报异常」提交异常工单；管理员可在本页处理工单并填写处理结果。"
    />
    <AgentAlertPanel />
  </div>
</template>

<script setup>
import PageHeader from '@/components/PageHeader.vue'
import AgentAlertPanel from '@/components/AgentAlertPanel.vue'
</script>
