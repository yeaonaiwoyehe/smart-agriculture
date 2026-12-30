<template>
  <div class="page">
    <PageHeader title="异常上报管理" desc="上报异常工单、查看处理进度并填写处理结果" />
    <AgentAlertPanel />
  </div>
</template>

<script setup>
import PageHeader from '@/components/PageHeader.vue'
import AgentAlertPanel from '@/components/AgentAlertPanel.vue'
</script>
