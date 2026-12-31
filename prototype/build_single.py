from pathlib import Path

root = Path(__file__).parent
html = (root / 'index.src.html').read_text(encoding='utf-8')
tokens = (root / 'tokens.css').read_text(encoding='utf-8')
styles = (root / 'styles.css').read_text(encoding='utf-8')
scripts = []
for name in ['tokens-data.js', 'core.js', 'pages-core.js', 'pages-ability.js', 'pages-system.js', 'pages-linux.js', 'pages-legacy.js', 'app.js']:
    scripts.append((root / name).read_text(encoding='utf-8'))

out = html
out = out.replace('<link rel="stylesheet" href="tokens.css" />', '<style>\n' + tokens + '\n</style>')
out = out.replace('<link rel="stylesheet" href="styles.css" />', '<style>\n' + styles + '\n</style>')
for name, code in zip(['tokens-data.js', 'core.js', 'pages-core.js', 'pages-ability.js', 'pages-system.js', 'pages-linux.js', 'pages-legacy.js', 'app.js'], scripts):
    out = out.replace('<script src="' + name + '"></script>', '<script>\n' + code + '\n</script>')
(root / 'index.html').write_text(out, encoding='utf-8')
(root / 'dsh-prototype.single.html').write_text(out, encoding='utf-8')
print('single html bytes', len(out))
