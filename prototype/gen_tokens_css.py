import json
from pathlib import Path

ROOT = Path('/workspace')
data = json.loads((ROOT / 'design' / 'tokens.json').read_text(encoding='utf-8'))
skins = data['skins']
shared = data['shared']
base = skins['dshgo']


def kebab(name):
    out = []
    for ch in name:
        if ch.isupper():
            out.append('-')
            out.append(ch.lower())
        else:
            out.append(ch)
    return ''.join(out)


def color_block(skin, mode):
    colors = skin[mode]['color']
    status = skin[mode]['status']
    lines = ['  --' + kebab(k) + ': ' + v + ';' for k, v in colors.items()]
    lines += ['  --status-' + kebab(k) + ': ' + v + ';' for k, v in status.items()]
    return '\n'.join(lines)


def accent_block(accent_key, mode):
    acc = base['accents'][accent_key][mode]
    return '\n'.join('  --' + kebab(k) + ': ' + v + ';' for k, v in acc.items())


def typography_vars(typo):
    lines = []
    for key, val in typo.items():
        k = kebab(key)
        lines.append('  --fs-' + k + ': ' + str(val['size']) + 'px;')
        lines.append('  --lh-' + k + ': ' + str(val['lineHeight']) + 'px;')
        lines.append('  --fw-' + k + ': ' + str(val['weight']) + ';')
    return '\n'.join(lines)


def shape_vars(shape):
    lines = []
    for k, v in shape.items():
        if isinstance(v, list):
            lines.append('  --radius-' + kebab(k) + ': ' + ' '.join(str(x) + 'px' for x in v) + ';')
        elif isinstance(v, bool):
            continue
        else:
            lines.append('  --radius-' + kebab(k) + ': ' + str(v) + 'px;')
    return '\n'.join(lines)


def component_vars():
    lines = []
    for k, v in base['components'].items():
        kk = kebab(k)
        if isinstance(v, bool):
            lines.append('  --c-' + kk + ': ' + str(v).lower() + ';')
        elif isinstance(v, str):
            lines.append('  --c-' + kk + ': ' + v + ';')
        elif isinstance(v, list):
            lines.append('  --c-' + kk + ': ' + ' '.join(str(x) for x in v) + ';')
        elif kk.endswith('ratio'):
            lines.append('  --c-' + kk + ': ' + str(v) + ';')
        else:
            lines.append('  --c-' + kk + ': ' + str(v) + 'px;')
    return '\n'.join(lines)


def motion_vars():
    return '\n'.join('  --m-' + kebab(k) + ': ' + str(v) + ';' for k, v in base['motion'].items())


shared_block = []
for k, v in shared['spacing'].items():
    shared_block.append('  --sp-' + k + ': ' + str(v) + 'px;')
for k, v in shared['page'].items():
    shared_block.append('  --page-' + kebab(k) + ': ' + str(v) + 'px;')
for k, v in shared['layout'].items():
    shared_block.append('  --layout-' + kebab(k) + ': ' + str(v) + 'px;')
for k, v in shared['iconSizes'].items():
    shared_block.append('  --icon-' + k + ': ' + str(v) + 'px;')
shared_block.append('  --touch-min: ' + str(shared['touchTargetMin']) + 'px;')
shared_block.append('  --blur-radius: ' + str(base['material']['blurRadius']) + 'px;')
shared_block.append('  --blur-radius-large: ' + str(base['material']['blurRadiusLarge']) + 'px;')
shared_block.append('  --blur-saturation: ' + str(int(base['material']['saturation'] * 100)) + '%;')
shared_block.append('  --font-sans: -apple-system, BlinkMacSystemFont, "Roboto", "Noto Sans SC", "PingFang SC", "Microsoft YaHei", sans-serif;')
shared_block.append('  --font-mono: ui-monospace, "SFMono-Regular", Menlo, Consolas, monospace;')

out = []
out.append('/* generated from design/tokens.json by prototype/gen_tokens_css.py; do not edit by hand */')
out.append(':root {')
out.append('\n'.join(shared_block))
out.append(component_vars())
out.append(motion_vars())
out.append('}')

for skin_key, skin in skins.items():
    typo = skin.get('typography', base['typography'])
    shape = skin.get('shape', base['shape'])
    out.append('')
    out.append('body[data-skin="' + skin_key + '"] {')
    out.append(typography_vars(typo))
    out.append(shape_vars(shape))
    out.append('}')
    for mode in ('light', 'dark'):
        out.append('body[data-skin="' + skin_key + '"][data-theme="' + mode + '"] {')
        out.append(color_block(skin, mode))
        out.append('}')

for accent_key in base['accents']:
    for mode in ('light', 'dark'):
        out.append('body[data-skin="dshgo"][data-accent="' + accent_key + '"][data-theme="' + mode + '"] {')
        out.append(accent_block(accent_key, mode))
        out.append('}')

css = '\n'.join(out) + '\n'
(ROOT / 'prototype' / 'tokens.css').write_text(css, encoding='utf-8')
(ROOT / 'prototype' / 'tokens-data.js').write_text(
    'window.DSH_TOKENS = ' + json.dumps(data, ensure_ascii=False, indent=2) + ';\n',
    encoding='utf-8'
)
print('tokens.css', len(css), 'skins', list(skins.keys()))
