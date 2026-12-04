import { useState } from 'react'
import { BookOpen } from 'lucide-react'

function CoverFallback({ book, className }) {
  const initials = (book?.title || 'LS')
    .replace(/[^a-zA-Z0-9\s]/g, '')
    .trim()
    .split(/\s+/)
    .slice(0, 2)
    .map((word) => word[0]?.toUpperCase() || '')
    .join('') || 'LS'

  return (
    <div
      className={`${className} relative flex shrink-0 flex-col items-center justify-center overflow-hidden border border-[#FFB703]/35 border-l-4 border-l-[#FFB703] bg-gradient-to-br from-[#1C2242] via-[#13172E] to-[#0A0D1A] p-2 text-center shadow-sm`}
      title={book?.title || 'LumiShelf Edition'}
      aria-label={`No cover image available for ${book?.title || 'this book'}`}
    >
      <BookOpen className="mb-1 h-5 w-5 text-[#FFB703]" />
      <span className="text-xs font-extrabold tracking-wider text-slate-100">{initials}</span>
      {className.includes('aspect-') && <span className="mt-1.5 line-clamp-2 px-1 text-[10px] leading-tight text-slate-300">{book?.title}</span>}
    </div>
  )
}

function CoverImage({ book, src, mirrorSrc, className }) {
  const [fallbackStep, setFallbackStep] = useState(0)
  const activeSrc = fallbackStep === 0 && src
    ? src
    : fallbackStep <= 1 && mirrorSrc
      ? mirrorSrc
      : null

  if (!activeSrc) return <CoverFallback book={book} className={className} />
  return (
    <div className={`${className} shrink-0 overflow-hidden border border-white/15 bg-[#1C2242] shadow-sm`}>
      <img
        src={activeSrc}
        alt={book?.title || 'Book cover'}
        loading="lazy"
        onError={() => setFallbackStep((previous) => previous + 1)}
        className="h-full w-full object-cover"
      />
    </div>
  )
}

/**
 * Shared thumbnail used by the main reader, BookDetailModal, and AdminDashboard.
 * Tries the database cover URL, then a Project Gutenberg cover mirror, then a
 * branded placeholder so broken/missing images never leave an empty cell.
 */
export default function BookCoverThumbnail({ book, size = 'sm' }) {
  const sizeClasses = {
    sm: 'h-16 w-11 rounded-md',
    md: 'h-24 w-16 rounded-lg',
    lg: 'h-40 w-28 rounded-xl',
    card: 'aspect-[2/3] w-full rounded-xl',
  }[size] || 'h-16 w-11 rounded-md'

  const mirrorCoverUrl = book?.gutenberg_id
    ? `https://gutenberg.pglaf.org/cache/epub/${book.gutenberg_id}/pg${book.gutenberg_id}.cover.medium.jpg`
    : null
  const coverKey = [book?.cover_url, book?.gutenberg_id, book?.title].join('|')

  return (
    <CoverImage
      key={coverKey}
      book={book}
      src={book?.cover_url}
      mirrorSrc={mirrorCoverUrl}
      className={sizeClasses}
    />
  )
}
