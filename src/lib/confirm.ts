import { ask } from '@tauri-apps/plugin-dialog'

/*
 * Вопрос «Да/Нет». В Tauri плагин dialog подменяет window.confirm на асинхронный, и тот зовёт
 * команду plugin:dialog|confirm, которой в плагине 2.7 уже нет (ACL её не пускает): Promise
 * отклоняется, а в условии он всегда «истинен» — раньше удаление шло без вопроса. Поэтому в Tauri
 * спрашиваем через ask() (команда message, разрешена dialog:default), в браузере — обычный confirm.
 * Ошибка диалога = «нет»: без ответа пользователя ничего не удаляем.
 */
export async function askConfirm(message: string): Promise<boolean> {
  if (typeof window === 'undefined' || !('__TAURI_INTERNALS__' in window)) return window.confirm(message)
  try {
    return await ask(message, { title: 'Playly', kind: 'warning' })
  } catch (e) {
    console.warn('Не удалось показать вопрос:', e)
    return false
  }
}
