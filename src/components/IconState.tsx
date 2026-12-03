import { cloneElement, type ReactElement, type SVGProps } from 'react'

/** Добавляет готовой иконке признак состояния data-ic-on: по его смене иконка анимируется (lib/iconMotion.ts) */
export default function IconState({ on, children }: { on: boolean | string; children: ReactElement<SVGProps<SVGSVGElement>> }) {
  return cloneElement(children, { 'data-ic-on': String(on) } as SVGProps<SVGSVGElement>)
}
