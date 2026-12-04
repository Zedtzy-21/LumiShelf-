function normalize(value) {
  return String(value || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim()
}

function similarity(left, right) {
  if (!left || !right) return 0
  if (left === right) return 1

  const previous = Array.from({ length: right.length + 1 }, (_, index) => index)
  for (let row = 1; row <= left.length; row += 1) {
    let diagonal = previous[0]
    previous[0] = row
    for (let column = 1; column <= right.length; column += 1) {
      const above = previous[column]
      previous[column] = Math.min(
        previous[column] + 1,
        previous[column - 1] + 1,
        diagonal + (left[row - 1] === right[column - 1] ? 0 : 1)
      )
      diagonal = above
    }
  }
  return 1 - previous[right.length] / Math.max(left.length, right.length)
}

function scoreBook(query, book) {
  const queryParts = query.split(/\s+by\s+/i).map(normalize).filter(Boolean)
  const title = normalize(book.title)
  const author = normalize(book.author)
  const candidates = [title, author, `${title} ${author}`.trim()]

  return Math.max(...queryParts.flatMap((part) => candidates.map((candidate) => {
    const queryWords = new Set(part.split(' '))
    const candidateWords = new Set(candidate.split(' '))
    const sharedWords = [...queryWords].filter((word) => candidateWords.has(word)).length
    const tokenScore = sharedWords / Math.max(queryWords.size, candidateWords.size, 1)
    const partialScore = part.length >= 4 && candidate.length >= 4
      && (candidate.includes(part) || part.includes(candidate))
      ? 0.9
      : 0
    return Math.max(similarity(part, candidate), tokenScore, partialScore)
  })))
}

export function extractBookSaveIntent(message) {
  const text = String(message || '').trim().replace(/[.!?]+$/, '')
  const putMatch = text.match(/^(?:(?:please|can you|could you)\s+)?put\s+(.+?)\s+(?:in|on|into)\s+(?:my\s+)?(?:library|shelf)$/i)
  const actionMatch = text.match(/^(?:(?:(?:yes|sure|okay|ok|please)\s*,?\s*)*)(?:hey lumi[, ]+\s*)?(?:i(?:'d| would)? like to (?:save|add)|i want to (?:save|add)|can you (?:save|add)|could you (?:save|add)|please (?:save|add)|save|add|bookmark)\s+(.+?)(?:\s+(?:to|in|into|on)\s+(?:my\s+)?(?:library|shelf))?$/i)
  const query = (putMatch?.[1] || actionMatch?.[1] || '').trim().replace(/^["'“”‘’]+|["'“”‘’]+$/g, '')
  return query || null
}

export function matchBookForSave(query, books = []) {
  const ranked = (Array.isArray(books) ? books : [])
    .filter((book) => book?.id && book.title)
    .map((book) => ({ book, score: scoreBook(query, book) }))
    .filter((candidate) => candidate.score >= 0.42)
    .sort((left, right) => right.score - left.score || Number(right.book.popularity || 0) - Number(left.book.popularity || 0))

  if (!ranked.length) return { book: null, matches: [] }

  const next = ranked[1]
  const sameTitleAndAuthor = next
    && normalize(next.book.title) === normalize(ranked[0].book.title)
    && normalize(next.book.author) === normalize(ranked[0].book.author)
  if (next && !sameTitleAndAuthor && ranked[0].score - next.score < 0.04) {
    return { book: null, matches: ranked.slice(0, 5).map(({ book }) => book) }
  }

  return { book: ranked[0].book, matches: [] }
}
