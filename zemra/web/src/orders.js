// Ready-made orders for Claude and ChatGPT. They read the song that is open right now.
const PC = ['C', 'Db', 'D', 'Eb', 'E', 'F', 'Gb', 'G', 'Ab', 'A', 'Bb', 'B'];
export const noteName = m => PC[m % 12] + (Math.floor(m / 12) - 1);
export const keyName = song => `${PC[song.key].toLowerCase()}-Moll`;
const QUALITY = { '0,3,7': 'm', '0,4,7': '', '0,3,7,10': 'm7', '0,4,7,11': 'maj7', '0,4,7,10': '7', '0,3,5,8': '', '0,1,4,7,10': '7b9', '0,2,3,7,10': 'm9', '0,2,4,7,11': 'maj9', '0,3,6': 'dim', '0,3,6,9': 'dim7' };

/** Best reading of a chord: tries every note as the root, the lowest one first. */
export function chordName(notes, bass) {
  const pcs = [...new Set(notes.map(n => n % 12))];
  for (const root of [bass % 12, ...pcs]) { const q = QUALITY[[...new Set([root, ...pcs])].map(p => (p - root + 12) % 12).sort((a, b) => a - b).join()]; if (q !== undefined) return PC[root] + q; }
  return PC[bass % 12];
}
export const chordLine = song => song.chords.map((c, b) => chordName(c, song.patterns.bass[b * 16]?.n ?? c[0])).join(', ');

export function orders(song) {
  const beat = `${song.genre}, ${song.bpm} BPM, ${keyName(song)}, Akkorde ${chordLine(song)} (je ein Takt)`;
  return [
    ['Albanische Hook zu diesem Beat', `Schreib mir eine Hook auf Albanisch für meinen Beat „${song.title}“ (${beat}). 8 kurze Zeilen, die im Takt sitzen, locker und so direkt wie meine Titel Monopol, Gazi n’Fundo, Keq Fare und U Bo Nami. Darunter die deutsche Übersetzung und zu jeder Zeile, auf welcher Zählzeit sie startet.`],
    ['Songtitel und Cover-Idee', `Ich bin Dr Manima und mache Afro Trap, Trap, Reggaeton, Drill und EDM Trap auf Albanisch. Gib mir für einen neuen Track (${beat}) zehn Titel auf Albanisch mit Übersetzung und für den besten eine Cover-Idee in Schwarz und Gold als fertigen Bild-Prompt.`],
    ['Droid Tycoon: was ist neu?', 'Such im Web, was es heute Neues in Star Wars: Droid Tycoon (Fortnite) gibt: Update, Events, neue Droiden, Codes und der Red Kyber. Nenn nur, was eine Quelle bestätigt, mit Link und Datum, und sag klar, was nur Gerücht ist.'],
    ['Future Fight: Plan für heute', 'Such im Web die aktuellen Events und Patch Notes von Marvel Future Fight. Mach mir daraus eine kurze Liste für heute: was zuerst, was bringt am meisten, was läuft bald ab. Mit Quellen.'],
    ['Bayern in fünf Sätzen', 'Such im Web die neuesten Nachrichten zum FC Bayern München und fass sie in fünf Sätzen zusammen: letztes Ergebnis, nächstes Spiel, Verletzte, Transfers. Mit Quellen.'],
    ['Ein Spruch von Dieter', 'Du bist Dieter: gemütlich, von sich überzeugt und mit jedem Sprichwort auf Kriegsfuß. Schreib mir seinen Beitrag für heute, höchstens vier Sätze, mit einem Sprichwort, das herrlich danebengeht.'],
  ];
}
