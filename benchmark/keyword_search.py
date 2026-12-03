"""Python port of the v0.1.0-preview.2 FieldGuide.kt keyword ranker."""

import re
import unicodedata
from collections import Counter


STOP_WORDS = set("a an and are at be can do does for from how i in is it me my of on or the to what with".split())


def words(text):
    decomposed = unicodedata.normalize("NFD", text.lower())
    plain = "".join(c for c in decomposed if not unicodedata.category(c).startswith("M"))
    return re.findall(r"[^\W_]+", plain)


class KeywordSearch:
    def __init__(self, cards):
        self.entries = []
        for card in cards:
            title = words(card["title"])
            counts = [Counter(title), Counter(words(card["summary"])), Counter(words(card["body"]))]
            # Kotlin String.compareTo and length operate on UTF-16 code units.
            title_key = card["title"].encode("utf-16-be")
            tie = (len(title_key), title_key, card["id"].encode("utf-16-be"))
            self.entries.append((card["id"], [t for t in title if t not in STOP_WORDS], counts, tie))

    def search(self, query):
        terms = list(dict.fromkeys(t for t in words(query) if t not in STOP_WORDS))
        if not terms:
            return []
        hits = []
        for card_id, title_terms, counts, tie in self.entries:
            score = 0.0
            for term in terms:
                term_score = 0.0
                for weight, field in zip((6, 3, 1), counts):
                    value = field[term]
                    term_score += weight * (value / (1.2 + value))
                if term_score == 0:
                    break
                score += term_score
            else:
                if title_terms == terms:
                    score += 10
                hits.append((-score, tie, card_id))
        return [hit[2] for hit in sorted(hits)]
