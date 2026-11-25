// 全局弹框拖拽：按住 el-dialog 标题栏移动（事件委托，无需逐处加指令）
export function enableDialogDrag() {
  const style = document.createElement('style')
  style.textContent =
    '.el-dialog__header { cursor: move; user-select: none; } .el-dialog__headerbtn { cursor: pointer; }' +
    '.el-overlay-dialog { display: flex; } .el-overlay-dialog .el-dialog { margin: auto; }'
  document.head.appendChild(style)

  document.addEventListener('mousedown', (e) => {
    const target = e.target as HTMLElement
    const header = target.closest('.el-dialog__header')
    if (!header || target.closest('.el-dialog__headerbtn')) return
    const dialog = header.closest('.el-dialog') as HTMLElement | null
    if (!dialog) return
    e.preventDefault()
    const rect = dialog.getBoundingClientRect()
    const startX = e.clientX
    const startY = e.clientY
    const origLeft = rect.left
    const origTop = rect.top
    dialog.style.position = 'fixed'
    dialog.style.margin = '0'
    dialog.style.left = origLeft + 'px'
    dialog.style.top = origTop + 'px'
    const move = (ev: MouseEvent) => {
      dialog.style.left = origLeft + ev.clientX - startX + 'px'
      dialog.style.top = origTop + ev.clientY - startY + 'px'
    }
    const up = () => {
      document.removeEventListener('mousemove', move)
      document.removeEventListener('mouseup', up)
    }
    document.addEventListener('mousemove', move)
    document.addEventListener('mouseup', up)
  })
}