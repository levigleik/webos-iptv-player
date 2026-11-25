// Some providers' text lost every accented letter to '?' on its way into
// their database: "Ficção científica" arrives as "Fic??o cient?fica". A real
// question mark ends a sentence, while a lost letter sits inside a word, and
// such text keeps no accented letter at all.
const LOST_LETTER = /\?[A-Za-z]|[A-Za-z]\?+[A-Za-z]/;
const NON_ASCII = /[^\x00-\x7f]/;
const NON_ASCII_ALL = /[^\x00-\x7f]/g;

export function lostAccents(text: string | undefined): boolean {
  return !!text && LOST_LETTER.test(text) && !NON_ASCII.test(text);
}

// TMDB's accented genre names across the catalog's Latin-script languages;
// providers copy TMDB's genres, so a damaged one matches one of these masks.
const GENRE_NAMES = [
  // pt-BR
  'Ação', 'Animação', 'Comédia', 'Documentário', 'Família', 'Ficção', 'Ficção científica',
  'História', 'Música', 'Mistério', 'Política', 'Ação e Aventura', 'Ficção científica e Fantasia',
  'Guerra e Política', 'Notícias',
  // es
  'Acción', 'Animación', 'Fantasía', 'Ciencia ficción', 'Película de TV', 'Bélica',
  'Acción y Aventura', 'Ciencia ficción y Fantasía', 'Guerra y Política',
  // fr
  'Comédie', 'Mystère', 'Téléfilm', 'Téléréalité', 'Actualités',
  // de
  'Komödie',
  // pl
  'Kryminał', 'Wiadomości',
  // tr
  'Suç', 'Müzik', 'Savaş', 'Vahşi Batı', 'Çocuklar', 'Gerçeklik',
];

const BY_MASK: Record<string, string> = {};
for (const name of GENRE_NAMES) {
  const mask = name.replace(NON_ASCII_ALL, '?').toLowerCase();
  if (mask !== name.toLowerCase() && !BY_MASK[mask]) BY_MASK[mask] = name;
}

// Each lost letter became one '?', so the name fills them in place.
function restore(damaged: string): string {
  const name = BY_MASK[damaged.toLowerCase()];
  if (!name) return damaged;
  const upper = damaged === damaged.toUpperCase() && damaged !== damaged.toLowerCase();
  let out = '';
  for (let i = 0; i < damaged.length; i++) {
    out += damaged[i] === '?' ? (upper ? name[i].toUpperCase() : name[i]) : damaged[i];
  }
  return out;
}

/** A genre list with each damaged known genre name restored. */
export function repairGenres(genre: string): string {
  if (genre.indexOf('?') < 0) return genre;
  return genre.split(/\s*([,/|;&])\s*/).map((part, i) => {
    if (i % 2 === 1) return part === ',' || part === ';' ? `${part} ` : ` ${part} `;
    const name = part.trim();
    return name.indexOf('?') >= 0 ? restore(name) : name;
  }).join('');
}
