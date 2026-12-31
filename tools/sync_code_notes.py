import re
import sys

want = set(sys.argv[1:])
idx = {}
with open('/workspace/build/code-index.txt', encoding='utf-8') as handle:
    for line in handle:
        parts = line.strip().split('|')
        if len(parts) != 3:
            continue
        path, symbol, rng = parts
        if symbol in want:
            idx[symbol] = rng

path = '/workspace/CODE_NOTES.md'
with open(path, encoding='utf-8') as handle:
    notes = handle.read()

for symbol, rng in idx.items():
    pattern = re.compile(r'(\| [\w./-]+ \| )\d+-\d+( \| ' + re.escape(symbol) + r' \|)')
    notes = pattern.sub(lambda match: match.group(1) + rng + match.group(2), notes)

with open(path, 'w', encoding='utf-8') as handle:
    handle.write(notes)
print(idx)
