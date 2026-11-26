<script setup lang="ts">
const paths = {
  activity: 'M3 12h2c2-5 3.5-5 5.5 0s3.5 5 5.5 0 3.5-5 5 0',
  history: 'M3 12a9 9 0 1 1 2.65 6.36M3 12V6m0 6h6m3-5v5l3 2',
  sun: 'M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5M17 12a5 5 0 1 1-10 0 5 5 0 0 1 10 0Z',
  moon: 'M20.5 15.1A8.8 8.8 0 0 1 8.9 3.5 8.9 8.9 0 1 0 20.5 15.1Z',
  previous: 'm14 6-6 6 6 6',
  next: 'm10 6 6 6-6 6',
  close: 'm6 6 12 12M18 6 6 18',
  reply: 'M20 15a2 2 0 0 1-2 2h-8l-5 3v-3H4V6h16v9ZM8 10h8m-8 3h5',
  eye: 'M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6-10-6-10-6Zm12.5 0a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0Z',
  section: 'M4 4h6v6H4zm10 0h6v6h-6zM4 14h6v6H4zm10 0h6v6h-6z',
  rank: 'M4 20h16M6 16v-5m6 5V4m6 12V8',
  back: 'M20 12H4m7-7-7 7 7 7',
  refresh: 'M20 10a8 8 0 1 0-.9 6M20 5v5h-5',
  search: 'M20 20l-4.5-4.5M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0Z',
  more: 'M5 12h.1m6.9 0h.1m6.9 0h.1',
  bell: 'M5 16h14l-2-3V9a5 5 0 1 0-10 0v4l-2 3Zm5 4h4',
  bellOff: 'M5 4l14 16M9 5a5 5 0 0 1 8 4v4l2 3h-3m-6 4h4m-7-9v2l-2 3h6',
  heart: 'M12 20 4.7 13a5 5 0 0 1 7.3-6.7A5 5 0 0 1 19.3 13L12 20Z',
  share: 'M13 11 20 4m-5 0h5v5M11 6H5v13h13v-6',
  settings: 'M4 7h16M4 12h16M4 17h16M8 5v4m8 1v4m-6 1v4',
  image: 'M4 4h16v16H4zM4 16l5-5 3 3 3-3 5 5M16 8h.1',
  edit: 'm15 5 4 4m-13 5L16.5 3.5l4 4L10 18H6v-4Zm-2 6h16',
  bold: 'M7 4h6a4 4 0 0 1 0 8H7m0-8v16h7a4 4 0 0 0 0-8H7',
  italic: 'M11 4h8M5 20h8m2-16-6 16',
  heading: 'M5 5v14M19 5v14M5 12h14',
  quote: 'M5 5v14m5-12h9m-9 5h7m-7 5h9',
  code: 'm9 7-5 5 5 5m6-10 5 5-5 5m-1-14-4 18',
  list: 'M8 6h12M8 12h12M8 18h12M4 6h.1m-.1 6h.1m-.1 6h.1',
  orderedList: 'M10 6h10m-10 6h10m-10 6h10M4 4l1-1v5m-2 0h4m-4 4a2 2 0 0 1 4 0c0 1.5-4 2-4 4h4',
  bookmark: 'M6 3h12v18l-6-4-6 4V3Z',
  send: 'm3 4 18 8-18 8 3-8-3-8Zm3 8h15',
  check: 'm5 12 4 4L19 6',
  link: 'm10 13 4-4m-6 6-1 1a3.5 3.5 0 1 1-5-5l4-4a3.5 3.5 0 0 1 5 0m2 2 1-1a3.5 3.5 0 1 1 5 5l-4 4a3.5 3.5 0 0 1-5 0',
  plus: 'M12 5v14M5 12h14',
  copy: 'M8 8h12v12H8zM16 8V4H4v12h4',
  users: 'M16 20v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2m16 0v-2a4 4 0 0 0-3-4m-4-7a3 3 0 1 1-6 0 3 3 0 0 1 6 0Zm3-3a3 3 0 0 1 0 6',
  report: 'M5 21V4m0 1c5-5 9 4 14 0v11c-5 4-9-5-14 0',
  trash: 'M4 7h16M9 7V4h6v3m3 0-1 13H7L6 7m4 4v5m4-5v5',
}
defineProps<{ name: keyof typeof paths }>()
</script>

<template>
  <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">
    <path :d="paths[name]" />
  </svg>
</template>
