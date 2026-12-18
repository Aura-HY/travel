interface TravelSceneProps {
  className?: string
}

/**
 * 轻量 SVG 场景，替代位图插画：层叠草坡、太阳、云和路径。
 * 通过 CSS 控制尺寸/位置，可作为卡片背景或空态装饰。
 */
export function TravelScene({ className = '' }: TravelSceneProps) {
  return (
    <svg
      className={`travel-scene ${className}`.trim()}
      viewBox="0 0 240 160"
      role="presentation"
      aria-hidden="true"
      focusable="false"
    >
      <circle cx="194" cy="36" r="22" fill="var(--color-sun, #f4d98b)" opacity="0.9" />
      <g fill="#ffffff" opacity="0.8">
        <ellipse cx="58" cy="36" rx="22" ry="9" />
        <ellipse cx="74" cy="33" rx="16" ry="8" />
        <ellipse cx="42" cy="39" rx="12" ry="6" />
      </g>
      <path d="M0 104c30-24 54-19 82-4 25 13 42 8 66-7 29-18 58-14 92 7v60H0Z" fill="var(--color-sky, #bfe2f4)" opacity="0.85" />
      <path d="M0 126c34-22 62-16 92 0 30 15 55 10 82-4 25-12 45-11 66 2v36H0Z" fill="var(--color-grass, #a9ca62)" opacity="0.85" />
      <path d="M22 154c38-30 61-39 94-35 28 4 48 17 76 35" fill="none" stroke="#ffffff" strokeWidth="5" strokeLinecap="round" opacity="0.85" />
      <path d="M40 154c27-16 45-22 68-21 25 1 40 7 59 21" fill="none" stroke="var(--color-sky, #bfe2f4)" strokeWidth="2" strokeDasharray="5 7" />
      <g fill="var(--color-ink, #1f2a30)" opacity="0.45">
        <path d="M60 79c4-18 10-27 18-31 4 10 8 21 13 31Z" />
        <path d="M74 79c2-10 5-16 9-19 2 6 4 12 7 19Z" />
      </g>
      <g fill="var(--color-ink, #1f2a30)" opacity="0.3">
        <path d="M171 89c3-13 8-20 14-23 3 8 6 16 10 23Z" />
      </g>
    </svg>
  )
}
