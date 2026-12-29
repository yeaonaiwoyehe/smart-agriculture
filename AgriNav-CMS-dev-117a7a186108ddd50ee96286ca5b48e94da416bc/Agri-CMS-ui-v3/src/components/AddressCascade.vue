<template>
  <div class="addr-cascade">
    <div class="addr-row">
      <el-select
        v-for="lv in LEVELS"
        :key="lv.key"
        v-model="picked[lv.key]"
        size="small"
        :placeholder="lv.placeholder"
        :disabled="!canUse(lv)"
        :loading="loading[lv.key]"
        clearable
        filterable
        class="addr-select"
        @change="(val) => onPick(lv, val)"
      >
        <el-option v-for="opt in options[lv.key]" :key="opt.code" :label="opt.name" :value="opt.code" />
      </el-select>
    </div>
    <div v-if="errorText" class="addr-error">{{ errorText }}</div>
    <div v-else class="addr-hint">
        {{ composedText ? `已选地址：${composedText}` : '请依次选择省 / 市 / 区县（乡镇可选）；所属行政村在上方单独选择，地址不再选到村' }}
    </div>
  </div>
</template>

<script setup>
/**
   * 行政区划四级级联（省/市/区县/乡镇；真实接口，S14.4A）
   * 村不再放在地块地址里：所属行政村由上方独立字段维护，用于台账按村统计/管理归属；
   * 地址只负责空间位置，避免与“所属行政村”重复选择。
 * 数据源：GET /landAddress/getProvince、POST /getCity|getDistrict|getVillage|getHamlet（{ code: 上级编码 }）
 * 仅输出拼接后的地址文本，因为后端 LandPlotVO 只接受 address 字符串，未定义行政区划编码字段。
 */
import { onMounted, reactive, ref } from 'vue'
import { listAddressLevel } from '@/services/api'

defineProps({
  modelValue: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue'])

  const LEVELS = [
    { key: 'province', parent: '', placeholder: '省' },
    { key: 'city', parent: 'province', placeholder: '市' },
    { key: 'district', parent: 'city', placeholder: '区县' },
    { key: 'village', parent: 'district', placeholder: '乡镇' }
  ]
  
  const options = reactive({ province: [], city: [], district: [], village: [] })
  const picked = reactive({ province: '', city: '', district: '', village: '' })
  const names = reactive({ province: '', city: '', district: '', village: '' })
  const loading = reactive({ province: false, city: false, district: false, village: false })
const errorText = ref('')
const composedText = ref('')
const depth = ref(0)

function canUse(lv) {
  if (loading[lv.key]) return false
  return lv.parent ? Boolean(picked[lv.parent]) : true
}

function syncModel() {
  const selected = LEVELS.map((lv) => names[lv.key]).filter(Boolean)
  depth.value = selected.length
  composedText.value = selected.join('')
  emit('update:modelValue', composedText.value)
}

async function loadLevel(lv, parentCode) {
  loading[lv.key] = true
  errorText.value = ''
  try {
    options[lv.key] = await listAddressLevel(lv.key, parentCode)
  } catch (err) {
    options[lv.key] = []
    const reason = err?.payload?.msg || err?.message || '未知错误'
    errorText.value = `${lv.placeholder}级行政区划加载失败：${reason}`
  } finally {
    loading[lv.key] = false
  }
}

// 上级变化时清空所有下级选项与旧值，避免提交不匹配的行政区划
function clearDownstream(index) {
  for (let i = index; i < LEVELS.length; i++) {
    const key = LEVELS[i].key
    options[key] = []
    picked[key] = ''
    names[key] = ''
  }
}

async function onPick(lv, val) {
  const index = LEVELS.indexOf(lv)
  const matched = options[lv.key].find((opt) => opt.code === val)
  names[lv.key] = matched ? matched.name : ''
  clearDownstream(index + 1)
  syncModel()
  const next = LEVELS[index + 1]
  if (val && next) await loadLevel(next, val)
}

  function reset() {
  LEVELS.forEach((lv) => {
    options[lv.key] = []
    picked[lv.key] = ''
    names[lv.key] = ''
  })
  errorText.value = ''
  composedText.value = ''
  depth.value = 0
  emit('update:modelValue', '')
    loadLevel(LEVELS[0], '')
  }

  // 供「河北师范大学」等演示默认值预选：按编码逐级加载并选中省/市/区县/乡镇
  async function selectCodes(codes) {
    if (!codes) return 0
    LEVELS.forEach((lv) => {
      options[lv.key] = []
      picked[lv.key] = ''
      names[lv.key] = ''
    })
    errorText.value = ''
    await loadLevel(LEVELS[0], '')
    for (let i = 0; i < LEVELS.length; i++) {
      const lv = LEVELS[i]
      const wanted = codes[lv.key]
      if (wanted === undefined || wanted === null || wanted === '') break
      const matched = options[lv.key].find((opt) => String(opt.code) === String(wanted))
      if (!matched) break
      picked[lv.key] = matched.code
      names[lv.key] = matched.name
      const next = LEVELS[i + 1]
      if (next) await loadLevel(next, matched.code)
    }
    syncModel()
    return depth.value
  }
  
  onMounted(() => loadLevel(LEVELS[0], ''))
  defineExpose({ reset, selectCodes, getDepth: () => depth.value })
</script>

<style scoped>
.addr-row {
  display: flex;
  gap: 6px;
  width: 100%;
}
.addr-select {
  flex: 1 1 0;
  min-width: 92px;
}
.addr-error {
  margin-top: 4px;
  font-size: 11px;
  color: var(--danger, #c53030);
}
.addr-hint {
  margin-top: 4px;
  font-size: 11px;
  color: var(--text-3, #8a94a6);
}
</style>
