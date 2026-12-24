// The article as the app already has it, and Step 2 of the tutorial:
// turn it into a spoken script. Plain Dart; the pieces in reading order,
// where what is shown is what gets highlighted.

class Link {
  final String title;
  final String url;
  const Link(this.title, this.url);
}

class Article {
  final String title;
  final String byline;
  final String caption;
  final List<String> paragraphs;
  final List<Link> links;
  const Article(
    this.title,
    this.byline,
    this.caption,
    this.paragraphs,
    this.links,
  );
}

const sample = Article(
  'The lighthouse on the north cape',
  'By Mara Lind · 12 Mar 2026, 14:05 · 3 min read',
  'The tower at dusk. Photo: M. Lind',
  [
    'The lighthouse on the north cape was built in 1872. For almost a '
        'century its keeper climbed 112 steps every evening to light the '
        'lamp. Dr. Ellen Hart, the last keeper (1931–1968), wrote that the '
        'storms of Jan. 1953 were the worst she had seen.',
    'The restoration finished on 2 Mar. 2026 and cost €1,284,500, about 18% '
        'over budget. The new 250 W LED lamp can be seen from 37 km away.',
    'Tours run Sat–Sun, 10:00–16:30, from May 1 to Sep 30. Tickets cost €8 '
        '(€5 for under-12s); book at '
        'https://northcape-museum.example/tickets or call +47 22 33 44 55.',
  ],
  [
    Link('Book a tour', 'https://northcape-museum.example/tickets'),
    Link(
      "Read Ellen Hart's diaries",
      'https://northcape-museum.example/diaries',
    ),
  ],
);

// shown: on screen, highlighted while it is read
// prepare: false for text the app writes itself
typedef Piece = ({String shown, bool prepare});

// Split a paragraph into sentences, then join pieces that the splitter
// cut after an abbreviation ("Dr.", "Jan.", "Sat.") or before a
// lowercase word or a digit.
List<String> sentences(String text) {
  final out = <String>[];
  final pieces = RegExp(r'[^.!?]+[.!?]*\s*').allMatches(text);
  for (final m in pieces) {
    final piece = m.group(0)!.trim();
    if (piece.isEmpty) continue;
    if (out.isNotEmpty && joins(out.last, piece)) {
      out.last = '${out.last} $piece';
    } else {
      out.add(piece);
    }
  }
  return out;
}

bool joins(String last, String next) {
  final word = last.split(' ').last;
  final abbreviation = word.endsWith('.') &&
      word.length <= 5 &&
      word[0] == word[0].toUpperCase();
  final continues = RegExp(r'^[a-z0-9]').hasMatch(next);
  return abbreviation || continues;
}

List<Piece> script(Article a) {
  // the date, read time and caption are for the eye
  final pieces = <Piece>[(shown: '${a.title}.', prepare: false)];
  final author = a.byline.split(' · ').first;
  if (author.startsWith('By ')) {
    pieces.add((shown: '$author.', prepare: false));
  }
  for (final p in a.paragraphs) {
    pieces.addAll(sentences(p).map((s) => (shown: s, prepare: true)));
  }
  // links are named, never spelled out
  if (a.links.isNotEmpty) {
    final names = a.links.map((l) => l.title).toList();
    final list = names.length == 1
        ? names[0]
        : '${names.sublist(0, names.length - 1).join(', ')}'
            ' and ${names.last}';
    final n = a.links.length == 1 ? 'one link' : '${a.links.length} links';
    pieces.add((shown: 'This article has $n: $list.', prepare: false));
  }
  return pieces;
}
