<template>
  <div class="welcome">
    <div class="landscape">
      <h2>你好，我是<span>田野通助手</span></h2>
      <p>{{ intro }}</p>
    </div>
    <template v-if="prompts.length">
      <div class="suggestions">
        <h3>试试这样问</h3>
        <button type="button" @click="alternate = !alternate">
          <el-icon><Refresh /></el-icon>换一组
        </button>
      </div>
      <div class="examples">
        <button v-for="p in prompts" :key="p.label" type="button" class="example"
          :class="p.tone" @click="$emit('choose', alternate ? p.more : p.ask)">
          <span class="topic-icon"><el-icon><component :is="p.icon" /></el-icon></span>
          <b>{{ p.label }}</b>
          <span class="question">{{ alternate ? p.more : p.ask }}</span>
          <el-icon class="arrow"><TopRight /></el-icon>
        </button>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { isAdminUser, isTeamLeader, isFinance } from '@/stores/permission'

defineEmits(['choose'])
  const alternate = ref(false)
  const topics = {
    task: { icon: 'Tickets', tone: 'green', label: '任务派单', ask: '目前有哪些待派单的农活任务？', more: '帮我看看待派农活和推荐派单。' },
  track: { icon: 'MapLocation', tone: 'amber', label: '轨迹分析', ask: '哪些作业轨迹存在异常？', more: '帮我汇总最近的作业异常。' },
  land: { icon: 'MapLocation', tone: 'green', label: '地块管理', ask: '我负责的地块有多少亩？', more: '帮我汇总各地块的面积。' },
  pricing: { icon: 'Tickets', tone: 'amber', label: '单价规则', ask: '结算时如何确定作业单价？', more: '如何查看当前的单价规则？' },
  detail: { icon: 'Document', tone: 'green', label: '结算明细', ask: '最近一笔结算金额是怎么组成的？', more: '如何核对补差单和原结算单？' },
  payment: { icon: 'Wallet', tone: 'blue', label: '结算查询', ask: '还有哪些结算单待付款？', more: '帮我汇总结算单的付款情况。' }
}
  const prompts = computed(() => {
    if (isAdminUser()) return [topics.task, topics.track, topics.payment]
  if (isTeamLeader()) return [topics.land, topics.pricing, topics.payment]
  if (isFinance()) return [topics.detail, topics.pricing, topics.payment]
  return []
})
const intro = computed(() => {
  if (isAdminUser()) return '从农机调度到作业结算，今天想先了解什么？'
  if (isFinance()) return '查单价、核明细，了解每笔结算的付款进度。'
  return '今天有什么农事需要我帮忙？'
})
</script>

<style scoped>
.welcome {
  width: var(--conversation-width);
  min-height: 100%;
  margin: auto;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding-block: clamp(14px, 4cqh, 36px);
}
.landscape {
  position: relative;
  isolation: isolate;
  display: flex;
  flex-direction: column;
  justify-content: center;
  border-radius: 20px;
  overflow: hidden;
  min-height: clamp(150px, 30cqh, 226px);
  background: linear-gradient(110deg, #e1f4eb, #eff8df);
  padding: 24px 4.5%;
}
.landscape::before {
  content: '';
  position: absolute;
  inset: 0 0 0 auto;
  width: 65%;
  z-index: -1;
  background: url('@/assets/images/assistant-fields.svg') 70% 52% / cover no-repeat;
  mask-image: linear-gradient(90deg, transparent, #000 42%);
}
h2, h3, p { margin: 0; }
h2 { color: #103f30; font-size: clamp(21px, 3cqw, 32px); line-height: 1.35; letter-spacing: -.5px; }
h2 span { color: #0c8052; }
p { color: #446956; font-size: clamp(12px, 1.45cqw, 14px); margin-top: 12px; line-height: 1.75; max-width: 47%; text-wrap: balance; }
.suggestions, button { display: flex; align-items: center; }
.suggestions { justify-content: space-between; margin: clamp(14px, 4cqh, 34px) 2px 12px; }
h3 { font-size: 15px; color: #213f33; font-weight: 650; }
button { font: inherit; color: #587267; background: none; border: 0; padding: 0; cursor: pointer; }
.suggestions button { gap: 5px; font-size: 12px; padding: 4px 0; }
.suggestions button:hover { color: #08744b; }
.examples { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: clamp(10px, 1.5cqw, 18px); }
.example {
  display: grid;
  grid-template-columns: auto 1fr auto;
  gap: 12px 10px;
  text-align: left;
  background: white;
  border: 1px solid #e0eae4;
  padding: clamp(12px, 1.7cqw, 19px);
  border-radius: 15px;
  box-shadow: 0 4px 14px #194a3606;
  transition: border-color .18s, box-shadow .18s;
}
.example:hover, .example:focus-visible { border-color: #8fc9ac; box-shadow: 0 5px 16px #14513210; }
.topic-icon { width: 34px; height: 34px; display: grid; place-items: center; font-size: 19px; border-radius: 10px; }
.green .topic-icon { color: #0b8759; background: #e3f7ed; }
.amber .topic-icon { color: #b67513; background: #fff3d9; }
.blue .topic-icon { color: #356fc4; background: #eaf2ff; }
b { color: #1a352c; font-size: 14px; font-weight: 650; }
.question { grid-column: 1 / -1; font-size: 13px; line-height: 1.6; }
.arrow { grid-area: 1 / 3; color: #849e91; font-size: 15px; }
.example:hover .arrow { color: #0b8759; }
@container (max-width: 720px) {
  .examples { grid-template-columns: 1fr; gap: 7px; }
  .example { grid-template-columns: auto auto 1fr auto; gap: 9px; padding: 9px 12px; border-radius: 12px; }
  .arrow, .question { grid-area: auto; }
  .topic-icon { width: 29px; height: 29px; font-size: 16px; }
  .landscape { min-height: clamp(118px, 24cqh, 158px); padding: 18px 4%; }
  .landscape::before { width: 68%; background-size: cover; background-position: 73% center; }
  p { max-width: 48%; margin-top: 7px; }
  h2, h2 span { display: block; font-size: 20px; }
  .suggestions { margin: 14px 2px 8px; }
}
@container (max-width: 500px) {
  .example { grid-template-columns: auto 1fr auto; }
  b, p { display: none; }
  .landscape::before { width: 69%; background-position: 68% center; }
  .landscape { min-height: clamp(100px, 22cqh, 139px); }
  .question { font-size: 12px; }
  h2 { font-size: 16px; }
  h2 span { margin-top: 3px; }
}
@container (max-height: 500px) {
  .welcome { padding-block: 10px; }
  .suggestions { margin: 8px 1px 5px; }
  .landscape { min-height: 86px; padding-block: 10px; }
  .landscape::before { max-width: 350px; background-position-y: 65%; }
  .example { padding-block: 6px; }
  .topic-icon { width: 24px; height: 24px; }
  p { display: none; }
}
@container (max-height: 415px) and (max-width: 720px) {
  .welcome { padding-block: 6px; }
  .landscape { min-height: 72px; padding-block: 6px; }
  .landscape::before { max-width: 270px; }
  .suggestions { margin: 4px 1px; }
  .examples { gap: 4px; }
  .example { padding-block: 4px; }
}
</style>
