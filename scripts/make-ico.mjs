// 将多尺寸 PNG 打包为 ICO（PNG 压缩条目，Vista+ 支持）
import { readFileSync, writeFileSync } from 'node:fs'
import { join, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const dir = join(dirname(fileURLToPath(import.meta.url)), '..', 'frontend', 'build-tools')
const sizes = [256, 128, 64, 48, 32, 16]
const images = sizes.map(s => readFileSync(join(dir, `icon-${s}.png`)))

const header = Buffer.alloc(6)
header.writeUInt16LE(0, 0)
header.writeUInt16LE(1, 2)
header.writeUInt16LE(sizes.length, 4)

let offset = 6 + sizes.length * 16
const entries = []
for (let i = 0; i < sizes.length; i++) {
  const e = Buffer.alloc(16)
  e.writeUInt8(sizes[i] === 256 ? 0 : sizes[i], 0)
  e.writeUInt8(sizes[i] === 256 ? 0 : sizes[i], 1)
  e.writeUInt8(0, 2)
  e.writeUInt8(0, 3)
  e.writeUInt16LE(1, 4)
  e.writeUInt16LE(32, 6)
  e.writeUInt32LE(images[i].length, 8)
  e.writeUInt32LE(offset, 12)
  entries.push(e)
  offset += images[i].length
}
writeFileSync(join(dir, 'icon.ico'), Buffer.concat([header, ...entries, ...images]))
console.log('icon.ico generated')