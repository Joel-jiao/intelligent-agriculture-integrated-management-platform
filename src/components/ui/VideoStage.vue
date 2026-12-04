<script setup lang="ts">
defineProps<{
  title?: string
  plot?: string
  live?: boolean
}>()
</script>

<template>
  <div class="video-stage">
    <div class="video-stage__empty">
      <b>未接入流媒体服务</b>
      <span>{{ title }} · {{ plot }}</span>
      <small>{{ live ? '设备在线，等待流媒体通道接入' : '设备离线' }}</small>
    </div>
  </div>
</template>

<style scoped>
.video-stage {
  position: relative;
  display: grid;
  place-items: center;
  width: 100%;
  aspect-ratio: 16 / 9;
  border-radius: 12px;
  background: #16211c;
  overflow: hidden;
}

.video-stage__empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 16px;
  text-align: center;
}

.video-stage__empty b {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.82);
}

.video-stage__empty span {
  font-size: 11.5px;
  color: rgba(255, 255, 255, 0.55);
}

.video-stage__empty small {
  font-size: 10.5px;
  color: rgba(255, 255, 255, 0.4);
}
</style>
