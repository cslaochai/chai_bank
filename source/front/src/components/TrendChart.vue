<script setup>
import { computed, ref } from 'vue'

/**
 * 轻量走势图：柱 + 折线混排，纯 SVG 手绘，不引第三方图表库。
 *
 * <p>宽度按容器自适应（viewBox 等比缩放），高度固定。数值悬停出浮层，避免图表上再堆一堆文字。
 */
const props = defineProps({
  labels: { type: Array, default: () => [] },
  series: { type: Array, default: () => [] },
  formatter: { type: Function, default: v => String(v) },
  height: { type: Number, default: 180 },
  yTicks: { type: Number, default: 4 }
})

const W = 640
const padLeft = 62
const padRight = 14
const padTop = 14
const padBottom = 26

const plotW = computed(() => W - padLeft - padRight)
const plotH = computed(() => props.height - padTop - padBottom)

const maxValue = computed(() => {
  let m = 0
  props.series.forEach(s => s.values.forEach(v => { if (Number(v) > m) m = Number(v) }))
  return m > 0 ? m : 1
})

const scale = computed(() => {
  const raw = maxValue.value / props.yTicks
  const mag = Math.pow(10, Math.floor(Math.log10(raw || 1)))
  const step = Math.ceil(raw / mag) * mag
  return step * props.yTicks
})

const ticks = computed(() => {
  const list = []
  for (let i = 0; i <= props.yTicks; i++) {
    const value = (scale.value / props.yTicks) * i
    list.push({ value, y: padTop + plotH.value - (value / scale.value) * plotH.value })
  }
  return list
})

const band = computed(() => (props.labels.length ? plotW.value / props.labels.length : plotW.value))

const bars = computed(() => props.series.filter(s => s.type !== 'line'))
const lines = computed(() => props.series.filter(s => s.type === 'line'))

const barWidth = computed(() => {
  const n = bars.value.length || 1
  return Math.min(22, (band.value * 0.56) / n)
})

function centerX(i) {
  return padLeft + band.value * (i + 0.5)
}

function valueY(v) {
  return padTop + plotH.value - (Math.min(Number(v), scale.value) / scale.value) * plotH.value
}

function barX(seriesIndex, i) {
  const groupW = barWidth.value * bars.value.length
  return centerX(i) - groupW / 2 + seriesIndex * barWidth.value
}

function barW() {
  return Math.max(barWidth.value - 2, 2)
}

function barH(v) {
  return Math.max(padTop + plotH.value - valueY(v), 0)
}

function linePath(series) {
  return series.values
    .map((v, i) => `${i === 0 ? 'M' : 'L'}${centerX(i).toFixed(1)},${valueY(v).toFixed(1)}`)
    .join(' ')
}

const hover = ref(-1)

/** 点多的时候隔几个标一次横轴，避免日期挤在一起。 */
const labelStep = computed(() => Math.ceil(props.labels.length / 10))

function onMove(event) {
  const rect = event.currentTarget.getBoundingClientRect()
  const ratio = (event.clientX - rect.left) / rect.width
  const x = ratio * W
  const idx = Math.floor((x - padLeft) / band.value)
  hover.value = idx >= 0 && idx < props.labels.length ? idx : -1
}

const tipStyle = computed(() => {
  if (hover.value < 0) return {}
  const ratio = centerX(hover.value) / W
  return {
    left: `${Math.min(Math.max(ratio * 100, 12), 88)}%`
  }
})
</script>

<template>
  <div class="trend">
    <div class="trend-legend">
      <span v-for="s in series" :key="s.name" class="legend-item">
        <i :style="{ background: s.color, borderRadius: s.type === 'line' ? '50%' : '2px' }" />
        {{ s.name }}
      </span>
    </div>
    <div class="trend-body" @mousemove="onMove" @mouseleave="hover = -1">
      <svg :viewBox="`0 0 ${W} ${height}`" class="trend-svg">
        <g v-for="t in ticks" :key="t.value">
          <line :x1="padLeft" :x2="W - padRight" :y1="t.y" :y2="t.y" class="grid" />
          <text :x="padLeft - 8" :y="t.y + 4" text-anchor="end" class="axis-y">{{ formatter(t.value) }}</text>
        </g>
        <template v-for="(s, si) in bars" :key="s.name">
          <rect v-for="(v, i) in s.values" :key="i"
                :x="barX(si, i)" :y="valueY(v)" :width="barW()" :height="barH(v)"
                :fill="s.color" rx="2" />
        </template>
        <template v-for="s in lines" :key="s.name">
          <path :d="linePath(s)" fill="none" :stroke="s.color" stroke-width="2" stroke-linejoin="round" />
          <circle v-for="(v, i) in s.values" :key="i" :cx="centerX(i)" :cy="valueY(v)" r="2.6" :fill="s.color" />
        </template>
        <text v-for="(label, i) in labels" v-show="i % labelStep === 0 || i === labels.length - 1"
              :key="label + i" :x="centerX(i)" :y="height - 8"
              text-anchor="middle" class="axis-x">{{ label }}</text>
        <line v-if="hover >= 0" :x1="centerX(hover)" :x2="centerX(hover)" :y1="padTop"
              :y2="padTop + plotH" class="cursor" />
      </svg>
      <div v-if="hover >= 0" class="trend-tip" :style="tipStyle">
        <div class="tip-title">{{ labels[hover] }}</div>
        <div v-for="s in series" :key="s.name" class="tip-row">
          <i :style="{ background: s.color }" />
          <span class="tip-name">{{ s.name }}</span>
          <span class="tip-value">{{ formatter(s.values[hover]) }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.trend { width: 100%; }
.trend-legend { display: flex; gap: 16px; padding: 0 4px 6px; }
.legend-item { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: #606266; white-space: nowrap; }
.legend-item i { width: 8px; height: 8px; display: inline-block; }
.trend-body { position: relative; }
.trend-svg { width: 100%; height: auto; display: block; overflow: visible; }
.grid { stroke: #ebeef5; stroke-width: 1; }
.cursor { stroke: #c0c4cc; stroke-dasharray: 3 3; stroke-width: 1; }
.axis-y { font-size: 10px; fill: #909399; }
.axis-x { font-size: 10px; fill: #909399; }
.trend-tip {
  position: absolute; top: 8px; transform: translateX(-50%);
  background: rgba(48, 49, 51, 0.92); color: #fff; border-radius: 4px;
  padding: 6px 10px; font-size: 12px; pointer-events: none; white-space: nowrap; z-index: 3;
}
.tip-title { color: #c0c4cc; margin-bottom: 4px; }
.tip-row { display: flex; align-items: center; gap: 6px; line-height: 18px; }
.tip-row i { width: 6px; height: 6px; border-radius: 50%; display: inline-block; }
.tip-name { color: #dcdfe6; }
.tip-value { margin-left: auto; padding-left: 12px; font-variant-numeric: tabular-nums; }
</style>