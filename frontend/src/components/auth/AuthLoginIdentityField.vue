<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  modelValue: string
  id: string
  errorId: string
  label: string
  type: 'tel' | 'email'
  placeholder: string
  error: string
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const model = computed({
  get: () => props.modelValue,
  set: (value: string) => emit('update:modelValue', value),
})
</script>

<template>
  <div class="grid grid-cols-[3.25rem_minmax(0,1fr)] items-start gap-1.5">
    <label :for="id" class="pt-2.5 text-sm font-medium">{{ label }}</label>
    <div class="min-w-0">
      <input
        v-model.trim="model"
        :id="id"
        :type="type"
        autocomplete="username"
        :placeholder="placeholder"
        :aria-invalid="Boolean(error)"
        :aria-describedby="error ? errorId : undefined"
        class="ui-field min-w-0 text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
      />
      <p v-if="error" :id="errorId" role="alert" class="mt-1 text-xs text-red-600">{{ error }}</p>
    </div>
  </div>
</template>
