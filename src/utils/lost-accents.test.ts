import { describe, expect, it } from 'vitest';
import { lostAccents, repairGenres } from './lost-accents';

describe('lostAccents', () => {
  it('spots text whose accented letters all became question marks', () => {
    expect(lostAccents('Uma hist?ria sobre a popula??o e sua ?ltima miss?o')).toBe(true);
    expect(lostAccents('Ap?s vencer a edi??o, o grupo volta para casa')).toBe(true);
  });

  it('leaves real questions and text that kept its accents', () => {
    expect(lostAccents('O que realmente acontece depois?')).toBe(false);
    expect(lostAccents('Quem abriu a porta ? O mistério segue aberto')).toBe(false);
    expect(lostAccents('Na praia, A?b encontrou alguém')).toBe(false);
    expect(lostAccents('')).toBe(false);
    expect(lostAccents(undefined)).toBe(false);
  });
});

describe('repairGenres', () => {
  it('restores damaged genre names across separators and keeps the rest', () => {
    expect(repairGenres('Fic??o cient?fica, Aventura, Fantasia')).toBe('Ficção científica, Aventura, Fantasia');
    expect(repairGenres('A??o, Aventura, Fic??o Cient?fica')).toBe('Ação, Aventura, Ficção Científica');
    expect(repairGenres('Com?dia,Fam?lia')).toBe('Comédia, Família');
    expect(repairGenres('A??o / Fic??o')).toBe('Ação / Ficção');
    expect(repairGenres('A??o & Aventura, Fic??o cient?fica & Fantasia')).toBe('Ação & Aventura, Ficção científica & Fantasia');
    expect(repairGenres('Guerra & Pol?tica; Wiadomo?ci')).toBe('Guerra & Política; Wiadomości');
    expect(repairGenres('A??O, COM?DIA, FIC??O CIENT?FICA')).toBe('AÇÃO, COMÉDIA, FICÇÃO CIENTÍFICA');
    expect(repairGenres('Ação, Fic??o cient?fica')).toBe('Ação, Ficção científica');
  });

  it('keeps a damaged name it does not know, and a list that is fine', () => {
    expect(repairGenres('Gen?ro 1, Drama')).toBe('Gen?ro 1, Drama');
    expect(repairGenres('Ação, Thriller')).toBe('Ação, Thriller');
    expect(repairGenres('')).toBe('');
  });
});
