import pathlib

target = pathlib.Path('settings.gradle.kts')
text = target.read_text(encoding='utf-8')
if 'engine-port' not in text:
    target.write_text(text.rstrip() + '\ninclude(":engine-port")\n', encoding='utf-8')
print('engine-port module registered')
