import { normalizeImageUrl } from './image'

export function firstContentImage(content: string | null | undefined): string {
  const images = String(content || '').matchAll(
    /!\[[^\]]*\]\((?:<([^>]+)>|([^\s)]+))(?:\s+(?:"[^"]*"|'[^']*'))?\)|<img\b[^>]*?\s+src\s*=\s*["']([^"']+)["']/gi,
  )
  for (const image of images) {
    const source = (image[1] || image[2] || image[3] || '').trim()
    if (!source || (/^[a-z][\w+.-]*:/i.test(source) && !/^(?:https?:\/\/|data:image\/)/i.test(source))) continue
    return normalizeImageUrl(source)
  }
  return ''
}
