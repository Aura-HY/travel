import { useEffect, useState } from 'react'
import { fetchLocations } from '../../lib/notes'
import type { NoteLocation } from '../../lib/notes'

interface DestinationCarouselProps {
  onSelect: (city: string) => void
}

/** 首页横向目的地卡片（PageView 思路，用 scroll-snap 实现）。 */
export function DestinationCarousel({ onSelect }: DestinationCarouselProps) {
  const [locations, setLocations] = useState<NoteLocation[]>([])

  useEffect(() => {
    fetchLocations()
      .then((items) => setLocations(items.slice(0, 8)))
      .catch(() => setLocations([]))
  }, [])

  if (!locations.length) return null

  return (
    <section className="destination-section" aria-labelledby="destination-title">
      <div className="section-heading">
        <div>
          <h2 id="destination-title">灵感目的地</h2>
          <p className="section-subtitle">从大家的旅行里，挑下一站</p>
        </div>
        <span className="section-count">左右滑动</span>
      </div>

      <div className="destination-track">
        {locations.map((location, index) => (
          <button
            type="button"
            key={location.location}
            className={`destination-card destination-card--${index % 4}`}
            onClick={() => onSelect(location.location)}
          >
            <span className="destination-index">{String(index + 1).padStart(2, '0')}</span>
            <strong>{location.location}</strong>
            <small>{location.count} 篇笔记</small>
            <span className="destination-arrow" aria-hidden="true">
              →
            </span>
          </button>
        ))}
      </div>
    </section>
  )
}
